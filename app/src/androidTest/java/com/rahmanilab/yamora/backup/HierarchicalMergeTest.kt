package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.CURRENT_FULL_BACKUP_VERSION
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.data.backup.TransferQuestion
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
import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.WorkspaceReason
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.added
import com.rahmanilab.yamora.testsupport.mergePreviewOf
import com.rahmanilab.yamora.testsupport.message
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Hierarchical full-backup merge (B2.6, M1; HD-18; OD-9).** Before B2.6 a merge flattened the backup's hierarchy into
 * the active workspace. Now every deck is recreated at its path in its matched or chosen workspace; a workspace or deck
 * without a single match is a question, never a silent choice; cards already here are kept exactly as they are; added
 * cards bring their schedule, review history, tags and links; the preview's figures are the committed result; a stale
 * preview is refused. Isolated in-memory database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class HierarchicalMergeTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, dir: File) {
        val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)

        /** Every deck's path (workspace id, then names from the top), as a set. */
        fun paths(): Set<Pair<Long, String>> {
            val decks = runBlocking { env.db.deckDao().getAll() }.associateBy { it.id }
            return decks.values.map { d ->
                val names = ArrayList<String>()
                var cur: DeckEntity? = d
                while (cur != null) { names += cur.name; cur = cur.parentId?.let { decks[it] } }
                d.languagePairId to names.reversed().joinToString(" / ")
            }.toSet()
        }

        fun deckAt(workspace: Long, path: String): DeckEntity {
            val decks = runBlocking { env.db.deckDao().getAll() }
            val byId = decks.associateBy { it.id }
            return decks.single { d ->
                val names = ArrayList<String>()
                var cur: DeckEntity? = d
                while (cur != null) { names += cur.name; cur = cur.parentId?.let { byId[it] } }
                d.languagePairId == workspace && names.reversed().joinToString(" / ") == path
            }
        }

        fun card(word: String): CardEntity = runBlocking { env.db.cardDao().getAllCards() }.single { it.word == word }
        fun tagsOf(cardId: Long): Set<String> = sql.query("SELECT t.name FROM tags t JOIN card_tag_cross_ref r ON r.tagId = t.id WHERE r.cardId = $cardId")
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        fun linksOf(cardId: Long): Set<Long> = sql.query("SELECT linkedCardId FROM card_links WHERE cardId = $cardId")
            .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-hmerge-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    runBlocking {
                        val db = env.db
                        db.languagePairDao().insert(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"))
                        // Here already: Book › Unit 1 with the card "alpha" (studied), and an unrelated top-level deck.
                        db.deckDao().insert(DeckEntity(id = 100, name = "Book", createdAt = 1, languagePairId = 1))
                        db.deckDao().insert(DeckEntity(id = 101, name = "Unit 1", createdAt = 2, languagePairId = 1, parentId = 100))
                        db.deckDao().insert(DeckEntity(id = 102, name = "Other", createdAt = 3, languagePairId = 1))
                        db.cardDao().insert(CardEntity(id = 1000, deckId = 101, word = "alpha", meaning = "mine", createdAt = 1, updatedAt = 1))
                        db.cardScheduleDao().upsert(CardScheduleEntity(cardId = 1000, state = "REVIEW", dueAt = 50, repetitions = 6, intervalDays = 21))
                        db.reviewLogDao().insert(ReviewLogEntity(cardId = 1000, rating = 4, reviewedAt = 40, previousIntervalDays = 9, nextIntervalDays = 21))
                        env.settings.setActivePairId(1L)
                    }
                    Rig(env, dir).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * Two workspaces: "Main" (Persian → English, matches this one) and "German" (German → English, matches none). In
     * Main: Book › Unit 1 (here already) › Lesson A (empty), and Book › Unit 2 (cards and a sub-deck, Extra). In German:
     * Verbs › Irregular. "alpha" is also in the file, with other content and progress: it stays as it is here.
     */
    private val incoming = BackupData(
        version = CURRENT_FULL_BACKUP_VERSION,
        languagePairs = listOf(
            LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"),
            LanguagePairEntity(id = 5, sourceCode = "de", targetCode = "en", createdAt = 1, name = "German")
        ),
        decks = listOf(
            DeckEntity(id = 10, name = "Book", createdAt = 1, languagePairId = 1),
            DeckEntity(id = 11, name = "Unit 1", createdAt = 2, languagePairId = 1, parentId = 10),
            DeckEntity(id = 12, name = "Lesson A", createdAt = 3, languagePairId = 1, parentId = 11),
            DeckEntity(id = 13, name = "Unit 2", createdAt = 4, languagePairId = 1, parentId = 10),
            DeckEntity(id = 14, name = "Extra", createdAt = 5, languagePairId = 1, parentId = 13),
            DeckEntity(id = 20, name = "Verbs", createdAt = 6, languagePairId = 5),
            DeckEntity(id = 21, name = "Irregular", createdAt = 7, languagePairId = 5, parentId = 20)
        ),
        cards = listOf(
            CardEntity(id = 1, deckId = 11, word = "ALPHA ", meaning = "theirs", createdAt = 1, updatedAt = 1), // the same card
            CardEntity(id = 2, deckId = 11, word = "beta", meaning = "b", createdAt = 2, updatedAt = 2),
            CardEntity(id = 3, deckId = 13, word = "gamma", meaning = "g", createdAt = 3, updatedAt = 3),
            CardEntity(id = 4, deckId = 14, word = "delta", meaning = "d", createdAt = 4, updatedAt = 4),
            CardEntity(id = 5, deckId = 21, word = "sein", meaning = "to be", createdAt = 5, updatedAt = 5)
        ),
        schedules = listOf(
            CardScheduleEntity(cardId = 1, state = "NEW", dueAt = 1),
            CardScheduleEntity(cardId = 2, state = "REVIEW", dueAt = 99, repetitions = 3, intervalDays = 8),
            CardScheduleEntity(cardId = 3, dueAt = 1), CardScheduleEntity(cardId = 4, dueAt = 1), CardScheduleEntity(cardId = 5, dueAt = 1)
        ),
        tags = listOf(TagEntity(id = 7, name = "verb"), TagEntity(id = 8, name = "core")),
        cardTags = listOf(CardTagCrossRef(2, 8), CardTagCrossRef(5, 7), CardTagCrossRef(5, 8)),
        cardLinks = listOf(CardLinkCrossRef(2, 3), CardLinkCrossRef(3, 2), CardLinkCrossRef(1, 2)),
        reviewLogs = listOf(
            ReviewLogEntity(id = 1, cardId = 1, rating = 1, reviewedAt = 5, previousIntervalDays = 0, nextIntervalDays = 0),
            ReviewLogEntity(id = 2, cardId = 2, rating = 3, reviewedAt = 6, previousIntervalDays = 0, nextIntervalDays = 3),
            ReviewLogEntity(id = 3, cardId = 2, rating = 3, reviewedAt = 7, previousIntervalDays = 3, nextIntervalDays = 8)
        ),
        readingBooks = listOf(ReadingBookEntity(id = 30, title = "Reader", createdAt = 1, updatedAt = 1, deckId = 10, workspaceId = 1)),
        readingChapters = listOf(ReadingChapterEntity(id = 31, bookId = 30, title = "One", orderIndex = 0, content = "text", createdAt = 1, updatedAt = 1, deckId = 13))
    )

    private fun text(b: BackupData = incoming) = FullBackupJson.encodeToString(BackupData.serializer(), b)

    private val newGerman = TransferChoices(workspaces = mapOf(5L to WorkspaceTarget.New))

    /** The tables whose existing rows a merge must never change (it only adds). */
    private val kept = listOf("language_pairs", "decks", "cards", "card_schedule", "review_logs", "tags", "card_tag_cross_ref", "card_links", "reading_books", "reading_chapters")

    private fun assertEveryRowKept(before: DatabaseSnapshot, after: DatabaseSnapshot) {
        for (t in kept) {
            val missing = before.tables[t].orEmpty() - after.tables[t].orEmpty().toSet()
            assertTrue("$t: every existing row unchanged, every column (missing or changed: $missing)", missing.isEmpty())
        }
    }

    @Test
    fun hd18_aMergeRecreatesEveryDeckAtItsPathInItsWorkspace() = rig {
        val before = snapshot()

        // A workspace with no match is a question: nothing is merged until it is answered.
        val open = runBlocking { repo.mergePreviewOf(text()) }
        assertFalse(open.isResolved)
        val question = open.overview.questions.filterIsInstance<TransferQuestion.Workspace>().single()
        assertEquals(5L, question.sourceWorkspaceId)
        assertEquals(WorkspaceReason.NO_MATCH, question.reason)
        assertEquals(TransferOutcome.Unresolved, runBlocking { repo.mergeBackupJson(text(), SafetyBackup.SKIP) }.outcome)
        assertEquals("an unanswered merge changes nothing", before, snapshot())

        // Answered: German becomes a new workspace.
        val preview = runBlocking { repo.mergePreviewOf(text(), newGerman) }
        assertTrue(preview.isResolved)
        val t = text()
        val result = runBlocking { repo.mergeBackup(BackupSource.of(t), t.length.toLong(), SafetyBackup.SKIP, preview) }
        assertTrue(result.message, result.success)

        // Every deck at its path; Book and Unit 1 merged into (not duplicated); German in a new workspace.
        val german = runBlocking { env.db.languagePairDao().getAll() }.single { it.sourceCode == "de" }
        assertEquals("German", german.name)
        assertEquals(
            setOf(
                1L to "Book", 1L to "Book / Unit 1", 1L to "Other", 1L to "Book / Unit 1 / Lesson A", 1L to "Book / Unit 2",
                1L to "Book / Unit 2 / Extra", german.id to "Verbs", german.id to "Verbs / Irregular"
            ),
            paths()
        )
        assertEquals(100L, deckAt(1, "Book").id)
        assertEquals(101L, deckAt(1, "Book / Unit 1").id)

        // The preview's figures are the committed result.
        val counts = result.added
        assertEquals(preview.counts, counts)
        assertEquals(1, counts.workspacesCreated)
        assertEquals(5, counts.decksCreated)
        assertEquals(2, counts.decksMerged)
        assertEquals(4, counts.cardsAdded)
        assertEquals(1, counts.cardsAlreadyThere)
        assertEquals("beta's history (alpha's is not the file's to add)", 2, counts.reviewRecords)
        assertEquals(1, counts.books)
        assertEquals(1, counts.chapters)

        // No existing card, schedule or review record changed: "alpha" is exactly as it was.
        val after = snapshot()
        assertEveryRowKept(before, after)
        assertEquals(1, runBlocking { env.db.cardDao().getAllCards() }.count { it.word.trim().equals("alpha", ignoreCase = true) })
        assertEquals("mine", card("alpha").meaning)
        assertEquals(21, runBlocking { env.db.cardScheduleDao().getByCardId(1000) }!!.intervalDays)
        assertEquals(1, runBlocking { env.db.reviewLogDao().getAll() }.count { it.cardId == 1000L })

        // Added cards bring their schedule, review history, tags and links (to the new ids).
        val beta = card("beta")
        assertEquals(101L, beta.deckId)
        val schedule = runBlocking { env.db.cardScheduleDao().getByCardId(beta.id) }!!
        assertEquals("REVIEW", schedule.state)
        assertEquals(8, schedule.intervalDays)
        assertEquals(listOf(3, 8), runBlocking { env.db.reviewLogDao().getAll() }.filter { it.cardId == beta.id }.sortedBy { it.reviewedAt }.map { it.nextIntervalDays })
        assertEquals(setOf("core"), tagsOf(beta.id))
        val gamma = card("gamma")
        assertEquals(setOf(gamma.id), linksOf(beta.id))
        assertEquals(setOf(beta.id), linksOf(gamma.id))
        assertEquals("a link from a card already here to an added card is added (the card itself is unchanged)", setOf(beta.id), linksOf(1000))
        val sein = card("sein")
        assertEquals(deckAt(german.id, "Verbs / Irregular").id, sein.deckId)
        assertEquals(setOf("verb", "core"), tagsOf(sein.id))
        assertEquals(deckAt(1, "Book / Unit 2 / Extra").id, card("delta").deckId)

        // The book, linked to its decks at their new places.
        sql.query("SELECT deckId, workspaceId, id FROM reading_books WHERE title = 'Reader'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(100L, c.getLong(0))
            assertEquals(1L, c.getLong(1))
            val book = c.getLong(2)
            sql.query("SELECT deckId FROM reading_chapters WHERE bookId = $book").use { ch ->
                assertTrue(ch.moveToFirst())
                assertEquals(deckAt(1, "Book / Unit 2").id, ch.getLong(0))
            }
        }

        // Merging the same file again adds nothing (every deck and card is there now).
        val again = runBlocking { repo.mergeBackupJson(text(), SafetyBackup.SKIP, TransferChoices(workspaces = mapOf(5L to WorkspaceTarget.Existing(german.id)))) }
        assertTrue(again.message, again.success)
        assertEquals(0, again.added.cardsAdded)
        assertEquals(0, again.added.decksCreated)
        assertEquals(after.tables.filterKeys { it in kept }, snapshot().tables.filterKeys { it in kept })
    }

    /** OD-9: several decks of the same name at one place is an ambiguity, answered explicitly; never a silent pick. */
    @Test
    fun anAmbiguousDeckIsAQuestionAndTheAnswerIsFollowed() = rig {
        runBlocking { env.db.deckDao().insert(DeckEntity(id = 103, name = "book", createdAt = 4, languagePairId = 1)) } // legacy duplicate name
        val preview = runBlocking { repo.mergePreviewOf(text(), newGerman) }
        assertFalse(preview.isResolved)
        val question = preview.overview.questions.filterIsInstance<TransferQuestion.Deck>().single()
        assertEquals(10L, question.sourceDeckId)
        assertEquals(listOf(100L, 103L), question.candidates.map { it.deckId })
        val before = snapshot()
        assertEquals(TransferOutcome.Unresolved, runBlocking { repo.mergeBackupJson(text(), SafetyBackup.SKIP, newGerman) }.outcome)
        assertEquals(before, snapshot())

        val into103 = newGerman.copy(decks = mapOf(10L to DeckChoice.Into(103)))
        val result = runBlocking { repo.mergeBackupJson(text(), SafetyBackup.SKIP, into103) }
        assertTrue(result.message, result.success)
        assertEquals("Unit 1 is new below the chosen deck", 103L, deckAt(1, "book / Unit 1").parentId)
        assertEquals(deckAt(1, "book / Unit 1").id, card("beta").deckId)
        assertEquals("the card already here is in the other Book: added below the chosen one", 2, runBlocking { env.db.cardDao().getAllCards() }.count { it.word.trim().equals("alpha", ignoreCase = true) })

        // A separate deck: a new top-level "Book" beside the others.
        val separate = runBlocking { repo.mergeBackupJson(text(), SafetyBackup.SKIP, newGerman.copy(workspaces = mapOf(5L to WorkspaceTarget.New), decks = mapOf(10L to DeckChoice.Separate))) }
        assertTrue(separate.message, separate.success)
        assertEquals(3, runBlocking { env.db.deckDao().getAll() }.count { it.parentId == null && it.name.equals("book", ignoreCase = true) })
    }

    /** The preview is planned again inside the commit's transaction: a change of the data or of the file refuses it. */
    @Test
    fun aStalePreviewIsRefusedAndChangesNothing() = rig {
        val t = text()
        val preview = runBlocking { repo.mergePreviewOf(t, newGerman) }
        // The data changed: a second "Book" at the top level makes the plan different.
        runBlocking { env.db.deckDao().insert(DeckEntity(id = 104, name = "Book", createdAt = 9, languagePairId = 1)) }
        val before = snapshot()
        val stale = runBlocking { repo.mergeBackup(BackupSource.of(t), t.length.toLong(), SafetyBackup.CREATE, preview) }
        assertEquals(stale.message, TransferOutcome.Stale, stale.outcome)
        assertEquals(before, snapshot())
        assertTrue("no recovery backup for a refused merge", store.list().isEmpty())

        // The file changed after its preview (another file under the same name): refused too.
        runBlocking { env.db.deckDao().deleteById(104) }
        val fresh = runBlocking { repo.mergePreviewOf(t, newGerman) }
        val edited = text(incoming.copy(cards = incoming.cards + CardEntity(id = 6, deckId = 13, word = "epsilon", meaning = "e", createdAt = 6, updatedAt = 6)))
        val before2 = snapshot()
        val changed = runBlocking { repo.mergeBackup(BackupSource.of(edited), edited.length.toLong(), SafetyBackup.SKIP, fresh) }
        assertEquals(changed.message, TransferOutcome.Stale, changed.outcome)
        assertEquals(before2, snapshot())
    }

    /**
     * A restore in between — even of the same data, so every id is reused — makes every earlier preview stale: a merge
     * preview and a card-file preview are refused, and nothing is written.
     */
    @Test
    fun aPreviewMadeBeforeARestoreIsRefusedEvenWithTheSameIds() = rig {
        val t = text()
        val merge = runBlocking { repo.mergePreviewOf(t, newGerman) }
        val cardFile = runBlocking { repo.exportCardsJson() }
        val cards = (runBlocking { repo.previewCardFile(cardFile, ImportExportRepository.CardFileFormat.CARDS) } as ImportExportRepository.PreviewResult.Ready).preview
        val same = runBlocking { repo.exportBackupJson() }
        assertTrue(runBlocking { repo.restoreBackupJson(same, SafetyBackup.SKIP) }.success)
        val before = snapshot()
        assertEquals(TransferOutcome.Stale, runBlocking { repo.mergeBackup(BackupSource.of(t), t.length.toLong(), SafetyBackup.SKIP, merge) }.outcome)
        assertEquals(TransferOutcome.Stale, runBlocking { repo.importCardFile(cards) }.outcome)
        assertEquals(before, snapshot())
    }

    /** A merge with a recovery backup: Undo gives back exactly the data from before. */
    @Test
    fun undoingAHierarchicalMergeRestoresTheDataExactly() = rig {
        val before = snapshot()
        val result = runBlocking { repo.mergeBackupJson(text(), SafetyBackup.CREATE, newGerman) }
        assertTrue(result.message, result.success)
        val recovery = result.recoveryBackup ?: error("no recovery backup")
        val undo = runBlocking { repo.restoreBackupJson(recovery.file.readText(), SafetyBackup.SKIP) }
        assertTrue(undo.message, undo.success)
        val after = snapshot()
        for (t in before.tables.keys.filter { it != "dictionary_cache" }) assertEquals("undo: $t", before.tables[t], after.tables[t])
    }
}
