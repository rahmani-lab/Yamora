package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.ReferenceKind
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.missing
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.restored
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.DatabaseSeeder
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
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
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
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

/**
 * **B2.0.1 — atomic restore.** A full-backup restore either replaces the whole database or leaves it **exactly** as it
 * was (compared row by row, column by column), and the study-deck exclusions follow the database: dropped only after a
 * committed restore, kept otherwise.
 *
 * The original database is the v9 fixture as the v10 migration leaves it (decks incl. the repaired legacy ones, cards,
 * schedules, review history, tags, card links, reading books/chapters with deck links). Failures and cancellations are injected through the repository's test
 * seam; preference-write failures through an isolated preference store. Nothing here reads or writes the app's own
 * database or settings.
 */
@RunWith(AndroidJUnit4::class)
class RestoreSafetyTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Workspace of the backups below — different from the fixture's, so switching is visible. */
    private val restoredPair = 7L

    /** Exclusions set before each restore: a fixture deck, and an id that the backup reuses for an unrelated deck. */
    private val oldExclusions = setOf(4L, 501L)

    private class Fixture(val env: HierarchyTestEnv, val prefs: IsolatedSettings) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        val settings get() = env.settings
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun exclusions() = runBlocking { settings.currentExcludedDeckIds() }
        fun activePair() = runBlocking { settings.currentActivePairId() }
        fun restorePending() = runBlocking { settings.isFullRestorePending() }
        fun restore(text: String, allowEmpty: Boolean = false): ImportResult = runBlocking { repo.restoreBackupJson(text, SafetyBackup.SKIP, allowEmpty) }
        fun launchApp() = runBlocking {
            DatabaseSeeder(env.decks, env.cards, settings, LanguagePairRepository(env.db, settings)).seedIfNeeded()
        }
    }

    private fun withOriginalDatabase(block: Fixture.() -> Unit) {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                runBlocking {
                    env.settings.setActivePairId(1L)
                    env.settings.setDecksIncludedInGlobal(oldExclusions, included = false)
                }
                Fixture(env, prefs).block()
            }
        }
    }

    /** A small, valid backup touching every table. Its deck 501 collides with an old excluded id. */
    private fun backup() = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = restoredPair, sourceCode = "en", targetCode = "de", createdAt = 7, name = "Restored")),
        decks = listOf(
            DeckEntity(id = 501, name = "Restored root", createdAt = 7, languagePairId = restoredPair),
            DeckEntity(id = 502, name = "Restored child", createdAt = 7, languagePairId = restoredPair, parentId = 501)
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
        readingBooks = listOf(ReadingBookEntity(id = 81, title = "Restored book", createdAt = 7, updatedAt = 7, deckId = 501, workspaceId = restoredPair)),
        readingChapters = listOf(ReadingChapterEntity(id = 82, bookId = 81, title = "One", orderIndex = 0, content = "text", createdAt = 7, updatedAt = 7, deckId = 502))
    )

    private fun BackupData.encoded() = json.encodeToString(BackupData.serializer(), this)

    private fun Fixture.assertUnchanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (table in before.tables.keys + after.tables.keys) {
            assertEquals("$context: table $table changed", before.tables[table], after.tables[table])
        }
    }

    /** The old database and its preferences are fully intact. */
    private fun Fixture.assertNothingChanged(before: DatabaseSnapshot, context: String) {
        assertUnchanged(before, context)
        assertEquals("$context: exclusions", oldExclusions, exclusions())
        assertEquals("$context: active workspace", 1L, activePair())
        assertFalse("$context: restore marker left behind", restorePending())
    }

    /** The backup replaced the database and the preferences followed. */
    private fun Fixture.assertRestored(context: String) {
        val exported = json.decodeFromString(BackupData.serializer(), runBlocking { repo.exportBackupJson() })
        val b = backup()
        assertEquals("$context: decks", b.decks.toSet(), exported.decks.toSet())
        assertEquals("$context: cards", b.cards.toSet(), exported.cards.toSet())
        assertEquals("$context: review logs", b.reviewLogs.toSet(), exported.reviewLogs.toSet())
        assertEquals("$context: exclusions dropped", emptySet<Long>(), exclusions())
    }

    // ---------------------------------------------------------------- success and compatibility

    @Test
    fun successfulRestoreReplacesTheWholeDatabaseAndDropsTheOldExclusions() = withOriginalDatabase {
        val b = backup()
        val result = restore(b.encoded())
        assertTrue(result.message, result.success)
        assertEquals(2, result.restored.cards)
        assertEquals("nothing to repair", 0, result.restored.repairedLinks)
        assertTrue("the restored workspace is the active one", result.restored.workspaceSelected)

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
        assertEquals(restoredPair, activePair())
        assertEquals(emptySet<Long>(), exclusions())
        assertFalse(restorePending())
    }

    /** Old excluded id 501 now names an unrelated restored deck: it must take part in global review. */
    @Test
    fun anOldExcludedIdCollidingWithARestoredDeckDoesNotExcludeIt() = withOriginalDatabase {
        assertTrue(501L in exclusions())
        assertTrue(restore(backup().encoded()).success)
        val queued = runBlocking { env.review.buildQueue(null, includeNew = true, respectDailyLimit = false) }.cards.map { it.card.id }
        assertTrue("card 9001 of restored deck 501 is reviewed globally: $queued", 9001L in queued)
    }

    /** A version-1 backup (no workspaces, card links or reading library) still restores. */
    @Test
    fun olderBackupFormatStillRestores() = withOriginalDatabase {
        val old = """
            {"version":1,"exportedAt":0,
             "decks":[{"id":1,"name":"Old deck","createdAt":1,"languagePairId":1}],
             "cards":[{"id":1,"deckId":1,"word":"w","meaning":"m","createdAt":1,"updatedAt":1}],
             "schedules":[{"cardId":1,"state":"NEW","dueAt":1}],
             "tags":[],"cardTags":[],"reviewLogs":[]}
        """.trimIndent()
        val result = restore(old)
        assertTrue(result.message, result.success)
        val s = snapshot()
        assertEquals(1, s.rows("language_pairs")) // the default workspace the restore adds for old backups
        assertEquals(1, s.rows("decks"))
        assertEquals(1, s.rows("cards"))
        assertEquals(1, s.rows("card_schedule"))
    }

    // ---------------------------------------------------------------- rejected before anything is touched

    @Test
    fun documentsThatAreNotFullBackupsChangeNothing() = withOriginalDatabase {
        val cardExport = runBlocking { repo.exportCardsJson() }
        val selective = json.encodeToString(SelectiveBundle.serializer(), SelectiveBundle(decks = listOf(BundleDeck(1, null, "D"))))
        val inputs = mapOf(
            "empty text" to "",
            "broken JSON" to "{",
            "plain text" to "not a backup",
            "JSON array" to "[]",
            "empty JSON object" to "{}",
            "unrelated document" to """{"name":"shopping","items":["milk","eggs"],"version":1}""",
            "settings JSON" to """{"theme_mode":"DARK","daily_new_limit":20,"active_pair_id":1,"excluded_deck_ids":["4"]}""",
            "card export" to cardExport,
            "selective export" to selective,
            "newer format" to backup().copy(version = 4).encoded(),
            "format 0" to backup().copy(version = 0).encoded(),
            "version as text" to backup().encoded().replaceFirst("\"version\":3", "\"version\":\"3\""),
            "wrong types" to """{"version":3,"decks":5,"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        )
        var touched = false
        repo.restoreObserver = { touched = true }
        val before = snapshot()
        for ((name, text) in inputs) {
            val result = restore(text)
            assertFalse("$name must be rejected", result.success)
            assertFalse("$name is not an empty backup", result.needsEmptyBackupConfirmation)
            assertTrue("$name: ${result.message}", result.outcome is TransferOutcome.Refused)
        }
        assertFalse("the restore never started", touched)
        assertNothingChanged(before, "rejected documents")
    }

    /** A real but empty backup is recognised, not restored silently, and restored only after explicit confirmation. */
    @Test
    fun legitimateEmptyBackupNeedsExplicitConfirmation() = withOriginalDatabase {
        val empty = BackupData(version = 3, languagePairs = listOf(LanguagePairEntity(id = restoredPair, sourceCode = "en", targetCode = "de", createdAt = 7))).encoded()
        val before = snapshot()
        val first = restore(empty)
        assertFalse(first.success)
        assertTrue(first.needsEmptyBackupConfirmation)
        assertNothingChanged(before, "unconfirmed empty backup")

        val confirmed = restore(empty, allowEmpty = true)
        assertTrue(confirmed.message, confirmed.success)
        assertEquals(0, snapshot().rows("cards"))
        assertEquals(0, snapshot().rows("decks"))
        assertEquals(1, snapshot().rows("language_pairs"))
        assertEquals(restoredPair, activePair())
    }

    @Test
    fun inconsistentBackupIsRejectedBeforeAnyChange() = withOriginalDatabase {
        val before = snapshot()
        var touched = false
        repo.restoreObserver = { touched = true }
        val broken = backup().let { it.copy(cards = it.cards + CardEntity(id = 9003, deckId = 4242, word = "x", meaning = "m", createdAt = 1, updatedAt = 1)) }
        val result = restore(broken.encoded())
        assertFalse(result.success)
        assertTrue(result.message, result.problem.missing(ReferenceKind.CARD_TO_DECK, 1))
        assertFalse(touched)
        assertNothingChanged(before, "inconsistent")
    }

    /** If even the preparatory preference write fails, nothing is restored. */
    @Test
    fun preparationFailureAbortsBeforeAnyChange() = withOriginalDatabase {
        val before = snapshot()
        var touched = false
        repo.restoreObserver = { touched = true }
        prefs.failWrites = true
        val result = restore(backup().encoded())
        prefs.failWrites = false
        assertFalse(result.success)
        assertEquals(result.message, TransferOutcome.SettingsUnavailable, result.outcome)
        assertFalse(touched)
        assertNothingChanged(before, "preparation failure")
    }

    // ---------------------------------------------------------------- failures inside the transaction roll back

    /** Before any modification (STARTED), right after deletion (CLEARED), during each insert, and at the last insert. */
    @Test
    fun anInjectedFailureAtEveryStageBeforeTheCommitRollsEverythingBack() {
        for (stage in RestoreStage.values().filter { it != RestoreStage.COMMITTED }) withOriginalDatabase {
            val before = snapshot()
            repo.restoreObserver = { if (it == stage) throw IllegalStateException("injected at $stage") }
            val result = restore(backup().encoded())
            assertFalse("failure at $stage must be reported", result.success)
            assertEquals(result.message, TransferOutcome.Failed("IllegalStateException"), result.outcome)
            assertNothingChanged(before, "failure at $stage")
        }
    }

    /** The deletion really happens inside the transaction, with foreign keys enforced, and rollback brings it all back. */
    @Test
    fun failureImmediatelyAfterDeletionRestoresTheOriginal() = withOriginalDatabase {
        val before = snapshot()
        var foreignKeys = -1
        var rowsAfterDeletion = -1
        repo.restoreObserver = { stage ->
            if (stage == RestoreStage.CLEARED) {
                foreignKeys = sql.query("PRAGMA foreign_keys").use { c -> c.moveToFirst(); c.getInt(0) }
                rowsAfterDeletion = DatabaseSnapshot.take(sql).tables.values.sumOf { it.size }
                throw IllegalStateException("injected after deletion")
            }
        }
        assertFalse(restore(backup().encoded()).success)
        assertEquals("foreign keys are enforced during the restore", 1, foreignKeys)
        assertEquals("inside the transaction every table was empty", 0, rowsAfterDeletion)
        assertNothingChanged(before, "after deletion")
    }

    /** With every v9 foreign key enforced, clearing all tables and inserting the backup leaves no violation. */
    @Test
    fun tableClearingIsConsistentWithTheV9ForeignKeys() = withOriginalDatabase {
        assertTrue(restore(backup().encoded()).success)
        val violations = sql.query("PRAGMA foreign_key_check").use { it.count }
        assertEquals(0, violations)
    }

    /**
     * **A genuine database error part-way through the inserts rolls back too.** The database itself raises it: a trigger
     * aborts the review-log insert. By then the transaction has already emptied every table and inserted the backup's
     * workspaces, decks, cards, tags, links and schedules, and the test checks that state from inside the transaction.
     * Afterwards every row of the original database is back.
     *
     * The error used to come from a repeated review-log id. Such a file is now refused before the database is touched
     * (`BackupIdentityRefusalTest`), so it can no longer reach the inserts.
     */
    @Test
    fun databaseErrorDuringInsertionRollsBack() = withOriginalDatabase {
        val b = backup()
        val log = b.reviewLogs.first().id
        sql.execSQL("CREATE TRIGGER injected_failure BEFORE INSERT ON review_logs WHEN new.id = $log BEGIN SELECT RAISE(ABORT, 'injected failure'); END")
        fun ids(table: String): Set<Long> = sql.query("SELECT id FROM `$table`").use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
        val originalCards = ids("cards")
        val before = snapshot()
        val reached = mutableListOf<RestoreStage>()
        var cardsInside: Set<Long>? = null
        var decksInside: Set<Long>? = null
        var logsInside = -1
        repo.restoreObserver = { stage ->
            reached += stage
            // Inside the transaction, just before the review logs are inserted.
            if (stage == RestoreStage.SCHEDULES) {
                cardsInside = ids("cards")
                decksInside = ids("decks")
                logsInside = sql.query("SELECT COUNT(*) FROM review_logs").use { c -> c.moveToFirst(); c.getInt(0) }
            }
        }
        val result = restore(b.encoded())
        assertFalse(result.success)
        assertTrue(result.message, (result.outcome as TransferOutcome.Failed).technical.contains("SQLite"))
        assertEquals("the failure is the review-log insert itself", RestoreStage.SCHEDULES, reached.last())
        assertTrue("the original database had cards", originalCards.isNotEmpty() && originalCards != cardsInside)
        assertEquals("inside the transaction the backup's cards had replaced the original ones", b.cards.map { it.id }.toSet(), cardsInside)
        assertEquals("…and its decks", b.decks.map { it.id }.toSet(), decksInside)
        assertEquals("…and every review log was deleted", 0, logsInside)
        assertNothingChanged(before, "database error")
        assertEquals("the original cards are back", originalCards, ids("cards"))
    }

    // ---------------------------------------------------------------- cancellation around the commit

    private fun Fixture.restoreCancelledAt(stage: RestoreStage): Pair<Job, ImportResult?> {
        var result: ImportResult? = null
        lateinit var job: Job
        repo.restoreObserver = { if (it == stage) { job.cancel(); yield() } }
        runBlocking {
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { result = repo.restoreBackupJson(backup().encoded(), SafetyBackup.SKIP) }
            job.start()
            job.join()
        }
        return job to result
    }

    @Test
    fun cancellationDuringTheInsertsRollsBack() = withOriginalDatabase {
        val before = snapshot()
        val (job, result) = restoreCancelledAt(RestoreStage.CARDS)
        assertTrue(job.isCancelled)
        assertNull("a cancelled restore returns no result", result)
        assertNothingChanged(before, "cancelled during inserts")
    }

    /** The last checkpoint before the commit: still a rollback, and the exclusions stay. */
    @Test
    fun cancellationImmediatelyBeforeTheCommitRollsBack() = withOriginalDatabase {
        val before = snapshot()
        val (job, result) = restoreCancelledAt(RestoreStage.READING_CHAPTERS)
        assertTrue(job.isCancelled)
        assertNull(result)
        assertNothingChanged(before, "cancelled before commit")
    }

    /**
     * After the commit, cancellation changes nothing. The restore completes, preferences included, and its result reaches
     * the cancelled caller as a success: never a failure, and never a cancellation (`BulkOperationCancellationTest`).
     */
    @Test
    fun cancellationAfterTheCommitStillCompletesTheRestore() = withOriginalDatabase {
        val (_, result) = restoreCancelledAt(RestoreStage.COMMITTED)
        assertTrue("a committed restore returns its success to the cancelled caller: $result", result != null && result.success)
        assertRestored("cancelled after commit")
        assertEquals(restoredPair, activePair())
        assertFalse(restorePending())
    }

    // ---------------------------------------------------------------- preference failure after the commit

    @Test
    fun preferenceFailureAfterTheCommitIsReportedAsSuccessAndRecoveredAtTheNextLaunch() = withOriginalDatabase {
        repo.restoreObserver = { if (it == RestoreStage.COMMITTED) prefs.failWrites = true }
        val result = restore(backup().encoded())
        prefs.failWrites = false
        assertTrue("the database was replaced, so this is a success: ${result.message}", result.success)
        assertFalse("the user is asked to choose the restored workspace", result.restored.workspaceSelected)

        // The old exclusions are still stored but ignored from the moment the restore started.
        assertTrue(restorePending())
        assertEquals(emptySet<Long>(), exclusions())
        // The active workspace still names one that no longer exists (only the restored workspace 7 does).
        assertEquals(1L, activePair())

        // The next launch repairs both.
        launchApp()
        assertFalse(restorePending())
        assertEquals(emptySet<Long>(), exclusions())
        assertEquals("the only workspace that exists now", restoredPair, activePair())
        val queued = runBlocking { env.review.buildQueue(null, includeNew = true, respectDailyLimit = false) }.cards.map { it.card.id }
        assertEquals("restored deck 501 (an old excluded id) is reviewed", setOf(9001L, 9002L), queued.toSet())
    }

    @Test
    fun launchMovesAnInvalidActiveWorkspaceToAnExistingOne() = withOriginalDatabase {
        runBlocking { settings.setActivePairId(999L) }
        launchApp()
        assertTrue(activePair() in setOf(1L, 2L))
        assertEquals("no restore was pending, so exclusions are untouched", oldExclusions, exclusions())
    }

    // ---------------------------------------------------------------- other operations keep the exclusions

    @Test
    fun mergeAndSelectiveImportKeepTheExclusions() = withOriginalDatabase {
        runBlocking { repo.mergeBackupJson(backup().encoded(), SafetyBackup.SKIP) }
        assertEquals(oldExclusions, exclusions())
        val bundle = SelectiveBundle(decks = listOf(BundleDeck(1, null, "Imported", cards = listOf(BundleCard(word = "w", meaning = "m")))))
        runBlocking { env.bundle.import(bundle, ImportSelection(setOf(1L), emptySet(), true)) }
        assertEquals(oldExclusions, exclusions())
        assertFalse(restorePending())
    }

    @Test
    fun aFailedRestoreDoesNotPreventTheNextOne() = withOriginalDatabase {
        repo.restoreObserver = { if (it == RestoreStage.SCHEDULES) error("injected") }
        assertFalse(restore(backup().encoded()).success)
        repo.restoreObserver = null
        val result = restore(backup().encoded())
        assertTrue(result.message, result.success)
        assertRestored("after a failed attempt")
    }
}
