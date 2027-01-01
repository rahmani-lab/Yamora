package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.testsupport.message
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.DatabaseSeeder
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.readFullBackup
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testing.KillableRestoreService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * **Process termination (B2.0.2b).** A real restore — with its pre-restore recovery backup — runs in a separate process
 * ([KillableRestoreService], debug builds only) on an isolated file database, preference file and recovery folder, and
 * that process is killed with SIGKILL at a representative stage. Then, as the app would at its next launch, this test
 * reopens the database (SQLite recovers its journal), lists the recovery backups, runs the launch recovery, and checks:
 *
 * * the database is intact and is **either** exactly the data before the restore (killed before the commit) **or**
 *   exactly the restored backup (killed after it) — never a mixture;
 * * a recovery backup that was published is listed, its metadata agrees with the file, and it restores (Undo after
 *   the restart) exactly the data from before; one that was not yet published is never listed, and its leftovers are
 *   removed by the clean-up;
 * * launch recovery clears the restore marker, keeps a valid active workspace and changes no learning data.
 *
 * A SIGKILL ends the process; data already written to files survives it (power loss is a different event, which
 * `fsync` addresses and an emulator cannot reproduce).
 */
@RunWith(AndroidJUnit4::class)
class ProcessKillTest {

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class Case(val root: File) {
        val database = File(root, "kill-test.db")
        val preferences = File(root, "settings.preferences_pb")
        val recoveryDir = File(root, "recovery-backups")
        val backup = File(root, "incoming.json")
        val status = File(root, "status.txt")
    }

    /** A user's full-backup file: workspace 7 with a deck tree, 400 cards with progress, history, tags, links and reading. */
    private val incoming: BackupData = run {
        val decks = (1..5L).map { DeckEntity(id = 100 + it, name = "R$it", createdAt = 1, languagePairId = 7, parentId = if (it == 1L) null else 101) }
        val cards = (1..400L).map { CardEntity(id = 1000 + it, deckId = 101 + it % 5, word = "restored$it", meaning = "m$it", createdAt = it, updatedAt = it) }
        BackupData(
            version = 3,
            exportedAt = 1,
            languagePairs = listOf(LanguagePairEntity(id = 7, sourceCode = "en", targetCode = "de", createdAt = 1, name = "Restored")),
            decks = decks,
            cards = cards,
            schedules = cards.map { CardScheduleEntity(cardId = it.id, state = "REVIEW", dueAt = 5, repetitions = 2, intervalDays = 3) },
            tags = listOf(TagEntity(id = 50, name = "restored")),
            cardTags = cards.take(50).map { CardTagCrossRef(cardId = it.id, tagId = 50) },
            cardLinks = listOf(CardLinkCrossRef(cardId = 1001, linkedCardId = 1002)),
            reviewLogs = cards.take(200).mapIndexed { i, c ->
                ReviewLogEntity(id = 5000L + i, cardId = c.id, rating = 3, reviewedAt = 10, previousIntervalDays = 1, nextIntervalDays = 3)
            },
            readingBooks = listOf(ReadingBookEntity(id = 60, title = "Book", createdAt = 1, updatedAt = 1, deckId = 101, workspaceId = 7)),
            readingChapters = (1..3).map {
                ReadingChapterEntity(id = 70L + it, bookId = 60, title = "Ch$it", orderIndex = it, content = "text $it", createdAt = 1, updatedAt = 1)
            }
        )
    }

    // ---------------------------------------------------------------- one test per stage

    /** Writing the recovery backup: the temporary file is complete and fsynced, not yet verified or published. */
    @Test fun killedWhileTheRecoveryBackupIsWritten() = killAt(RecoveryBackupStore.Step.SYNCED.name, published = false, committed = false)

    @Test fun killedAfterTheRecoveryBackupIsVerified() = killAt(RecoveryBackupStore.Step.VERIFIED.name, published = false, committed = false)

    /** The metadata is in place, the backup itself is not: neither may be listed. */
    @Test fun killedBetweenMetadataAndBackup() = killAt(RecoveryBackupStore.Step.METADATA_PUBLISHED.name, published = false, committed = false)

    @Test fun killedRightAfterTheRecoveryBackupIsPublished() = killAt(RecoveryBackupStore.Step.PUBLISHED.name, published = true, committed = false)

    /** Every table emptied inside the transaction. */
    @Test fun killedAfterTheTablesAreCleared() = killAt(RestoreStage.CLEARED.name, published = true, committed = false)

    @Test fun killedWhileCardsAreInserted() = killAt(RestoreStage.CARDS.name, published = true, committed = false)

    /** The last insert; only the commit was left. */
    @Test fun killedJustBeforeTheCommit() = killAt(RestoreStage.READING_CHAPTERS.name, published = true, committed = false)

    /** Committed; the preference step (workspace, exclusions, marker) never ran. */
    @Test fun killedAfterTheCommitBeforeThePreferences() = killAt(RestoreStage.COMMITTED.name, published = true, committed = true)

    // ---------------------------------------------------------------- the scenario

    private fun killAt(stage: String, published: Boolean, committed: Boolean) {
        val case = Case(File(ctx.noBackupFilesDir, "kill-test-${UUID.randomUUID()}").apply { mkdirs() })
        try {
            val before = prepare(case)
            val restored = referenceRestore()
            val started = System.currentTimeMillis()
            runUntilKilled(case, stage)
            Log.i("YamoraTestMetrics", "process kill at $stage: ${System.currentTimeMillis() - started} ms from start to process death")
            assertEquals("the restore process must die at the planned stage", KillableRestoreService.KILLED_AT + stage, case.status.readText())

            // --- the next launch: what the app sees
            val leftovers = case.recoveryDir.listFiles().orEmpty().map { it.name }
            openDatabase(case).use { db ->
                val sql = db.openHelper.writableDatabase
                assertEquals("ok", sql.query("PRAGMA integrity_check").use { it.moveToFirst(); it.getString(0) })
                assertEquals("no broken relationship", 0, sql.query("PRAGMA foreign_key_check").use { it.count })
                val expected = if (committed) restored else before
                assertSnapshot(expected, DatabaseSnapshot.take(sql), if (committed) "restored data" else "data from before the restore")

                val store = RecoveryBackupStore(case.recoveryDir, CompactBackupJson, AndroidFileSync::syncDirectory)
                val listed = store.list()
                assertEquals("published recovery backups listed after the restart (files: $leftovers)", if (published) 1 else 0, listed.size)
                if (!published) assertTrue("the kill left an incomplete file behind: $leftovers", leftovers.isNotEmpty())
                store.cleanUpIncomplete()
                val remaining = case.recoveryDir.listFiles().orEmpty().map { it.name }.toSet()
                assertEquals(
                    "after the clean-up only published backups and their metadata remain",
                    listed.flatMap { listOf(it.fileName, it.fileName + RecoveryBackupStore.META) }.toSet(),
                    remaining
                )

                // Launch recovery, exactly as DatabaseSeeder runs it at start-up.
                Prefs(ctx, case.preferences).use { prefs ->
                    val settings = prefs.repository
                    assertTrue("the restore marker survived the kill", runBlocking { settings.isFullRestorePending() })
                    val pairs = LanguagePairRepository(db, settings)
                    runBlocking { DatabaseSeeder(DeckRepository(db.deckDao(), db), CardRepository(db), settings, pairs).seedIfNeeded() }
                    assertFalse(runBlocking { settings.isFullRestorePending() })
                    val active = runBlocking { settings.currentActivePairId() }
                    assertEquals("the active workspace exists", 1, sql.query("SELECT COUNT(*) FROM language_pairs WHERE id = $active").use { it.moveToFirst(); it.getInt(0) })
                    if (committed) assertEquals("the restored workspace", 7L, active)
                    assertSnapshot(expected, DatabaseSnapshot.take(sql), "launch recovery changes no learning data")

                    if (published) {
                        val backup = listed.single()
                        assertEquals(RecoveryOperation.RESTORE, backup.operation)
                        assertEquals("metadata size", backup.file.length(), backup.sizeBytes)
                        assertEquals("metadata checksum", sha256(backup.file), backup.sha256)
                        val decoded = (readFullBackup(BackupSource.of(backup.file), FullBackupJson, backup.sizeBytes) as FullBackupCheck.Valid).backup
                        assertEquals("metadata summary", RecoveryBackupSummary.of(decoded), backup.summary)

                        // Undo after the restart: restore the recovery backup through the normal pipeline.
                        val repo = ImportExportRepository(db, DeckRepository(db.deckDao(), db), CardRepository(db), settings, store)
                        val undo = runBlocking { repo.restoreRecoveryBackup(backup, SafetyBackup.SKIP) }
                        assertTrue(undo.message, undo.success)
                        assertSnapshot(before, DatabaseSnapshot.take(sql), "undo after the restart")
                    }
                }
            }
        } finally {
            case.root.deleteRecursively()
        }
    }

    /** The database before the restore: the v9 fixture as migrated to v10, workspace 1 active, deck 2 excluded from review. */
    private fun prepare(case: Case): DatabaseSnapshot {
        val before = openDatabase(case).use { db ->
            V9Fixture.writeMigrated(db.openHelper.writableDatabase)
            DatabaseSnapshot.take(db.openHelper.readableDatabase)
        }
        Prefs(ctx, case.preferences).use { prefs ->
            runBlocking {
                prefs.repository.setActivePairId(1L)
                prefs.repository.setDeckIncludedInGlobal(2L, false)
            }
        }
        case.backup.writeText(FullBackupJson.encodeToString(BackupData.serializer(), incoming))
        return before
    }

    /** What a completed restore of [incoming] looks like, made in memory by the same pipeline. */
    private fun referenceRestore(): DatabaseSnapshot {
        val db = Room.inMemoryDatabaseBuilder(ctx, YamoraDatabase::class.java).build()
        val dir = File(ctx.cacheDir, "kill-reference-${UUID.randomUUID()}")
        try {
            return Prefs(ctx, File(dir, "settings.preferences_pb")).use { prefs ->
                val repo = ImportExportRepository(db, DeckRepository(db.deckDao(), db), CardRepository(db), prefs.repository, null)
                val result = runBlocking { repo.restoreBackupJson(FullBackupJson.encodeToString(BackupData.serializer(), incoming), SafetyBackup.SKIP) }
                assertTrue(result.message, result.success)
                DatabaseSnapshot.take(db.openHelper.readableDatabase)
            }
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    private fun runUntilKilled(case: Case, stage: String) {
        val bound = LinkedBlockingQueue<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                bound.offer(service)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        assertTrue(ctx.bindService(Intent(ctx, KillableRestoreService::class.java), connection, Context.BIND_AUTO_CREATE))
        try {
            val binder = bound.poll(60, TimeUnit.SECONDS) ?: error("the restore service did not start")
            val died = CountDownLatch(1)
            binder.linkToDeath({ died.countDown() }, 0)
            val args = Bundle().apply {
                putString(KillableRestoreService.ARG_DATABASE, case.database.absolutePath)
                putString(KillableRestoreService.ARG_PREFERENCES, case.preferences.absolutePath)
                putString(KillableRestoreService.ARG_RECOVERY_DIR, case.recoveryDir.absolutePath)
                putString(KillableRestoreService.ARG_BACKUP, case.backup.absolutePath)
                putString(KillableRestoreService.ARG_KILL_AT, stage)
                putString(KillableRestoreService.ARG_STATUS, case.status.absolutePath)
            }
            val data = Parcel.obtain()
            try {
                data.writeBundle(args)
                binder.transact(KillableRestoreService.START, data, null, IBinder.FLAG_ONEWAY)
            } finally {
                data.recycle()
            }
            assertTrue(
                "the restore process did not end: " + case.status.takeIf { it.isFile }?.readText(),
                died.await(180, TimeUnit.SECONDS)
            )
        } finally {
            ctx.unbindService(connection)
        }
    }

    private fun openDatabase(case: Case): YamoraDatabase =
        Room.databaseBuilder(ctx, YamoraDatabase::class.java, case.database.absolutePath).allowMainThreadQueries().build()

    private inline fun <T> YamoraDatabase.use(block: (YamoraDatabase) -> T): T = try {
        block(this)
    } finally {
        close()
    }

    private fun assertSnapshot(expected: DatabaseSnapshot, actual: DatabaseSnapshot, context: String) {
        for (t in expected.tables.keys + actual.tables.keys) assertEquals("$context: $t", expected.tables[t], actual.tables[t])
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** A settings store on [file] that is fully closed again (one DataStore per file and process at a time). */
    private class Prefs(context: Context, file: File) : AutoCloseable {
        private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val repository = SettingsRepository(context, PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))

        override fun close() = runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }
}
