package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Atomic full-backup merge (B2.0.2).** A merge adds everything or nothing; its semantics (deck matching by name,
 * duplicate skipping, new ids, schedules carried, no review history, chapters by title) are unchanged. Isolated
 * database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class AtomicMergeTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, val dir: File) {
        val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun merge(safety: SafetyBackup = SafetyBackup.SKIP): ImportResult = runBlocking { repo.mergeBackupJson(incoming(), safety) }
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-merge-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                    runBlocking { env.settings.setActivePairId(1L) }
                    Rig(env, dir).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * Into the fixture's workspace 1: deck "D1" exists there (its card "w100" is a duplicate), deck "New deck" does not.
     * Four cards: a duplicate, a blank word, and two new ones (one with progress and a review log). One reading book with
     * a new chapter.
     */
    private fun incoming(): String = FullBackupJson.encodeToString(
        BackupData.serializer(),
        BackupData(
            version = 3,
            decks = listOf(DeckEntity(id = 1, name = "D1", createdAt = 1), DeckEntity(id = 2, name = "New deck", createdAt = 1)),
            cards = listOf(
                CardEntity(id = 11, deckId = 1, word = "w100", meaning = "duplicate", createdAt = 1, updatedAt = 1),
                CardEntity(id = 12, deckId = 1, word = " ", meaning = "blank", createdAt = 1, updatedAt = 1),
                CardEntity(id = 13, deckId = 2, word = "brand-new", meaning = "new", createdAt = 1, updatedAt = 1),
                CardEntity(id = 14, deckId = 1, word = "also-new", meaning = "new", createdAt = 1, updatedAt = 1)
            ),
            schedules = listOf(CardScheduleEntity(cardId = 13, state = "REVIEW", dueAt = 5, repetitions = 4, intervalDays = 12)),
            reviewLogs = listOf(ReviewLogEntity(id = 900, cardId = 13, rating = 3, reviewedAt = 4, previousIntervalDays = 3, nextIntervalDays = 12)),
            readingBooks = listOf(ReadingBookEntity(id = 1, title = "Book", createdAt = 1, updatedAt = 1)),
            readingChapters = listOf(ReadingChapterEntity(id = 7, bookId = 1, title = "A new chapter", orderIndex = 0, content = "text", createdAt = 1, updatedAt = 1))
        )
    )

    private fun Rig.assertUnchanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$context: $t", before.tables[t], after.tables[t])
    }

    @Test
    fun mergeSemanticsAreUnchanged() = rig {
        val before = snapshot()
        val result = merge()
        assertTrue(result.message, result.success)
        assertEquals(2, result.imported)
        assertEquals(2, result.skipped)
        assertTrue(result.message, result.message.contains("Added 1 reading chapter"))
        val after = snapshot()
        assertEquals(before.rows("cards") + 2, after.rows("cards"))
        assertEquals("one new deck, matched by name otherwise", before.rows("decks") + 1, after.rows("decks"))
        assertEquals("review history is not merged", before.rows("review_logs"), after.rows("review_logs"))
        val brandNew = runBlocking { env.db.cardDao().getAllCards() }.single { it.word == "brand-new" }
        assertTrue("new id, not the backup's", brandNew.id != 13L)
        val schedule = runBlocking { env.db.cardScheduleDao().getByCardId(brandNew.id) }!!
        assertEquals("progress carried", 12, schedule.intervalDays)
        assertEquals(1, runBlocking { env.db.cardDao().getAllCards() }.count { it.word == "w100" })
    }

    /** Before B2.0.2 a failure part-way left a partial merge; now nothing is added. */
    @Test
    fun aFailurePartWayAddsNothing() = rig {
        val before = snapshot()
        repo.mergeObserver = { index -> if (index == 2) error("injected after the third card") }
        val result = merge()
        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("Nothing was added"))
        assertUnchanged(before, "failure part-way")
    }

    private fun Rig.mergeCancelledAfterCard(index: Int): Pair<Job, ImportResult?> {
        var result: ImportResult? = null
        lateinit var job: Job
        repo.mergeObserver = { if (it == index) { job.cancel(); yield() } }
        runBlocking {
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { result = repo.mergeBackupJson(incoming(), SafetyBackup.SKIP) }
            job.start()
            job.join()
        }
        return job to result
    }

    @Test
    fun cancellationPartWayAddsNothing() = rig {
        val before = snapshot()
        val (job, result) = mergeCancelledAfterCard(1)
        assertTrue(job.isCancelled)
        assertNull(result)
        assertUnchanged(before, "cancelled part-way")
    }

    /** Cancelled at the last checkpoint: still before the commit, so still nothing is added. */
    @Test
    fun cancellationAtTheLastCardAddsNothing() = rig {
        val before = snapshot()
        val (job, _) = mergeCancelledAfterCard(3)
        assertTrue(job.isCancelled)
        assertUnchanged(before, "cancelled at the last card")
    }

    @Test
    fun withASafetyBackupTheBackupIsExactlyTheDataBeforeTheMerge() = rig {
        val before = snapshot()
        val result = merge(SafetyBackup.CREATE)
        assertTrue(result.message, result.success)
        val recovery = result.recoveryBackup ?: error("no recovery backup")
        val undo = runBlocking { repo.restoreBackupJson(recovery.file.readText(), SafetyBackup.SKIP) }
        assertTrue(undo.message, undo.success)
        val after = snapshot()
        for (t in before.tables.keys.filter { it != "dictionary_cache" }) assertEquals("undo: $t", before.tables[t], after.tables[t])
    }

    @Test
    fun aFailedMergeKeepsItsSafetyBackupAndTheData() = rig {
        val before = snapshot()
        repo.mergeObserver = { index -> if (index == 1) error("injected") }
        val result = merge(SafetyBackup.CREATE)
        assertFalse(result.success)
        assertUnchanged(before, "failed merge")
        assertEquals("the published recovery backup is kept", 1, store.list().size)
        assertTrue(result.recoveryBackup != null)
    }
}
