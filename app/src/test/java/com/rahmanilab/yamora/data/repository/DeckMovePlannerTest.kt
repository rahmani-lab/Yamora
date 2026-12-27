package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * **Move previews (B2.5a, R2)**, pure: a move takes the whole subtree; it is refused onto the deck itself, into its own
 * subtree (also through the stored links of malformed data), into another workspace and under a missing deck; moving to
 * the parent it already has changes nothing; the preview names every deck that moves, so any change to them makes a
 * confirmation stale.
 */
class DeckMovePlannerTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1) = DeckRecord(id, parent, ws, "D$id", id)

    // 1 › 2 › 3, 2 › 4; 5; 9 in workspace 2; 20 ↔ 21 (a stored loop, older data) with 22 below 20
    private val decks = listOf(deck(1), deck(2, 1), deck(3, 2), deck(4, 2), deck(5), deck(9, ws = 2), deck(20, 21), deck(21, 20), deck(22, 20))

    private fun plan(id: Long, to: Long?, d: List<DeckRecord> = decks, cards: Int = 0) = DeckMovePlanner.plan(d, cards, id, to, generation = 3)

    @Test
    fun aMovePreviewNamesTheWholeSubtreeItsOldAndNewParentAndTheDataset() {
        val p = (plan(2, 5, cards = 12) as MovePlan.Ready).preview
        // The subtree in the hierarchy's order (siblings newest first: 4 was created after 3).
        assertEquals(MovePreview(2, 1, fromParentId = 1, toParentId = 5, subtreeDeckIds = listOf(2, 4, 3), cardCount = 12, generation = 3), p)
        assertEquals(2, p.subDeckCount)
        assertEquals("promotion to the top level", null, (plan(3, null) as MovePlan.Ready).preview.toParentId)
        assertEquals("an independent deck moves under another", listOf(5L), (plan(5, 3) as MovePlan.Ready).preview.subtreeDeckIds)
    }

    @Test
    fun invalidMovesAreRefusedAndMovingToTheCurrentParentChangesNothing() {
        assertEquals(MovePlan.Refused(MoveCheck.Reason.ONTO_ITSELF), plan(2, 2))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), plan(1, 3))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), plan(2, 4))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.OTHER_WORKSPACE), plan(2, 9))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.UNKNOWN_PARENT), plan(2, 99))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.UNKNOWN_DECK), plan(98, 1))
        // Older data where 20 and 21 name each other: checked on the stored links, so no move closes another loop.
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), plan(20, 22))
        assertEquals(MovePlan.Unchanged, plan(20, 21))
        assertEquals(MovePlan.Unchanged, plan(3, 2))
        assertEquals(MovePlan.Unchanged, plan(1, null))
    }

    @Test
    fun anyChangeToTheMovingDecksGivesADifferentPreview() {
        val before = (plan(2, 5) as MovePlan.Ready).preview
        assertNotEquals("a deck added below", before, (plan(2, 5, decks + deck(30, 3)) as MovePlan.Ready).preview)
        assertNotEquals("a card added", before, (plan(2, 5, cards = 1) as MovePlan.Ready).preview)
        assertNotEquals("another dataset", before, (DeckMovePlanner.plan(decks, 0, 2, 5, generation = 4) as MovePlan.Ready).preview)
        assertEquals("unrelated decks do not matter", before, (plan(2, 5, decks + deck(31, 5)) as MovePlan.Ready).preview)
    }

    @Test
    fun deepChainsArePlannedWithoutRecursion() {
        val n = 100_000L
        val chain = (1L..n).map { deck(it, if (it == 1L) null else it - 1) } + deck(n + 1)
        assertEquals((n / 2..n).toList(), (plan(n / 2, n + 1, chain) as MovePlan.Ready).preview.subtreeDeckIds)
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), plan(1, n, chain))
    }
}
