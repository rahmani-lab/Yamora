package com.rahmanilab.yamora.hierarchy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Behaviour that is correct today and must stay correct** through phases B2.1–B2.7 (regression baseline).
 * Unlike the known-defect reproductions (all retired by B2.4c; see `HIERARCHY_BASELINE.md`), nothing here is expected
 * to change.
 *
 * Isolation: in-memory databases only; the app's settings are only read (see [HierarchyTestEnv]).
 */
@RunWith(AndroidJUnit4::class)
class HierarchyBaselineInvariantsTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    private fun HierarchyTestEnv.assumeNoExclusions() =
        assumeTrue("needs no decks excluded from global review in this device's settings",
            runBlocking { settings.currentExcludedDeckIds() }.isEmpty())

    /** The global session reviews every depth, each card once. */
    @Test
    fun globalQueueCoversEveryDepthWithoutDuplicates() = env { e ->
        e.assumeNoExclusions()
        e.chain(5)
        assertEquals(10 to 10, e.queue(null))
        val ids = e.queueCardIds(null)
        assertEquals(ids.size, ids.toSet().size)
    }

    /** Studying one deck never queues a card twice. */
    @Test
    fun deckQueueHasNoDuplicates() = env { e ->
        val ids = e.chain(3)
        val queued = e.queueCardIds(ids[0])
        assertEquals(queued.size, queued.toSet().size)
    }

    /** A leaf deck studies exactly its own cards. */
    @Test
    fun leafDeckStudiesItsOwnCards() = env { e ->
        val ids = e.chain(3)
        assertEquals(2 to 2, e.queue(ids[2]))
    }

    /** Home's counts are workspace-wide and include every depth. */
    @Test
    fun homeCountsIncludeEveryDepth() = env { e ->
        e.chain(5)
        runBlocking {
            assertEquals(10, e.stats.observeDueCountForPair(e.pair).first())
            assertEquals(10, e.stats.observeNewCountForPair(e.pair).first())
            assertEquals(25, e.stats.observeTotalCardsForPair(e.pair).first())
        }
    }

    /** Selective export of a subtree carries every level; importing it rebuilds the same shape; re-importing adds nothing. */
    @Test
    fun selectiveBundleRoundTripPreservesTheHierarchy() {
        val bundle = HierarchyTestEnv().use { src ->
            val ids = src.chain(5)
            runBlocking { src.bundle.export(setOf(ids[0]), emptySet(), false, true) }
        }
        assertEquals(5, bundle.decks.size)
        HierarchyTestEnv().use { dst ->
            val selection = ImportSelection(bundle.decks.map { it.id }.toSet(), emptySet(), false)
            val first = runBlocking { dst.bundle.import(bundle, selection) }
            assertEquals(5, first.decksCreated)
            assertEquals(25, dst.cardCount())
            val byId = dst.allDecks().associateBy { it.id }
            val pathOfL4 = generateSequence(dst.allDecks().single { it.name == "L4" }) { d -> d.parentId?.let { byId[it] } }.map { it.name }.toList()
            assertEquals(listOf("L4", "L3", "L2", "L1", "L0"), pathOfL4)
            assertTrue(dst.integrity().clean)

            val second = runBlocking { dst.bundle.import(bundle, selection) }
            assertEquals(0, second.decksCreated)
            assertEquals(5, second.decksReused)
            assertEquals(5, dst.allDecks().size)
            assertEquals(25, dst.cardCount())
        }
    }

    /** The bundle importer breaks parent cycles and self-parents instead of storing them. */
    @Test
    fun bundleImportBreaksCycles() = env { e ->
        val card = { i: Int -> listOf(BundleCard(word = "w$i", meaning = "m")) }
        val decks = listOf(
            BundleDeck(id = 1, parentId = 2, name = "A", cards = card(1)),
            BundleDeck(id = 2, parentId = 1, name = "B", cards = card(2)),
            BundleDeck(id = 3, parentId = 3, name = "Self", cards = card(3))
        )
        runBlocking { e.bundle.import(SelectiveBundle(decks = decks), ImportSelection(setOf(1L, 2L, 3L), emptySet(), true)) }
        assertEquals(3, e.allDecks().size)
        assertTrue(e.integrity().clean)
    }

    /**
     * Deleting a deck row removes exactly its own cards and everything that hangs off those cards (schedule, review
     * history, tag links, card links) — and nothing belonging to other decks. This is the cascade the deletion
     * semantics of B2.2 build on, and that B2.3's table rebuild must not trigger by accident.
     */
    @Test
    fun deckRowDeletionCascadesOnlyToItsOwnCards() = env { e ->
        val gone = e.deck("Gone")
        val kept = e.deck("Kept")
        val goneCards = e.fill(gone, due = 1, new = 1, learned = 1)
        val keptCards = e.fill(kept, due = 1, new = 1, learned = 1)
        runBlocking {
            val tag = e.db.tagDao().insertTag(TagEntity(name = "t"))
            (goneCards + keptCards).forEach { e.db.tagDao().insertCrossRef(CardTagCrossRef(cardId = it, tagId = tag)) }
            (goneCards + keptCards).forEach { e.db.reviewLogDao().insert(ReviewLogEntity(cardId = it, rating = 3, reviewedAt = e.now, previousIntervalDays = 1, nextIntervalDays = 2)) }
            e.db.cardLinkDao().insertAll(listOf(CardLinkCrossRef(cardId = keptCards[0], linkedCardId = keptCards[1]), CardLinkCrossRef(cardId = keptCards[0], linkedCardId = goneCards[0])))
        }
        val before = e.integrity().rows
        e.deleteSubtree(gone)
        val after = e.integrity().rows
        assertEquals(before.getValue("cards") - 3, after.getValue("cards"))
        assertEquals(before.getValue("card_schedule") - 3, after.getValue("card_schedule"))
        assertEquals(before.getValue("review_logs") - 3, after.getValue("review_logs"))
        assertEquals(before.getValue("card_tag_cross_ref") - 3, after.getValue("card_tag_cross_ref"))
        assertEquals(1, after.getValue("card_links"))
        assertEquals(before.getValue("tags"), after.getValue("tags"))
        runBlocking { keptCards.forEach { assertNotNull(e.db.cardScheduleDao().getByCardId(it)) } }
    }

    /** Moving a card to another deck keeps its id, schedule and review history. */
    @Test
    fun movingACardKeepsItsIdentityAndHistory() = env { e ->
        val from = e.deck("From")
        val to = e.deck("To")
        val card = e.fill(from, due = 1, new = 0, learned = 0).single()
        runBlocking {
            e.db.reviewLogDao().insert(ReviewLogEntity(cardId = card, rating = 3, reviewedAt = e.now, previousIntervalDays = 1, nextIntervalDays = 5))
            val schedule = e.db.cardScheduleDao().getByCardId(card)
            e.db.cardDao().update(e.db.cardDao().getById(card)!!.copy(deckId = to))
            assertEquals(to, e.db.cardDao().getById(card)!!.deckId)
            assertEquals(schedule, e.db.cardScheduleDao().getByCardId(card))
            assertEquals(1, e.db.reviewLogDao().getAll().count { it.cardId == card })
        }
    }

    /**
     * Reading books and chapters reference their decks softly (no foreign key, by design): deleting those decks leaves
     * the book and its chapters intact with a dangling reference the reader tolerates.
     */
    @Test
    fun readingDeckReferencesAreSoft() = env { e ->
        val bookDeck = e.deck("Book")
        val chapterDeck = e.deck("Chapter 1", bookDeck)
        runBlocking {
            val book = e.db.readingDao().insertBook(ReadingBookEntity(title = "Book", createdAt = e.now, updatedAt = e.now, deckId = bookDeck, workspaceId = e.pair))
            e.db.readingDao().insertChapter(ReadingChapterEntity(bookId = book, title = "Chapter 1", orderIndex = 0, content = "text", createdAt = e.now, updatedAt = e.now, deckId = chapterDeck))
        }
        e.deleteSubtree(chapterDeck)
        e.deleteSubtree(bookDeck)
        runBlocking {
            assertEquals(1, e.db.readingDao().getAllBooks().size)
            assertEquals(1, e.db.readingDao().getAllChapters().size)
        }
        assertEquals(2, e.integrity().readingDanglingDeckRefs)
    }

    /** Decks stay inside their workspace: the Decks screen of the active workspace never shows another workspace's decks. */
    @Test
    fun decksScreenShowsOnlyTheActiveWorkspace() = env { e ->
        e.deck("Mine")
        e.deck("Theirs", pair = e.pair + 1)
        assertEquals(setOf("Mine"), e.visibleOnDecksScreen())
    }

    /** The integrity probe agrees with a hand-built clean tree (guards the probe itself). */
    @Test
    fun integrityProbeOnACleanTree() = env { e ->
        e.chain(4)
        val r = e.integrity()
        assertTrue(r.clean)
        assertEquals(4, r.decks)
        assertEquals(1, r.roots)
        assertEquals(3, r.maxDepth)
        assertEquals(20, r.rows.getValue("cards"))
    }
}
