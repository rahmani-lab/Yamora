package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.testsupport.mergePreviewOf
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.checkFullBackup
import com.rahmanilab.yamora.data.backup.readFullBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.encodeToStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * **The B2.0.2b flows on the real pipeline:** the stages the progress dialog shows, Undo after a restore and after a
 * merge, Save a copy…, Delete, refusals while another data operation runs, damaged recovery backups, low storage, and
 * the streaming reader on a large file. Isolated database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryBackupFlowTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, val dir: File, freeSpace: (File) -> Long) {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory, usableSpace = freeSpace)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
    }

    private fun rig(freeSpace: (File) -> Long = { it.usableSpace }, block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-flow-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                    runBlocking { env.settings.setActivePairId(1L) }
                    Rig(env, dir, freeSpace).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** A small user backup: one deck with three cards and a review. */
    private val userBackup: String = FullBackupJson.encodeToString(
        BackupData.serializer(),
        BackupData(
            version = 3,
            decks = listOf(DeckEntity(id = 1, name = "From file", createdAt = 1)),
            cards = (1..3L).map { CardEntity(id = it, deckId = 1, word = "file$it", meaning = "m", createdAt = 1, updatedAt = 1) },
            reviewLogs = listOf(ReviewLogEntity(id = 1, cardId = 1, rating = 3, reviewedAt = 2, previousIntervalDays = 0, nextIntervalDays = 1))
        )
    )

    private fun Rig.assertSame(expected: DatabaseSnapshot, context: String) {
        val actual = snapshot()
        for (t in expected.tables.keys + actual.tables.keys) {
            if (t == "dictionary_cache") continue
            assertEquals("$context: $t", expected.tables[t], actual.tables[t])
        }
    }

    private fun phasesOf(block: suspend ((Phase) -> Unit) -> Unit): List<Phase> {
        val phases = mutableListOf<Phase>()
        runBlocking { block { phases += it } }
        return phases
    }

    // ---------------------------------------------------------------- real stages

    @Test
    fun theProgressStagesAreTheOperationsRealStages() = rig {
        val source = BackupSource.of(userBackup)
        assertEquals(
            listOf(Phase.CHECKING, Phase.SAVING_RECOVERY_BACKUP, Phase.MERGING),
            phasesOf { p -> assertTrue(repo.mergeBackup(source, null, SafetyBackup.CREATE, repo.mergePreviewOf(userBackup), p).success) }
        )
        assertEquals(listOf(Phase.CHECKING, Phase.MERGING), phasesOf { p -> assertTrue(repo.mergeBackup(source, null, SafetyBackup.SKIP, repo.mergePreviewOf(userBackup), p).success) })
        assertEquals(
            listOf(Phase.CHECKING, Phase.SAVING_RECOVERY_BACKUP, Phase.REPLACING, Phase.FINISHING),
            phasesOf { p -> assertTrue(repo.restoreBackup(source, null, SafetyBackup.CREATE, progress = p).success) }
        )
        assertEquals(
            listOf(Phase.CHECKING, Phase.REPLACING, Phase.FINISHING),
            phasesOf { p -> assertTrue(repo.restoreBackup(source, null, SafetyBackup.SKIP, progress = p).success) }
        )
        // A file that is not a backup stops at the check: no recovery backup, no change.
        val before = snapshot()
        val count = store.list().size
        assertEquals(listOf(Phase.CHECKING), phasesOf { p -> assertFalse(repo.restoreBackup(BackupSource.of("{}"), 2, SafetyBackup.CREATE, progress = p).success) })
        assertEquals(count, store.list().size)
        assertSame(before, "rejected file")
    }

    // ---------------------------------------------------------------- Undo

    @Test
    fun undoAfterARestoreBringsBackTheDataAndKeepsEveryBackup() = rig {
        val before = snapshot()
        val restore = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }
        assertTrue(restore.message, restore.success)
        val undoTarget = restore.recoveryBackup!!
        assertEquals(RecoveryOperation.RESTORE, undoTarget.operation)
        assertEquals(3, env.db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cards").use { it.moveToFirst(); it.getInt(0) })

        val undo = runBlocking { recovery.restore(undoTarget, SafetyBackup.CREATE) }
        assertTrue(undo.message, undo.success)
        assertSame(before, "after Undo")
        // The data that Undo replaced was itself saved first, and nothing was deleted.
        val all = store.list()
        assertEquals(2, all.size)
        assertEquals(setOf(RecoveryOperation.RESTORE, RecoveryOperation.RECOVERY), all.map { it.operation }.toSet())
        assertEquals(RecoveryOperation.RECOVERY, undo.recoveryBackup!!.operation)
        assertEquals("the backup of the restored data has its 3 cards", 3, undo.recoveryBackup!!.summary!!.cards)
    }

    @Test
    fun undoAfterAMergeBringsBackTheDataFromBefore() = rig {
        val before = snapshot()
        val merge = runBlocking { repo.mergeBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE, repo.mergePreviewOf(userBackup)) }
        assertTrue(merge.message, merge.success)
        assertEquals(RecoveryOperation.MERGE, merge.recoveryBackup!!.operation)
        val undo = runBlocking { recovery.restore(merge.recoveryBackup!!, SafetyBackup.SKIP) }
        assertTrue(undo.message, undo.success)
        assertSame(before, "after undoing the merge")
    }

    @Test
    fun undoWarnsAboutReviewsRecordedSince() = rig {
        val restore = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }
        val finishedAt = System.currentTimeMillis()
        assertEquals(0, runBlocking { recovery.reviewsSince(finishedAt) })
        sql.execSQL("INSERT INTO review_logs (cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays) VALUES (1, 3, ?, 1, 2)", arrayOf<Any?>(finishedAt + 1000))
        sql.execSQL("INSERT INTO review_logs (cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays) VALUES (2, 3, ?, 1, 2)", arrayOf<Any?>(finishedAt + 2000))
        assertEquals(2, runBlocking { recovery.reviewsSince(finishedAt) })
        assertTrue(restore.success)
    }

    // ---------------------------------------------------------------- Save a copy…, Delete, listing

    @Test
    fun aSavedCopyIsByteForByteTheBackupAndRestoresTheSameData() = rig {
        val before = snapshot()
        val backup = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }.recoveryBackup!!
        val copy = ByteArrayOutputStream()
        runBlocking { recovery.saveCopy(backup, copy) }
        assertArrayEquals(backup.file.readBytes(), copy.toByteArray())
        // The copy is an ordinary full backup: restoring it from elsewhere brings back the same data.
        val restored = runBlocking { repo.restoreBackup(BackupSource { copy.toByteArray().inputStream() }, copy.size().toLong(), SafetyBackup.SKIP) }
        assertTrue(restored.message, restored.success)
        assertSame(before, "restored from the saved copy")
    }

    @Test
    fun deleteRemovesOnlyTheChosenBackupAndItsMetadata() = rig {
        val first = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }.recoveryBackup!!
        val second = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }.recoveryBackup!!
        val storage = runBlocking { recovery.storage() }
        assertEquals(2, storage.count)
        assertEquals(first.sizeBytes + second.sizeBytes, storage.totalBytes)
        assertFalse(storage.excessive)

        assertTrue(runBlocking { recovery.delete(first) })
        assertEquals(listOf(second.fileName), runBlocking { recovery.list() }.map { it.fileName })
        assertFalse(first.file.exists())
        assertFalse(File(dir, first.fileName + RecoveryBackupStore.META).exists())
        assertTrue(File(dir, second.fileName + RecoveryBackupStore.META).exists())
        assertFalse("deleting twice reports failure", runBlocking { recovery.delete(first) })
    }

    @Test
    fun storageUseIsFlaggedWhenLargeOrWhenTheDeviceRunsLow() {
        assertTrue(RecoveryBackupRepository.Storage(3, RecoveryBackupRepository.WARN_TOTAL_BYTES + 1, 10L shl 30).excessive)
        assertTrue("free space below twice the backups", RecoveryBackupRepository.Storage(1, 50L shl 20, 60L shl 20).excessive)
        assertFalse(RecoveryBackupRepository.Storage(1, 50L shl 20, 10L shl 30).excessive)
        assertFalse(RecoveryBackupRepository.Storage(0, 0, 0).excessive)
    }

    // ---------------------------------------------------------------- one data operation at a time

    /** While a restore runs, a backup cannot be deleted or copied, and the launch clean-up waits its turn. */
    @Test
    fun managementIsRefusedWhileARestoreRuns() = rig {
        val existing = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }.recoveryBackup!!
        val inside = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        repo.restoreObserver = { stage -> if (stage == RestoreStage.CLEARED) { inside.complete(Unit); release.await() } }
        runBlocking {
            val running = async(Dispatchers.Default) { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.SKIP) }
            inside.await()
            try {
                recovery.delete(existing)
                fail("delete must be refused while a restore runs")
            } catch (e: DataOperationBusyException) {
                // expected
            }
            try {
                recovery.saveCopy(existing, ByteArrayOutputStream())
                fail("copy must be refused while a restore runs")
            } catch (e: DataOperationBusyException) {
                // expected
            }
            assertEquals("clean-up skipped", 0, recovery.cleanUpIncomplete())
            val second = recovery.restore(existing, SafetyBackup.SKIP)
            assertFalse("a second restore is refused, not queued", second.success)
            release.complete(Unit)
            assertTrue(running.await().success)
        }
        assertTrue(existing.file.exists())
    }

    // ---------------------------------------------------------------- damage and storage

    /** One changed byte inside a word still parses as JSON; the checksum catches it and nothing is restored. */
    @Test
    fun aDamagedRecoveryBackupIsRefused() = rig {
        val backup = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }.recoveryBackup!!
        val bytes = backup.file.readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("\"D1\"") + 1 // byte offset (the file also holds non-ASCII text)
        assertTrue(at > 0)
        RandomAccessFile(backup.file, "rw").use { it.seek(at.toLong()); it.write('X'.code) }
        assertTrue("still valid JSON", checkFullBackup(backup.file.readText(), FullBackupJson) is FullBackupCheck.Valid)
        val before = snapshot()
        val result = runBlocking { recovery.restore(backup, SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertEquals(result.message, TransferOutcome.RecoveryBackupDamaged, result.outcome)
        assertNull(result.recoveryBackup)
        assertSame(before, "damaged backup refused")

        // A truncated file is refused too.
        RandomAccessFile(backup.file, "rw").use { it.setLength(bytes.size / 2L) }
        assertFalse(runBlocking { recovery.restore(backup, SafetyBackup.SKIP) }.success)
        assertSame(before, "truncated backup refused")
    }

    @Test
    fun withoutSpaceForTheSafetyBackupNothingIsChanged() = rig(freeSpace = { 0L }) {
        val before = snapshot()
        val result = runBlocking { repo.restoreBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertEquals(result.message, TransferOutcome.RecoveryBackupFailed(RecoveryBackupException.Reason.INSUFFICIENT_SPACE), result.outcome)
        assertSame(before, "no space")
        assertTrue(store.list().isEmpty())
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(RecoveryBackupStore.PARTIAL) })
        val merge = runBlocking { repo.mergeBackup(BackupSource.of(userBackup), null, SafetyBackup.CREATE, repo.mergePreviewOf(userBackup)) }
        assertFalse(merge.success)
        assertEquals(merge.message, TransferOutcome.RecoveryBackupFailed(RecoveryBackupException.Reason.INSUFFICIENT_SPACE), merge.outcome)
        assertSame(before, "no space (merge)")
    }

    // ---------------------------------------------------------------- a large file

    /**
     * The user's file is read by streaming: the Java-heap growth of reading a large backup the old way (whole file as a
     * String, then a JSON tree) and the new way are logged side by side (`YamoraTestMetrics`), and the new way restores it.
     */
    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun aLargeFileIsReadByStreaming() = rig {
        // Sized so that the old way still fits in an emulator's heap (the engine's large-collection test covers 20 000).
        val cards = 10_000
        val backup = BackupData(
            version = 3,
            decks = listOf(DeckEntity(id = 1, name = "Large", createdAt = 1)),
            cards = (1..cards.toLong()).map {
                CardEntity(id = it, deckId = 1, word = "word$it", meaning = "معنی $it", englishDefinition = "A definition long enough to be realistic for a vocabulary card.", notes = "notes", createdAt = 1, updatedAt = 1)
            },
            reviewLogs = (1..20_000L).map { ReviewLogEntity(id = it, cardId = 1 + it % cards, rating = 3, reviewedAt = it, previousIntervalDays = 1, nextIntervalDays = 2) }
        )
        val file = File(dir.apply { mkdirs() }, "large-user-backup.json")
        file.outputStream().buffered().use { FullBackupJson.encodeToStream(BackupData.serializer(), backup, it) }

        val streamed = heapGrowthKb { assertTrue(readFullBackup(BackupSource.of(file), FullBackupJson, file.length()) is FullBackupCheck.Valid) }
        val asText = heapGrowthKb { assertTrue(checkFullBackup(file.readText(), FullBackupJson) is FullBackupCheck.Valid) }
        Log.i(
            "YamoraTestMetrics",
            "reading a ${file.length() / 1024} KB full backup: streaming ~$streamed KB heap growth | as text + JSON tree ~$asText KB"
        )
        val result = runBlocking { repo.restoreBackup(BackupSource.of(file), file.length(), SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        assertEquals(cards, env.db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM cards").use { it.moveToFirst(); it.getInt(0) })
    }

    private fun heapGrowthKb(block: () -> Unit): Long {
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(200)
        val baseline = runtime.totalMemory() - runtime.freeMemory()
        val peak = AtomicLong(baseline)
        val sampling = AtomicBoolean(true)
        val sampler = thread {
            while (sampling.get()) {
                peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory()) { a, b -> maxOf(a, b) }
                Thread.sleep(5)
            }
        }
        try {
            block()
        } finally {
            sampling.set(false)
            sampler.join()
        }
        return (peak.get() - baseline) / 1024
    }
}
