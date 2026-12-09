package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** **[DeckForest] by example (B2.1):** each shape and each malformation with its expected, explicit result. */
class DeckForestTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1, name: String = "D$id", at: Long = id) = DeckRecord(id, parent, ws, name, at)

    // ---------------------------------------------------------------- shapes

    @Test
    fun aFlatCollectionIsAllTopLevelInTheChosenOrder() {
        val decks = listOf(deck(1, name = "b"), deck(2, name = "A"), deck(3, name = "a"), deck(4, name = "c", at = 2))
        val newest = DeckForest.build(decks)
        assertEquals("newest first; equal times: higher id first", listOf(3L, 4L, 2L, 1L), newest.roots(1))
        val byName = DeckForest.build(decks, SiblingOrder.BY_NAME)
        assertEquals("by name ignoring case, then name, then id", listOf(2L, 3L, 1L, 4L), byName.roots(1))
        assertTrue(newest.isWellFormed)
        assertEquals(0, newest.maxDepth)
        for (d in decks) {
            assertTrue(newest.isRoot(d.id))
            assertEquals(emptyList<Long>(), newest.childrenOf(d.id))
        }
    }

    /** Today's shape: books with lessons. */
    @Test
    fun anOrdinaryTwoLevelHierarchy() {
        val forest = DeckForest.build(listOf(deck(1), deck(2, 1), deck(3, 1), deck(10), deck(11, 10)), SiblingOrder.BY_NAME)
        assertEquals(listOf(1L, 10L), forest.roots(1))
        assertEquals(listOf(2L, 3L), forest.childrenOf(1))
        assertEquals(listOf(1L, 2L, 3L, 10L, 11L), forest.preOrder())
        assertEquals(1L, forest.parentOf(3))
        assertEquals(listOf(1L, 3L), forest.pathOf(3))
        assertEquals(listOf("D1", "D3"), forest.pathNamesOf(3))
        assertEquals(1, forest.depthOf(3))
        assertTrue(forest.isInSubtree(3, 1))
        assertFalse(forest.isInSubtree(11, 1))
    }

    /** A deck may hold cards and sub-decks; subtree totals count both, and the two scopes differ. */
    @Test
    fun mixedDirectCardsAndChildDecks() {
        val forest = DeckForest.build(listOf(deck(1), deck(2, 1), deck(3, 1), deck(4, 3)))
        val ownCards = mapOf(1L to 3L, 2L to 2L, 3L to 0L, 4L to 4L)
        val totals = forest.subtreeTotals { ownCards.getValue(it) }
        assertEquals(mapOf(1L to 9L, 2L to 2L, 3L to 4L, 4L to 4L), totals)
        assertEquals(listOf(1L), forest.decksIn(1, DeckScope.DIRECT))
        assertEquals(setOf(1L, 2L, 3L, 4L), forest.decksIn(1, DeckScope.SUBTREE).toSet())
        // Any aggregate: here the deepest level below each deck.
        val height = forest.rollUp({ 0 }) { mine, child -> maxOf(mine, child + 1) }
        assertEquals(2, height[1])
    }

    // ---------------------------------------------------------------- malformed data (reported, never dropped)

    @Test
    fun aSelfParentIsReportedAndShownAtTheTopLevel() {
        val forest = DeckForest.build(listOf(deck(1, 1), deck(2, 1)))
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.SelfParent(1)), forest.issues)
        assertTrue(forest.isRoot(1))
        assertEquals(listOf(2L), forest.childrenOf(1))
    }

    @Test
    fun aMissingParentIsReportedAndShownAtTheTopLevel() {
        val forest = DeckForest.build(listOf(deck(1), deck(2, 999)))
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.MissingParent(2, 999)), forest.issues)
        assertEquals(listOf(2L, 1L), forest.roots(1))
    }

    /** No traversal ever crosses workspaces. */
    @Test
    fun aParentInAnotherWorkspaceIsReportedAndNeverFollowed() {
        val forest = DeckForest.build(listOf(deck(1, ws = 1), deck(2, 1, ws = 2), deck(3, 2, ws = 2)))
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.CrossWorkspaceParent(2, 1, 2, 1)), forest.issues)
        assertEquals(listOf(1L), forest.subtreeOf(1))
        assertEquals(listOf(2L), forest.roots(2))
        assertEquals(listOf(2L, 3L), forest.preOrder(2))
        assertFalse(forest.isInSubtree(2, 1))
        assertEquals(listOf(1L, 2L), forest.workspaceIds)
    }

    @Test
    fun aLoopIsBrokenAtItsLowestIdAndReported() {
        // 5 → 3 → 8 → 5 (each arrow: "has as parent"), with 9 hanging below 8.
        val forest = DeckForest.build(listOf(deck(5, 3), deck(3, 8), deck(8, 5), deck(9, 8)))
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.Cycle(listOf(3, 8, 5))), forest.issues)
        assertEquals(listOf(3L), forest.roots(1))
        assertEquals(listOf(3L, 5L, 8L, 9L), forest.subtreeOf(3))
        assertEquals(listOf(8L, 5L, 3L), forest.ancestorsOf(9))
        assertEquals(3, forest.depthOf(9))
    }

    @Test
    fun separateLoopsAndALoopWithATailAreAllHandled() {
        val decks = listOf(deck(1, 2), deck(2, 1), deck(10, 12), deck(11, 10), deck(12, 11), deck(13, 12), deck(14, 13))
        val forest = DeckForest.build(decks)
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.Cycle(listOf(1, 2)), HierarchyIssue.Cycle(listOf(10, 12, 11))), forest.issues)
        assertEquals(decks.size, forest.preOrder().size)
        // 10 → 12 → 11 → 10 is broken at 10, so 11 hangs below 10 and 12 below 11; the tail 13, 14 hangs below 12.
        assertEquals(listOf(10L, 11L, 12L, 13L, 14L), forest.pathOf(14))
    }

    @Test
    fun aRepeatedIdIsReportedAndOnlyItsFirstRecordUsed() {
        val forest = DeckForest.build(listOf(deck(7, name = "first"), deck(7, name = "second"), deck(7, name = "third")))
        assertEquals(listOf<HierarchyIssue>(HierarchyIssue.DuplicateId(7, 3)), forest.issues)
        assertEquals(1, forest.size)
        assertEquals("first", forest.record(7)!!.name)
    }

    /** Sibling names need not be unique; ids, not names, identify decks; a path may match several decks. */
    @Test
    fun duplicateNamesAreDistinctDecks() {
        val forest = DeckForest.build(listOf(deck(1, name = "Unit"), deck(2, 1, name = "Grammar"), deck(3, 1, name = "Grammar"), deck(4, name = "Unit")))
        assertTrue(forest.isWellFormed)
        assertEquals(listOf(3L, 2L), forest.childrenOf(1))
        assertEquals(listOf(3L, 2L), forest.resolvePath(1, listOf("Unit", "Grammar")))
        assertEquals(listOf(4L, 1L), forest.resolvePath(1, listOf("Unit")))
        assertEquals(listOf(3L, 2L), forest.resolvePath(1, listOf("unit", "GRAMMAR"), ignoreCase = true))
        assertEquals(emptyList<Long>(), forest.resolvePath(1, listOf("unit", "grammar")))
        assertEquals(emptyList<Long>(), forest.resolvePath(1, emptyList()))
    }

    @Test
    fun unknownIdsAndAnEmptyForestAreAnsweredSafely() {
        val empty = DeckForest.build(emptyList())
        assertEquals(0, empty.size)
        assertEquals(-1, empty.maxDepth)
        assertTrue(empty.isWellFormed)
        val forest = DeckForest.build(listOf(deck(1)))
        assertFalse(42L in forest)
        assertNull(forest.parentOf(42))
        assertNull(forest.depthOf(42))
        assertFalse(forest.isRoot(42))
        assertEquals(emptyList<Long>(), forest.subtreeOf(42))
        assertEquals(emptyList<Long>(), forest.pathOf(42))
        assertEquals(emptyList<Long>(), forest.decksIn(42, DeckScope.DIRECT))
        assertEquals(0, forest.subtreeSizeOf(42))
        assertEquals(emptyList<Long>(), forest.roots(99))
    }

    // ---------------------------------------------------------------- moves

    @Test
    fun movesAreValidatedAgainstTheStoredLinks() {
        val forest = DeckForest.build(listOf(deck(1), deck(2, 1), deck(3, 2), deck(4), deck(5, ws = 2)))
        assertEquals(MoveCheck.Allowed, forest.checkMove(3, 4))
        assertEquals(MoveCheck.Allowed, forest.checkMove(2, null))
        assertEquals(MoveCheck.Unchanged, forest.checkMove(3, 2))
        assertEquals(MoveCheck.Unchanged, forest.checkMove(1, null))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.ONTO_ITSELF), forest.checkMove(2, 2))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), forest.checkMove(1, 2))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), forest.checkMove(1, 3))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE), forest.checkMove(4, 5))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_PARENT), forest.checkMove(4, 99))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_DECK), forest.checkMove(99, 4))
    }

    /**
     * Moves inside malformed data, checked against what the stored links would become: 1 → 2 → 3 → 1 is a loop
     * ("→" = "has as parent"), 4 is a self-parent, 5 is fine.
     */
    @Test
    fun movesInsideMalformedData() {
        val forest = DeckForest.build(listOf(deck(1, 2), deck(2, 3), deck(3, 1), deck(4, 4), deck(5)))
        assertEquals("moving a loop member to the top level resolves the loop", MoveCheck.Allowed, forest.checkMove(2, null))
        assertEquals("…and so does moving it under a deck outside the loop", MoveCheck.Allowed, forest.checkMove(1, 5))
        assertEquals("1 under 3 would still loop (3 → 1)", MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), forest.checkMove(1, 3))
        assertEquals("1 already has 2 as its parent", MoveCheck.Unchanged, forest.checkMove(1, 2))
        assertEquals("5 under a loop creates no new loop through 5", MoveCheck.Allowed, forest.checkMove(5, 1))
        assertEquals("the self-parent can go to the top level", MoveCheck.Allowed, forest.checkMove(4, null))
        assertEquals(MoveCheck.Allowed, forest.checkMove(4, 5))
    }

    // ---------------------------------------------------------------- depth

    @Test
    fun theSoftDepthWarningIsAdviceNotALimit() {
        fun chain(levels: Int) = DeckForest.build((1L..levels).map { deck(it, if (it == 1L) null else it - 1) })
        assertNull(DepthAdvisory.check(chain(64)))
        val advice = DepthAdvisory.check(chain(66))!!
        assertEquals(66, advice.deepestLevel)
        assertEquals(listOf(65L, 66L), advice.decksBeyond)
        // The engine itself works at any depth.
        val deep = chain(5_000)
        assertEquals(4_999, deep.maxDepth)
        assertEquals(5_000, deep.subtreeSizeOf(1))
    }
}
