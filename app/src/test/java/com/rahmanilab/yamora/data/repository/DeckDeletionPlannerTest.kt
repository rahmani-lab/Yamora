package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Deck deletion plans (B2.2c)**, pure: exact scope (the subtree the hierarchy shows), exact cards and relationships,
 * explicit handling of a deck's own cards, and the safety rule on **stored** links — never leave a surviving deck, of
 * any workspace, pointing at a deleted parent; delete a whole loop, never part of it.
 */
class DeckDeletionPlannerTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1) = DeckRecord(id, parent, ws, "D$id", id)

    /** The v9 fixture's hierarchy: chain 1–6, wide 10, missing parent 20, self 21, loop 22↔23 with 24, cross 25, D2 26, 30. */
    private val v9 = listOf(
        deck(1), deck(2, 1), deck(3, 2), deck(4, 3), deck(5, 4), deck(6, 5),
        deck(10), deck(11, 10), deck(12, 10), deck(13, 10),
        deck(20, 999), deck(21, 21), deck(22, 23), deck(23, 22), deck(24, 23), deck(25, 1, ws = 2), deck(26, 1), deck(30, ws = 2)
    )
    private val v9Cards: Map<Long, List<Long>> = v9.associate { it.id to listOf(it.id * 100, it.id * 100 + 1) }

    private fun plan(id: Long, kind: DeletionKind = DeletionKind.SUBTREE, cards: DirectCards = DirectCards.NoneExpected, decks: List<DeckRecord> = v9, byDeck: Map<Long, List<Long>> = v9Cards) =
        DeckDeletionPlanner.plan(decks, byDeck, id, kind, cards, generation = 7, childDestination = if (kind == DeletionKind.KEEP_DESCENDANTS) ChildDestination.DeletedDecksParent else null)

    private fun ready(p: DeletionPlan) = (p as? DeletionPlan.Ready)?.preview ?: throw AssertionError("expected a plan, got $p")

    // ---------------------------------------------------------------- whole subtree

    @Test
    fun aLeafIsDeletedWithItsOwnCardsOnly() {
        val p = ready(plan(6))
        assertEquals(listOf(DeletedDeck(6, 5, 1)), p.deletedDecks)
        assertEquals(listOf(600L, 601L), p.deletedCardIds)
        assertEquals(0, p.descendantDeckCount)
        assertEquals(2, p.directCardCount)
        assertEquals(7L, p.generation)
    }

    @Test
    fun aSubtreeIsDeletedCompletelyAtAnyDepth() {
        val p = ready(plan(2))
        assertEquals("the selected deck first, then pre-order", listOf(2L, 3L, 4L, 5L, 6L), p.deletedDecks.map { it.id })
        assertEquals((2L..6L).flatMap { listOf(it * 100, it * 100 + 1) }, p.deletedCardIds)
        assertEquals(4, p.descendantDeckCount)
        assertEquals(8, p.descendantCardCount)
        assertTrue(p.reparented.isEmpty() && p.movedCardIds.isEmpty())

        val n = 10_000L
        val chain = (1L..n).map { deck(it, if (it == 1L) null else it - 1) }
        assertEquals(n.toInt(), ready(plan(1, decks = chain, byDeck = emptyMap())).deletedDecks.size)
    }

    @Test
    fun anIncomingLinkFromAnotherWorkspaceRefusesTheDeletionWithoutWideningIt() {
        // Deck 25 (workspace 2) names deck 1 as its parent: deleting 1 would leave it pointing at a missing deck.
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(25L)), plan(1))
        // Deck 25 itself, and everything else, stays deletable.
        assertEquals(listOf(25L), ready(plan(25)).deletedDecks.map { it.id })
    }

    @Test
    fun aWholeLoopMayBeDeletedButNeverPartOfIt() {
        assertEquals("the loop and what hangs below it", listOf(22L, 23L, 24L), ready(plan(22)).deletedDecks.map { it.id })
        assertEquals("22's stored parent is 23", DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(22L)), plan(23))
        assertEquals("24 hangs below the loop; nothing points at it", listOf(24L), ready(plan(24)).deletedDecks.map { it.id })
    }

    @Test
    fun aMissingParentOrASelfLinkDoesNotBlockADeletion() {
        assertEquals(listOf(DeletedDeck(20, 999, 1)), ready(plan(20)).deletedDecks)
        assertEquals(listOf(DeletedDeck(21, 21, 1)), ready(plan(21)).deletedDecks)
    }

    @Test
    fun unrelatedMalformedDataNeverBlocksASafeDeletion() {
        for (id in listOf(10L, 11L, 2L, 26L, 30L)) assertTrue("deck $id", plan(id) is DeletionPlan.Ready)
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.UNKNOWN_DECK, listOf(777L)), plan(777))
    }

    // ---------------------------------------------------------------- keeping the descendants

    @Test
    fun keepingTheDescendantsReattachesTheChildrenToTheParentOrTheTopLevel() {
        val middle = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete))
        assertEquals(listOf(Reparent(4, 3, 2)), middle.reparented)
        assertEquals(listOf(DeletedDeck(3, 2, 1)), middle.deletedDecks)
        assertEquals("3 descendants kept", 3, middle.descendantDeckCount)

        val root = ready(plan(10, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete))
        assertEquals(listOf(Reparent(11, 10, null), Reparent(12, 10, null), Reparent(13, 10, null)), root.reparented)

        // A missing or self parent is not a place to attach children to: they go to the top level.
        val orphan = ready(plan(20, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete, decks = v9 + deck(40, 20)))
        assertEquals(listOf(Reparent(40, 20, null)), orphan.reparented)
        val self = ready(plan(21, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete, decks = v9 + deck(41, 21)))
        assertEquals("the self-link is not a child", listOf(Reparent(41, 21, null)), self.reparented)
    }

    @Test
    fun ownCardsNeedAnExplicitChoice() {
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.DIRECT_CARDS_NEED_A_CHOICE), plan(3, DeletionKind.KEEP_DESCENDANTS))

        val moved = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.MoveTo(2)))
        assertEquals(listOf(300L, 301L), moved.movedCardIds)
        assertEquals(2L, moved.destinationDeckId)
        assertTrue(moved.deletedCardIds.isEmpty())

        val intoADescendant = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.MoveTo(5)))
        assertEquals("a surviving descendant is a valid destination", 5L, intoADescendant.destinationDeckId)

        val deleted = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete))
        assertEquals(listOf(300L, 301L), deleted.deletedCardIds)
        assertTrue(deleted.movedCardIds.isEmpty())
    }

    @Test
    fun withoutOwnCardsNoDestinationIsNeeded() {
        val noCards = v9Cards - 3L
        val p = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.NoneExpected, byDeck = noCards))
        assertEquals(null, p.destinationDeckId)
        assertTrue(p.movedCardIds.isEmpty() && p.deletedCardIds.isEmpty())
        assertEquals(listOf(Reparent(4, 3, 2)), p.reparented)
    }

    @Test
    fun anInvalidDestinationIsRefused() {
        fun dest(to: Long) = plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.MoveTo(to))
        assertEquals("the deleted deck itself", DeletionPlan.Refused(DeletionPlan.Reason.INVALID_DESTINATION, listOf(3L)), dest(3))
        assertEquals("missing", DeletionPlan.Refused(DeletionPlan.Reason.INVALID_DESTINATION, listOf(999L)), dest(999))
        assertEquals("other workspace", DeletionPlan.Refused(DeletionPlan.Reason.INVALID_DESTINATION, listOf(30L)), dest(30))
    }

    @Test
    fun keepingTheDescendantsOfALoopMemberOrOfADeckWithAForeignChildIsRefused() {
        for (id in listOf(22L, 23L)) {
            assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.PART_OF_A_LOOP, listOf(22L, 23L)), plan(id, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete))
        }
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(25L)), plan(1, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete))
    }

    // ---------------------------------------------------------------- what makes a confirmation stale

    @Test
    fun theSameDataGivesTheSamePreviewAndAnyMaterialChangeAnother() {
        val base = ready(plan(2))
        assertEquals(base, ready(plan(2)))
        assertEquals("input order does not matter", base, ready(plan(2, decks = v9.reversed())))

        // A card replaced by another: same count, different identity.
        val swapped = v9Cards + (4L to listOf(400L, 499L))
        assertNotEquals(base, ready(plan(2, byDeck = swapped)))
        // A deck moved within the subtree: same decks, same counts, another relationship.
        val moved = v9.map { if (it.id == 6L) deck(6, 3) else it }
        assertNotEquals(base, ready(plan(2, decks = moved)))
        // Another dataset.
        assertNotEquals(base, ready(DeckDeletionPlanner.plan(v9, v9Cards, 2, DeletionKind.SUBTREE, DirectCards.NoneExpected, generation = 8, childDestination = null)))
        // Another destination or another choice for the own cards.
        val toTwo = ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.MoveTo(2)))
        assertNotEquals(toTwo, ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.MoveTo(1))))
        assertNotEquals(toTwo, ready(plan(3, DeletionKind.KEEP_DESCENDANTS, DirectCards.Delete)))
    }

    // ---------------------------------------------------------------- where the kept sub-decks go (B2.5b, R3)

    private fun keep(id: Long, to: ChildDestination, cards: DirectCards = DirectCards.Delete, decks: List<DeckRecord> = v9) =
        DeckDeletionPlanner.plan(decks, v9Cards, id, DeletionKind.KEEP_DESCENDANTS, cards, generation = 7, childDestination = to)

    @Test
    fun keptSubDecksGoToTheParentTheTopLevelOrAnotherValidDeckEachWhole() {
        val toParent = ready(keep(2, ChildDestination.DeletedDecksParent))
        assertEquals(listOf(Reparent(3, 2, 1)), toParent.reparented)
        assertEquals(ChildDestination.DeletedDecksParent, toParent.childDestination)
        assertEquals(listOf(Reparent(3, 2, null)), ready(keep(2, ChildDestination.TopLevel)).reparented)
        val elsewhere = ready(keep(2, ChildDestination.Deck(11)))
        assertEquals(listOf(Reparent(3, 2, 11)), elsewhere.reparented)
        assertEquals("only the deleted deck goes", listOf(2L), elsewhere.deletedDecks.map { it.id })
        assertEquals("its sub-decks keep their own sub-decks and cards", 4, elsewhere.descendantDeckCount)
        // Every child of a wide deck goes to the same place.
        assertEquals(listOf(11L, 12L, 13L), ready(keep(10, ChildDestination.Deck(1))).reparented.map { it.deckId })
    }

    @Test
    fun invalidPlacesForTheKeptSubDecksAreRefused() {
        val invalid = DeletionPlan.Reason.INVALID_CHILD_DESTINATION
        assertEquals("the deleted deck itself", DeletionPlan.Refused(invalid, listOf(2L)), keep(2, ChildDestination.Deck(2)))
        assertEquals("inside the deleted subtree", DeletionPlan.Refused(invalid, listOf(3L)), keep(2, ChildDestination.Deck(3)))
        assertEquals("deeper inside", DeletionPlan.Refused(invalid, listOf(6L)), keep(2, ChildDestination.Deck(6)))
        assertEquals("another workspace", DeletionPlan.Refused(invalid, listOf(30L)), keep(2, ChildDestination.Deck(30)))
        assertEquals("a missing deck", DeletionPlan.Refused(invalid, listOf(999L)), keep(2, ChildDestination.Deck(999)))
    }

    @Test
    fun theChosenPlaceIsPartOfThePreviewSoChangingItGivesAnotherOne() {
        assertNotEquals(ready(keep(2, ChildDestination.TopLevel)), ready(keep(2, ChildDestination.Deck(11))))
        assertNotEquals(ready(keep(2, ChildDestination.Deck(11))), ready(keep(2, ChildDestination.Deck(12))))
        // A top-level deck: "its parent" is the top level, the same reattachment as choosing the top level.
        assertEquals(ready(keep(10, ChildDestination.TopLevel)).reparented, ready(keep(10, ChildDestination.DeletedDecksParent)).reparented)
    }

    @Test
    fun keepingTheSubDecksWorksAtAnyDepth() {
        val n = 10_000L
        val chain = (1L..n).map { deck(it, if (it == 1L) null else it - 1) } + deck(n + 1)
        val p = ready(DeckDeletionPlanner.plan(chain, emptyMap(), n / 2, DeletionKind.KEEP_DESCENDANTS, DirectCards.NoneExpected, 7, ChildDestination.Deck(n + 1)))
        assertEquals(listOf(Reparent(n / 2 + 1, n / 2, n + 1)), p.reparented)
        assertEquals((n - n / 2).toInt(), p.descendantDeckCount)
    }
}
