package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.checkFullBackup
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * **B2.0.2a — recovery backup engine**, through the real repository, Room and file system (`fsync` included).
 *
 * The strongest check used throughout: restoring the recovery backup must bring the database back **row for row** to
 * the state it was taken from. Every test uses an isolated database, an isolated preference store and its own folder
 * under `noBackupFilesDir`; the app's own data is never touched.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryBackupEngineTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class Rig(val env: HierarchyTestEnv, val prefs: IsolatedSettings, val dir: File, space: () -> Long, json: Json) {
        val store = RecoveryBackupStore(dir, json, AndroidFileSync::syncDirectory, usableSpace = { space() })
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun files() = dir.listFiles()?.map { it.name }?.sorted().orEmpty()
        fun exclusions() = runBlocking { env.settings.currentExcludedDeckIds() }
    }

    private fun rig(space: () -> Long = { Long.MAX_VALUE }, json: Json = CompactBackupJson, block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-recovery-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                    runBlocking {
                        env.settings.setActivePairId(1L)
                        env.settings.setDecksIncludedInGlobal(setOf(4L), included = false)
                    }
                    Rig(env, prefs, dir, space, json).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun incoming() = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = 7, sourceCode = "en", targetCode = "de", createdAt = 7)),
        decks = listOf(DeckEntity(id = 501, name = "Incoming", createdAt = 7, languagePairId = 7)),
        cards = listOf(CardEntity(id = 9001, deckId = 501, word = "Haus", meaning = "house", createdAt = 7, updatedAt = 7)),
        schedules = listOf(CardScheduleEntity(cardId = 9001, state = "NEW", dueAt = 7))
    )

    private fun BackupData.encoded() = FullBackupJson.encodeToString(BackupData.serializer(), this)

    private fun Rig.assertUnchanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$context: $t", before.tables[t], after.tables[t])
    }

    /** Restores [file] (without a new safety backup) and asserts the database equals [expected] row for row. */
    private fun Rig.assertRestoringGives(file: File, expected: DatabaseSnapshot, context: String) {
        val result = runBlocking { repo.restoreBackupJson(file.readText(), SafetyBackup.SKIP) }
        assertTrue("$context: ${result.message}", result.success)
        val after = snapshot()
        for (t in expected.tables.keys.filter { it != "dictionary_cache" }) assertEquals("$context: $t", expected.tables[t], after.tables[t])
    }

    // ---------------------------------------------------------------- restore

    @Test
    fun restoreWithSafetyBackupKeepsAnExactCopyOfTheReplacedData() = rig {
        val before = snapshot()
        val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
        assertTrue(result.message, result.success)
        val recovery = result.recoveryBackup ?: error("no recovery backup in the result")
        assertEquals(RecoveryOperation.RESTORE, recovery.operation)
        assertEquals(listOf(recovery), store.list())
        assertEquals(V9Fixture.DECKS.size * V9Fixture.CARDS_PER_DECK, recovery.summary!!.cards)
        assertTrue(checkFullBackup(recovery.file.readText(), FullBackupJson) is FullBackupCheck.Valid)
        assertEquals("the incoming backup replaced the data", 1, snapshot().rows("cards"))

        // Undo, through the same validated pipeline: the original database comes back exactly.
        assertRestoringGives(recovery.file, before, "undo")
        assertEquals("the recovery backup is not consumed by using it", listOf(recovery.fileName), store.list().map { it.fileName })
    }

    @Test
    fun aSafetyBackupFailureAbortsTheRestoreBeforeAnyChange() = rig(space = { 1024 }) {
        val before = snapshot()
        val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertEquals(result.message, TransferOutcome.RecoveryBackupFailed(RecoveryBackupException.Reason.INSUFFICIENT_SPACE), result.outcome)
        assertNull(result.recoveryBackup)
        assertUnchanged(before, "no space")
        assertEquals(setOf(4L), exclusions())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aRestoreFailureAfterTheSafetyBackupKeepsTheBackupAndTheData() = rig {
        val before = snapshot()
        repo.restoreObserver = { if (it == RestoreStage.CLEARED) error("injected after deletion") }
        val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertUnchanged(before, "rolled back")
        val kept = result.recoveryBackup ?: error("the published recovery backup must be reported")
        assertEquals(listOf(kept.fileName), store.list().map { it.fileName })
        repo.restoreObserver = null
        assertRestoringGives(kept.file, before, "the kept backup is a valid copy")
    }

    /** As if the process died during the write: nothing published, the restore did not run; the leftover is cleaned later. */
    @Test
    fun aDeathDuringTheSafetyBackupWriteLeavesNothingPublished() = rig {
        val before = snapshot()
        store.stepObserver = { if (it == RecoveryBackupStore.Step.SYNCED) throw java.io.IOException("simulated death") }
        val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertUnchanged(before, "death during write")
        assertEquals(emptyList<String>(), files())

        // A real death would leave a temporary file: it is never listed, and the next safety backup removes it.
        File(dir, "yamora-recovery-20251207T120000000Z-before-restore-0badf00d.json.partial").writeText("{\"version\":3,")
        store.stepObserver = null
        assertTrue(runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }.success)
        assertTrue(files().none { it.endsWith(".partial") })
        assertEquals(1, store.list().size)
    }

    @Test
    fun cancellationAfterTheSafetyBackupRollsBackAndKeepsTheBackup() = rig {
        val before = snapshot()
        lateinit var job: Job
        repo.restoreObserver = { if (it == RestoreStage.RECOVERY_BACKUP) { job.cancel(); yield() } }
        runBlocking {
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
            job.start()
            job.join()
        }
        assertTrue(job.isCancelled)
        assertUnchanged(before, "cancelled")
        assertEquals(setOf(4L), exclusions())
        assertEquals(1, store.list().size)
    }

    @Test
    fun skipMeansNoFileAndCreateWithoutAStoreNeverSilentlySkips() = rig {
        assertTrue(runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.SKIP) }.success)
        assertEquals(emptyList<String>(), files())
        val noStore = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        val before = snapshot()
        val result = runBlocking { noStore.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertUnchanged(before, "create without a store")
    }

    // ---------------------------------------------------------------- merge

    @Test
    fun mergeWithSafetyBackupKeepsAnExactCopyOfTheDataBeforeTheMerge() = rig {
        val before = snapshot()
        // B2.6 (OD-9): the backup's workspace (English → German) matches none here, so the merge asks where it goes;
        // the answer is a new workspace.
        val newWorkspace = TransferChoices(workspaces = mapOf(7L to WorkspaceTarget.New))
        val result = runBlocking { repo.mergeBackupJson(incoming().encoded(), SafetyBackup.CREATE, newWorkspace) }
        assertTrue(result.message, result.success)
        val recovery = result.recoveryBackup!!
        assertEquals(RecoveryOperation.MERGE, recovery.operation)
        assertTrue("the merge added data", snapshot().rows("cards") > before.rows("cards"))
        assertRestoringGives(recovery.file, before, "undo merge")
    }

    @Test
    fun mergeValidatesTheFileBeforeMakingASafetyBackup() = rig {
        val before = snapshot()
        for (text in listOf("{}", "not json", """{"theme_mode":"DARK"}""")) {
            val result = runBlocking { repo.mergeBackupJson(text, SafetyBackup.CREATE) }
            assertFalse(text, result.success)
        }
        assertEquals(emptyList<String>(), files())
        assertUnchanged(before, "invalid merge input")
    }

    // ---------------------------------------------------------------- concurrency, on a real WAL database file

    /**
     * While the safety backup is taken (inside the restore transaction), other readers still get the last committed
     * state at once — the UI stays responsive — and a writer waits until the restore has committed, so it can neither
     * change the snapshot nor be lost: it lands in the restored database.
     */
    @Test
    fun theSnapshotCannotBeChangedByAConcurrentWriter() {
        val name = "recovery-concurrency-${UUID.randomUUID()}.db"
        val dir = File(ctx.noBackupFilesDir, "test-recovery-${UUID.randomUUID()}")
        val db = Room.databaseBuilder(ctx, YamoraDatabase::class.java, name).build()
        try {
            IsolatedSettings(ctx).use { prefs ->
                V9Fixture.writeMigrated(db.openHelper.writableDatabase)
                val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
                val repo = ImportExportRepository(db, DeckRepository(db.deckDao()), CardRepository(db), prefs.repository, store)
                assertEquals("the test needs a WAL database", "wal", db.openHelper.readableDatabase.query("PRAGMA journal_mode").use { c -> c.moveToFirst(); c.getString(0) })

                var readerMillis = -1L
                var writerFinishedDuringLock = true
                val writerDone = CountDownLatch(1)
                repo.restoreObserver = { stage ->
                    if (stage == RestoreStage.RECOVERY_BACKUP) {
                        val readDone = CountDownLatch(1)
                        val t0 = System.nanoTime()
                        thread { runBlocking { db.deckDao().getAll() }; readerMillis = (System.nanoTime() - t0) / 1_000_000; readDone.countDown() }
                        readDone.await(10, TimeUnit.SECONDS)
                        thread { runBlocking { db.tagDao().insertTag(TagEntity(name = "written-concurrently")) }; writerDone.countDown() }
                        writerFinishedDuringLock = writerDone.await(700, TimeUnit.MILLISECONDS)
                    }
                }
                val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
                assertTrue(result.message, result.success)
                assertTrue("a reader is not blocked by the restore (took $readerMillis ms)", readerMillis in 0..2_000)
                assertFalse("a writer waits for the restore to commit", writerFinishedDuringLock)
                assertTrue("the waiting writer completes afterwards", writerDone.await(20, TimeUnit.SECONDS))
                assertFalse("the concurrent write is not in the snapshot", result.recoveryBackup!!.file.readText().contains("written-concurrently"))
                val tags = runBlocking { db.tagDao().getAllTags() }.map { it.name }
                assertTrue("…and lands in the restored database: $tags", "written-concurrently" in tags)
            }
        } finally {
            db.close()
            ctx.deleteDatabase(name)
            dir.deleteRecursively()
        }
    }

    // ---------------------------------------------------------------- size and lock duration

    /**
     * A large collection, once with the pretty-printed format (B2.0.2a) and once with the compact one (B2.0.2, used by
     * the app): file size, Java-heap growth during the operation, time to create the backup and time the write lock is
     * held are reported side by side (`YamoraTestMetrics` in the instrumented workflow log). Emulator figures.
     */
    @Test
    fun largeCollection() {
        val results = listOf("pretty" to FullBackupJson, "compact" to CompactBackupJson).map { (label, json) ->
            System.gc()
            label to measureLarge(json)
        }
        Log.i("YamoraTestMetrics", "recovery backup format comparison: " + results.joinToString(" | ") { "${it.first}: ${it.second}" })
        val (prettyBytes, compactBytes) = results[0].second.bytes to results[1].second.bytes
        assertTrue("compact ($compactBytes B) is smaller than pretty ($prettyBytes B)", compactBytes < prettyBytes)
    }

    private class Measurement(val bytes: Long, val heapGrowthKb: Long, val backupMillis: Long, val lockMillis: Long, val totalMillis: Long) {
        override fun toString() = "file ${bytes / 1024} KB, heap growth ~$heapGrowthKb KB, backup $backupMillis ms, write lock $lockMillis ms, whole restore $totalMillis ms"
    }

    private fun measureLarge(json: Json): Measurement {
        lateinit var measurement: Measurement
        rig(json = json) {
            val cards = 20_000
            val logs = 40_000
            sql.beginTransaction()
            try {
                for (i in 1..cards) {
                    val id = 100_000L + i
                    sql.execSQL(
                        "INSERT INTO cards (id, deckId, cardType, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, collocations, wordForms, notes, source, imageUri, languageCode, createdAt, updatedAt) " +
                            "VALUES (?, 1, 'VOCABULARY', ?, 'noun', '/ˈwɜːd/', '', ?, 'A definition long enough to be realistic for a vocabulary card.', '[{\"text\":\"An example sentence.\",\"translation\":\"ترجمه\"}]', '[\"a\",\"b\"]', '[]', '[]', '[]', 'notes', 'source', NULL, 'en-US', 1, 1)",
                        arrayOf<Any?>(id, "word$i", "معنی $i")
                    )
                    sql.execSQL("INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex) VALUES (?, 'REVIEW', 1, 3, 0, 5, 2.5, 0)", arrayOf<Any?>(id))
                }
                for (i in 1..logs) {
                    sql.execSQL("INSERT INTO review_logs (cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays) VALUES (?, 3, ?, 1, 2)", arrayOf<Any?>(100_000L + 1 + i % cards, i.toLong()))
                }
                sql.setTransactionSuccessful()
            } finally {
                sql.endTransaction()
            }

            var lockStart = 0L
            var lockMillis = 0L
            var backupMillis = 0L
            repo.restoreObserver = { stage ->
                if (stage == RestoreStage.STARTED) lockStart = System.nanoTime()
                if (stage == RestoreStage.RECOVERY_BACKUP) backupMillis = (System.nanoTime() - lockStart) / 1_000_000
                if (stage == RestoreStage.READING_CHAPTERS) lockMillis = (System.nanoTime() - lockStart) / 1_000_000
            }
            // Heap sampling: Java-heap growth over the baseline while the operation runs (ART heap only, not native).
            val runtime = Runtime.getRuntime()
            System.gc()
            Thread.sleep(200)
            val baseline = runtime.totalMemory() - runtime.freeMemory()
            val peak = AtomicLong(baseline)
            val sampling = AtomicBoolean(true)
            val sampler = thread {
                while (sampling.get()) {
                    peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory()) { a, b -> maxOf(a, b) }
                    Thread.sleep(10)
                }
            }

            val t0 = System.nanoTime()
            val result = runBlocking { repo.restoreBackupJson(incoming().encoded(), SafetyBackup.CREATE) }
            val totalMillis = (System.nanoTime() - t0) / 1_000_000
            sampling.set(false)
            sampler.join()
            assertTrue(result.message, result.success)
            val recovery = result.recoveryBackup!!
            assertEquals(cards + V9Fixture.DECKS.size * V9Fixture.CARDS_PER_DECK, recovery.summary!!.cards)
            // (The store has already verified the file by streaming; re-reading 18–35 MB into a String here would only
            // measure the test. Format acceptance of compact files is covered by the JVM test.)
            assertTrue("lock held $lockMillis ms", lockMillis < 120_000)
            measurement = Measurement(recovery.sizeBytes, (peak.get() - baseline) / 1024, backupMillis, lockMillis, totalMillis)
        }
        return measurement
    }
}
