package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The destinations a deck management action may offer (B2.5)**, pure: a move never into the deck itself or its own
 * subtree; kept sub-decks never into the deleted deck or its subtree, never into another workspace or a missing deck;
 * own cards anywhere in the workspace but the deleted deck. Linear and iterative at any depth.
 */
class DeckDestinationsTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1) = DeckRecord(id, parent, ws, "D$id", id)

    // 1 › 2 › 3, 1 › 4; 5 › 6; 7 in workspace 2
    private val forest = DeckForest.build(listOf(deck(1), deck(2, 1), deck(3, 2), deck(4, 1), deck(5), deck(6, 5), deck(7, ws = 2)))

    @Test
    fun aMoveIsOfferedEveryDeckOutsideItsOwnSubtreeInItsWorkspaceInHierarchyOrder() {
        assertEquals(forest.preOrder(1L).filter { it !in setOf(2L, 3L) }, DeckDestinations.outsideSubtree(forest, 1, 2))
        assertEquals(setOf(5L, 6L), DeckDestinations.outsideSubtree(forest, 1, 1).toSet())
        assertFalse(7L in DeckDestinations.outsideSubtree(forest, 1, 3))
        assertEquals(emptyList<Long>(), DeckDestinations.outsideSubtree(forest, 2, 7))
    }

    @Test
    fun ownCardsMayGoToAnyOtherDeckOfTheWorkspaceIncludingKeptSubDecks() {
        val all = DeckDestinations.allExcept(forest, 1, 2)
        assertFalse(2L in all)
        assertTrue(3L in all)
        assertFalse(7L in all)
        assertEquals(5, all.size)
    }

    @Test
    fun keptSubDecksMayGoOnlyOutsideTheDeletedSubtreeInTheSameWorkspace() {
        val children = forest.childrenOf(2)
        assertTrue(DeckDestinations.childrenMayGoTo(forest, 2, children, 1))
        assertTrue(DeckDestinations.childrenMayGoTo(forest, 2, children, null))
        assertTrue(DeckDestinations.childrenMayGoTo(forest, 2, children, 6))
        assertFalse("the deleted deck itself", DeckDestinations.childrenMayGoTo(forest, 2, children, 2))
        assertFalse("inside the deleted subtree", DeckDestinations.childrenMayGoTo(forest, 2, children, 3))
        assertFalse("another workspace", DeckDestinations.childrenMayGoTo(forest, 2, children, 7))
        assertFalse("a missing deck", DeckDestinations.childrenMayGoTo(forest, 2, children, 999))
        assertFalse("a missing deleted deck", DeckDestinations.childrenMayGoTo(forest, 998, emptyList(), null))
    }

    @Test
    fun deepChainsAreHandledWithoutRecursion() {
        val n = 100_000L
        val chain = DeckForest.build((1L..n).map { deck(it, if (it == 1L) null else it - 1) } + deck(n + 1))
        assertEquals((1L until n / 2).toList() + (n + 1), DeckDestinations.outsideSubtree(chain, 1, n / 2).sorted())
        assertTrue(DeckDestinations.childrenMayGoTo(chain, n / 2, listOf(n / 2 + 1), n + 1))
        assertFalse(DeckDestinations.childrenMayGoTo(chain, n / 2, listOf(n / 2 + 1), n))
    }
}
