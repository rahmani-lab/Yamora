package com.rahmanilab.yamora.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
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
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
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

/**
 * **B2.0.1 — atomic restore.** Regression tests replacing the HD-10 reproduction: a full-backup restore either
 * replaces the whole database or leaves it **exactly** as it was (compared row by row, column by column).
 *
 * The original database is the v9 fixture (decks incl. legacy-dirty ones, cards, schedules, review history, tags,
 * card links, reading books/chapters with deck links). Failures are injected through the repository's test seam at
 * every stage of the restore transaction.
 *
 * Isolation: in-memory databases. The backups use the currently active workspace id, so the one preference a
 * successful restore writes (the active workspace) is rewritten with its current value.
 */
@RunWith(AndroidJUnit4::class)
class RestoreSafetyTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private class Fixture(val env: HierarchyTestEnv) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
    }

    private fun withOriginalDatabase(block: Fixture.() -> Unit) = HierarchyTestEnv().use { env ->
        V9Fixture.write(env.db.openHelper.writableDatabase)
        Fixture(env).block()
    }

    /** A small, valid backup touching every table, in the active workspace. */
    private fun backup(pair: Long) = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = pair, sourceCode = "en", targetCode = "de", createdAt = 7, name = "Restored")),
        decks = listOf(
            DeckEntity(id = 501, name = "Restored root", createdAt = 7, languagePairId = pair),
            DeckEntity(id = 502, name = "Restored child", createdAt = 7, languagePairId = pair, parentId = 501)
        ),
        cards = listOf(
            CardEntity(id = 9001, deckId = 501, word = "Haus", meaning = "house", createdAt = 7, updatedAt = 8),
            CardEntity(id = 9002, deckId = 502, word = "Baum", meaning = "tree", createdAt = 7, updatedAt = 8)
        ),
        schedules = listOf(
            CardScheduleEntity(cardId = 9001, state = "REVIEW", dueAt = 100, repetitions = 4, intervalDays = 9, difficulty = 4.2, stability = 20.0),
            CardScheduleEntity(cardId = 9002, state = "NEW", dueAt = 100)
        ),
        tags = listOf(TagEntity(id = 61, name = "restored")),
        cardTags = listOf(CardTagCrossRef(cardId = 9001, tagId = 61)),
        cardLinks = listOf(CardLinkCrossRef(cardId = 9001, linkedCardId = 9002)),
        reviewLogs = listOf(ReviewLogEntity(id = 71, cardId = 9001, rating = 4, reviewedAt = 50, previousIntervalDays = 3, nextIntervalDays = 9)),
        readingBooks = listOf(ReadingBookEntity(id = 81, title = "Restored book", createdAt = 7, updatedAt = 7, deckId = 501, workspaceId = pair)),
        readingChapters = listOf(ReadingChapterEntity(id = 82, bookId = 81, title = "One", orderIndex = 0, content = "text", createdAt = 7, updatedAt = 7, deckId = 502))
    )

    private fun BackupData.encoded() = json.encodeToString(BackupData.serializer(), this)

    private fun Fixture.assertUnchanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (table in before.tables.keys + after.tables.keys) {
            assertEquals("$context: table $table changed", before.tables[table], after.tables[table])
        }
    }

    // ---------------------------------------------------------------- success and compatibility

    @Test
    fun successfulRestoreReplacesTheWholeDatabase() = withOriginalDatabase {
        val b = backup(env.pair)
        val result = runBlocking { repo.restoreBackupJson(b.encoded()) }
        assertTrue(result.message, result.success)
        assertEquals("Restored 2 card(s) from backup.", result.message)

        val exported = json.decodeFromString(BackupData.serializer(), runBlocking { repo.exportBackupJson() })
        assertEquals(b.languagePairs.toSet(), exported.languagePairs.toSet())
        assertEquals(b.decks.toSet(), exported.decks.toSet())
        assertEquals(b.cards.toSet(), exported.cards.toSet())
        assertEquals(b.schedules.toSet(), exported.schedules.toSet())
        assertEquals(b.tags.toSet(), exported.tags.toSet())
        assertEquals(b.cardTags.toSet(), exported.cardTags.toSet())
        assertEquals(b.cardLinks.toSet(), exported.cardLinks.toSet())
        assertEquals(b.reviewLogs.toSet(), exported.reviewLogs.toSet())
        assertEquals(b.readingBooks.toSet(), exported.readingBooks.toSet())
        assertEquals(b.readingChapters.toSet(), exported.readingChapters.toSet())
        assertEquals("nothing of the original database survives", 0, snapshot().rows("dictionary_cache"))
        assertEquals(env.pair, runBlocking { env.settings.currentActivePairId() })
    }

    /** A version-1 backup (no card links, no reading library, no workspace list) still restores, as before. */
    @Test
    fun olderBackupFormatStillRestores() = withOriginalDatabase {
        val pair = env.pair
        val old = """
            {"version":1,"exportedAt":0,
             "languagePairs":[{"id":$pair,"sourceCode":"fa","targetCode":"en","createdAt":1}],
             "decks":[{"id":1,"name":"Old deck","createdAt":1,"languagePairId":$pair}],
             "cards":[{"id":1,"deckId":1,"word":"w","meaning":"m","createdAt":1,"updatedAt":1}],
             "schedules":[{"cardId":1,"state":"NEW","dueAt":1}],
             "tags":[],"cardTags":[],"reviewLogs":[]}
        """.trimIndent()
        val result = runBlocking { repo.restoreBackupJson(old) }
        assertTrue(result.message, result.success)
        val s = snapshot()
        assertEquals(1, s.rows("decks"))
        assertEquals(1, s.rows("cards"))
        assertEquals(1, s.rows("card_schedule"))
        assertEquals(0, s.rows("reading_books"))
    }

    // ---------------------------------------------------------------- rejected before anything is touched

    @Test
    fun malformedBackupsChangeNothing() = withOriginalDatabase {
        val before = snapshot()
        var touched = false
        repo.restoreObserver = { touched = true }
        for (text in listOf("", "{", "not a backup", "[]", """{"decks": 5}""", """{"cards":[{"id":"x"}]}""")) {
            val result = runBlocking { repo.restoreBackupJson(text) }
            assertFalse("'$text' must fail", result.success)
            assertTrue(result.message.contains("not changed"))
        }
        assertFalse("the database transaction was never started", touched)
        assertUnchanged(before, "malformed")
    }

    @Test
    fun inconsistentBackupIsRejectedBeforeAnyChange() = withOriginalDatabase {
        val before = snapshot()
        var touched = false
        repo.restoreObserver = { touched = true }
        val broken = backup(env.pair).let { it.copy(cards = it.cards + CardEntity(id = 9003, deckId = 4242, word = "x", meaning = "m", createdAt = 1, updatedAt = 1)) }
        val result = runBlocking { repo.restoreBackupJson(broken.encoded()) }
        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("1 card(s) refer to a deck"))
        assertFalse(touched)
        assertUnchanged(before, "inconsistent")
    }

    // ---------------------------------------------------------------- failures inside the transaction roll back

    /** Covers: before any modification (STARTED), right after deletion (CLEARED), during insertion, and the last step. */
    @Test
    fun anInjectedFailureAtEveryStageRollsEverythingBack() {
        for (stage in RestoreStage.values()) withOriginalDatabase {
            val before = snapshot()
            repo.restoreObserver = { if (it == stage) throw IllegalStateException("injected at $stage") }
            val result = runBlocking { repo.restoreBackupJson(backup(env.pair).encoded()) }
            assertFalse("failure at $stage must be reported", result.success)
            assertTrue(result.message, result.message.contains("not changed"))
            assertUnchanged(before, "failure at $stage")
        }
    }

    /** Proves the deletion really happened inside the transaction, and that rollback brings everything back. */
    @Test
    fun failureImmediatelyAfterDeletionRestoresTheOriginal() = withOriginalDatabase {
        val before = snapshot()
        var cardsSeenAfterDeletion = -1
        repo.restoreObserver = { stage ->
            if (stage == RestoreStage.CLEARED) {
                cardsSeenAfterDeletion = sql.query("SELECT COUNT(*) FROM cards").use { c -> c.moveToFirst(); c.getInt(0) }
                throw IllegalStateException("injected after deletion")
            }
        }
        val result = runBlocking { repo.restoreBackupJson(backup(env.pair).encoded()) }
        assertFalse(result.success)
        assertEquals("inside the transaction every table was empty", 0, cardsSeenAfterDeletion)
        assertUnchanged(before, "after deletion")
    }

    /** A genuine database error part-way through (duplicate review-log ids) rolls back too. */
    @Test
    fun databaseErrorDuringInsertionRollsBack() = withOriginalDatabase {
        val before = snapshot()
        val b = backup(env.pair).let { it.copy(reviewLogs = it.reviewLogs + it.reviewLogs.first().copy(rating = 1)) }
        val result = runBlocking { repo.restoreBackupJson(b.encoded()) }
        assertFalse(result.success)
        assertTrue(result.message, result.message.contains("SQLite"))
        assertUnchanged(before, "database error")
    }

    @Test
    fun cancellationDuringTheRestoreRollsBackAndPropagates() = withOriginalDatabase {
        val before = snapshot()
        var result: Any? = null
        lateinit var job: Job
        repo.restoreObserver = { if (it == RestoreStage.CARDS) { job.cancel(); yield() } }
        runBlocking {
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { result = repo.restoreBackupJson(backup(env.pair).encoded()) }
            job.start()
            job.join()
        }
        assertTrue(job.isCancelled)
        assertNull("a cancelled restore returns no result", result)
        assertUnchanged(before, "cancelled")
    }

    @Test
    fun aFailedRestoreDoesNotPreventTheNextOne() = withOriginalDatabase {
        repo.restoreObserver = { if (it == RestoreStage.SCHEDULES) error("injected") }
        assertFalse(runBlocking { repo.restoreBackupJson(backup(env.pair).encoded()) }.success)
        repo.restoreObserver = null
        val result = runBlocking { repo.restoreBackupJson(backup(env.pair).encoded()) }
        assertTrue(result.message, result.success)
        assertEquals(2, snapshot().rows("cards"))
    }
}
