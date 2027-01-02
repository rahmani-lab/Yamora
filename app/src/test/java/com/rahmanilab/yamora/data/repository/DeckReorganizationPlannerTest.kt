package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.repository.ReorganizationKind.GROUP
import com.rahmanilab.yamora.data.repository.ReorganizationKind.MERGE
import com.rahmanilab.yamora.data.repository.ReorganizationPlan.Reason
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckScope.DIRECT
import com.rahmanilab.yamora.domain.hierarchy.DeckScope.SUBTREE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Merge and Group Decks: the planner (M2)**, pure. Each card is processed once however the selections overlap; only
 * decks inside the selected scopes can be deleted, and only when left empty (R-4); a merge of no cards is refused (R-4);
 * groups move whole hierarchies and keep their exclusions (D-1, R-3); every user-visible aspect is part of the preview's
 * equality (R-6); invalid and unsafe requests are refused.
 */
class DeckReorganizationPlannerTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1, name: String = "D$id") = DeckRecord(id, parent, ws, name, id)

    // Workspace 1: Book(1) › Unit 1(2) › Vocab(3), Unit 1(2) › Grammar(4), Book(1) › Unit 2(5); Travel(6) › Airport(7);
    // Empty(8). Workspace 2: Other(9). Older, malformed data: 20 ↔ 21, a stored loop.
    private val decks = listOf(
        deck(1, name = "Book"), deck(2, 1, name = "Unit 1"), deck(3, 2, name = "Vocab"), deck(4, 2, name = "Grammar"),
        deck(5, 1, name = "Unit 2"), deck(6, name = "Travel"), deck(7, 6, name = "Airport"), deck(8, name = "Empty"),
        deck(9, ws = 2, name = "Other"), deck(20, 21, name = "Loop A"), deck(21, 20, name = "Loop B")
    )
    private val cards = mapOf(
        1L to listOf(101L, 102L), 2L to listOf(201L), 3L to listOf(301L, 302L), 4L to listOf(401L), 5L to listOf(501L),
        6L to listOf(601L), 7L to listOf(701L, 702L), 20L to listOf(2001L)
    )

    private fun request(
        kind: ReorganizationKind,
        selections: Map<Long, com.rahmanilab.yamora.domain.hierarchy.DeckScope>,
        name: String = "New deck",
        parent: Long? = null,
        deleteEmptied: Boolean = false,
        include: Boolean = true
    ) = ReorganizationRequest(kind, workspaceId = 1, selections = selections, name = name, parentId = parent, deleteEmptied = deleteEmptied, includeInDailyReview = include)

    private fun plan(
        r: ReorganizationRequest,
        d: List<DeckRecord> = decks,
        c: Map<Long, List<Long>> = cards,
        excluded: Set<Long> = emptySet(),
        generation: Long = 7
    ) = DeckReorganizationPlanner.plan(d, c, excluded, r, generation)

    private fun ready(r: ReorganizationRequest, excluded: Set<Long> = emptySet()) = (plan(r, excluded = excluded) as ReorganizationPlan.Ready).preview

    // ------------------------------------------------------------------------------------------------ Merge

    @Test
    fun anAncestorWithItsSubtreeCoversItsDescendantsAndEveryCardMovesOnce() {
        val p = ready(request(MERGE, mapOf(1L to SUBTREE, 3L to DIRECT, 2L to SUBTREE), name = "  All of Book  "))
        assertEquals("the name is trimmed", "All of Book", p.name)
        assertEquals(listOf(101L, 102L, 201L, 301L, 302L, 401L, 501L), p.movedCardIds)
        assertEquals(setOf(1L, 2L, 3L), p.selections.map { it.deck.id }.toSet())
        assertEquals("covered by Book, processed once with it", 1L, p.selections.single { it.deck.id == 2L }.coveredBy)
        assertEquals(1L, p.selections.single { it.deck.id == 3L }.coveredBy)
        assertEquals(null, p.selections.single { it.deck.id == 1L }.coveredBy)
        assertEquals(2, p.coveredCount)
        assertEquals("each scope's own figure, for the preview", 7, p.selections.single { it.deck.id == 1L }.cardCount)
        assertEquals(listOf("Book", "Unit 1", "Vocab"), p.selections.single { it.deck.id == 3L }.deck.path)
    }

    @Test
    fun anAncestorWithItsOwnCardsDoesNotCoverADescendantWithItsSubtreeAndTheUnionCountsEachCardOnce() {
        val p = ready(request(MERGE, mapOf(1L to DIRECT, 2L to SUBTREE, 4L to DIRECT)))
        assertEquals(listOf(101L, 102L, 201L, 301L, 302L, 401L), p.movedCardIds)
        assertEquals(null, p.selections.single { it.deck.id == 1L }.coveredBy)
        assertEquals(null, p.selections.single { it.deck.id == 2L }.coveredBy)
        assertEquals("Grammar is inside Unit 1's subtree", 2L, p.selections.single { it.deck.id == 4L }.coveredBy)
        assertEquals("Unit 2 is not selected", false, 501L in p.movedCardIds)
    }

    @Test
    fun deletionOnlyConsidersTheSelectedScopesAndOnlyDecksLeftEmpty() {
        // Book with its own cards only: its sub-decks stay, so Book stays too. Travel with its subtree: both left empty.
        val p = ready(request(MERGE, mapOf(1L to DIRECT, 6L to SUBTREE), deleteEmptied = true))
        assertEquals(listOf(101L, 102L, 601L, 701L, 702L), p.movedCardIds)
        assertEquals("children before parents", listOf(7L, 6L), p.deletedDecks.map { it.id })
        assertEquals(listOf(listOf("Travel", "Airport"), listOf("Travel")), p.deletedDecks.map { it.path })
        assertEquals(listOf(RemainingDeck(AffectedDeck(1, listOf("Book")), cards = 0, subDecks = 2)), p.keptDecks)
        // Nothing outside the scopes is ever deleted: not the sub-decks of a deck selected with its own cards, not the
        // empty deck nobody selected, not other workspaces.
        val deleted = p.deletedDecks.map { it.id }.toSet()
        assertTrue(listOf(2L, 3L, 4L, 5L, 8L, 9L).none { it in deleted })
    }

    @Test
    fun keepingTheSourceDecksDeletesNothing() {
        val p = ready(request(MERGE, mapOf(6L to SUBTREE), deleteEmptied = false))
        assertEquals(emptyList<AffectedDeck>(), p.deletedDecks)
        assertEquals(emptyList<RemainingDeck>(), p.keptDecks)
        assertEquals(listOf(601L, 701L, 702L), p.movedCardIds)
    }

    @Test
    fun aMergeOfNoCardsIsRefusedSoNoEmptyDeckIsCreated() {
        assertEquals(ReorganizationPlan.Refused(Reason.NO_CARDS), plan(request(MERGE, mapOf(8L to SUBTREE))))
        // Book's own cards are 101 and 102; Empty holds none: that selection alone holds no cards either.
        assertEquals(ReorganizationPlan.Refused(Reason.NO_CARDS), plan(request(MERGE, mapOf(8L to DIRECT), deleteEmptied = true)))
    }

    @Test
    fun theNewDeckCannotBePlacedInADeckThisMergeDeletes() {
        assertEquals(ReorganizationPlan.Refused(Reason.PARENT_DELETED, listOf(7L)), plan(request(MERGE, mapOf(6L to SUBTREE), parent = 7, deleteEmptied = true)))
        val kept = ready(request(MERGE, mapOf(6L to SUBTREE), parent = 7, deleteEmptied = false))
        assertEquals(7L, kept.parentId)
        assertEquals(listOf("Travel", "Airport"), kept.parentPath)
    }

    @Test
    fun cardsFromExcludedDecksAreCountedAndTheDailyReviewChoiceIsKept() {
        val p = ready(request(MERGE, mapOf(6L to SUBTREE, 2L to DIRECT), include = false), excluded = setOf(7L, 9L))
        assertEquals("Airport's two cards", 2, p.cardsFromExcludedDecks)
        assertEquals(false, p.includeInDailyReview)
        assertEquals(false, p.selections.single { it.deck.id == 6L }.excluded)
    }

    // ------------------------------------------------------------------------------------------------ Group

    @Test
    fun aGroupMovesEachTopSelectionWithItsWholeHierarchyAndDeletesNothing() {
        // D-1: in Group mode every deck moves with its subtree, whatever scope was passed.
        val p = ready(request(GROUP, mapOf(2L to DIRECT, 3L to DIRECT, 6L to DIRECT), name = "Languages"), excluded = setOf(3L, 7L))
        assertEquals(listOf(2L, 6L), p.movingDecks.map { it.deck.id }.sorted())
        val unit1 = p.movingDecks.single { it.deck.id == 2L }
        assertEquals(1L, unit1.fromParentId)
        assertEquals(3, unit1.subtreeDeckCount)
        assertEquals(4, unit1.subtreeCardCount)
        assertEquals("exclusions kept and named (R-3)", listOf(3L), unit1.excludedInSubtree)
        assertEquals(listOf(7L), p.movingDecks.single { it.deck.id == 6L }.excludedInSubtree)
        assertEquals(2L, p.selections.single { it.deck.id == 3L }.coveredBy)
        assertTrue(p.selections.all { it.scope == SUBTREE })
        assertEquals(emptyList<Long>(), p.movedCardIds)
        assertEquals(emptyList<AffectedDeck>(), p.deletedDecks)
        // Book keeps its own cards and Unit 2; the top level is no deck.
        assertEquals(listOf(RemainingDeck(AffectedDeck(1, listOf("Book")), cards = 2, subDecks = 1)), p.formerParents)
    }

    @Test
    fun aGroupCannotBePlacedInsideASelectedDeck() {
        assertEquals(ReorganizationPlan.Refused(Reason.PARENT_INSIDE_SELECTION, listOf(3L)), plan(request(GROUP, mapOf(2L to SUBTREE), parent = 3)))
        assertEquals(ReorganizationPlan.Refused(Reason.PARENT_INSIDE_SELECTION, listOf(2L)), plan(request(GROUP, mapOf(2L to SUBTREE), parent = 2)))
        assertEquals(5L, ready(request(GROUP, mapOf(2L to SUBTREE), parent = 5)).parentId)
    }

    // ------------------------------------------------------------------------------------------------ refusals

    @Test
    fun invalidRequestsAreRefused() {
        assertEquals(ReorganizationPlan.Refused(Reason.EMPTY_SELECTION), plan(request(MERGE, emptyMap())))
        assertEquals(ReorganizationPlan.Refused(Reason.BLANK_NAME), plan(request(MERGE, mapOf(1L to DIRECT), name = "  ")))
        assertEquals(ReorganizationPlan.Refused(Reason.UNKNOWN_DECK, listOf(99L)), plan(request(MERGE, mapOf(1L to DIRECT, 99L to DIRECT))))
        assertEquals(ReorganizationPlan.Refused(Reason.OTHER_WORKSPACE, listOf(9L)), plan(request(GROUP, mapOf(9L to SUBTREE))))
        assertEquals(ReorganizationPlan.Refused(Reason.OTHER_WORKSPACE, listOf(9L)), plan(request(MERGE, mapOf(1L to DIRECT), parent = 9)))
        assertEquals(ReorganizationPlan.Refused(Reason.UNKNOWN_PARENT, listOf(98L)), plan(request(MERGE, mapOf(1L to DIRECT), parent = 98)))
    }

    @Test
    fun decksInALoopOfOlderDataAreNeverMoved() {
        val refused = ReorganizationPlan.Refused(Reason.PART_OF_A_LOOP, listOf(20L, 21L))
        assertEquals(refused, plan(request(GROUP, mapOf(20L to SUBTREE))))
        assertEquals(refused, plan(request(MERGE, mapOf(21L to DIRECT))))
    }

    @Test
    fun aDeckStillTheStoredParentOfADeckThatStaysIsNotDeleted() {
        // 30 is stored below Airport (7) but in another workspace: the view cannot show it there, the link is still stored.
        val malformed = decks + deck(30, 7, ws = 2, name = "Stray")
        val p = plan(request(MERGE, mapOf(6L to SUBTREE), deleteEmptied = true), d = malformed)
        assertEquals(ReorganizationPlan.Refused(Reason.SURVIVING_REFERENCE, listOf(30L)), p)
        // Keeping the source decks deletes nothing, so it is allowed.
        assertTrue(plan(request(MERGE, mapOf(6L to SUBTREE)), d = malformed) is ReorganizationPlan.Ready)
    }

    // ------------------------------------------------------------------------------------------------ equality (R-6)

    @Test
    fun anyMaterialChangeMakesThePreviewDifferent() {
        val r = request(MERGE, mapOf(1L to SUBTREE), deleteEmptied = true)
        val base = ready(r)
        assertEquals("the same inputs: an equal preview", base, ready(r))
        fun changed(d: List<DeckRecord> = decks, c: Map<Long, List<Long>> = cards, ex: Set<Long> = emptySet(), gen: Long = 7) =
            (DeckReorganizationPlanner.plan(d, c, ex, r, gen) as ReorganizationPlan.Ready).preview
        assertNotEquals("a renamed deck on a path", base, changed(d = decks.map { if (it.id == 2L) it.copy(name = "Unit One") else it }))
        assertNotEquals("a card added", base, changed(c = cards + (5L to listOf(501L, 502L))))
        assertNotEquals("an exclusion", base, changed(ex = setOf(2L)))
        assertNotEquals("another dataset", base, changed(gen = 8))
        assertNotEquals("the deletion scope", base, ready(r.copy(deleteEmptied = false)))
        assertNotEquals("the daily-review choice", base, ready(r.copy(includeInDailyReview = false)))
        assertNotEquals("the place", base, ready(r.copy(parentId = 6)))
        // Group: a moved deck's former parent.
        val g = request(GROUP, mapOf(2L to SUBTREE))
        assertNotEquals(ready(g), (plan(g, d = decks.map { if (it.id == 2L) it.copy(parentId = 6) else it }) as ReorganizationPlan.Ready).preview)
    }
}
