package com.rahmanilab.yamora.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckTreeTest {

    private val decks = listOf(
        DeckLite(1, "TOEFL", null),
        DeckLite(2, "TPO2", 1),
        DeckLite(3, "TPO1", 1),
        DeckLite(4, "Verbs", null),
        DeckLite(5, "Orphan lesson", 99) // parent was deleted
    )

    @Test
    fun forest_nestsChildrenAndSortsByName() {
        val forest = buildDeckForest(decks, emptySet())
        assertEquals(listOf("Orphan lesson", "TOEFL", "Verbs"), forest.map { it.name })
        assertEquals(listOf("TPO1", "TPO2"), forest.first { it.id == 1L }.children.map { it.name })
    }

    @Test
    fun counts_andPartialState() {
        val forest = buildDeckForest(decks, excluded = setOf(2L))
        val toefl = forest.first { it.id == 1L }
        assertEquals(3, toefl.total)
        assertEquals(2, toefl.active)
        assertTrue(toefl.partial)
        assertFalse(toefl.allOn)
        assertEquals(setOf(1L, 2L, 3L), toefl.subtreeIds.toSet())
    }

    @Test
    fun allOffIsNeitherPartialNorAllOn() {
        val toefl = buildDeckForest(decks, excluded = setOf(1L, 2L, 3L)).first { it.id == 1L }
        assertEquals(0, toefl.active)
        assertFalse(toefl.partial)
        assertFalse(toefl.allOn)
    }

    @Test
    fun split_putsReadingRootsAndTheirSubdecksInTheReadingTree() {
        val tree = buildStudyDecksTree(decks, excluded = setOf(4L), readingDeckIds = setOf(1L, 2L, 3L))
        assertEquals(listOf("TOEFL"), tree.reading.map { it.name })
        assertEquals(listOf("Orphan lesson", "Verbs"), tree.regular.map { it.name })
        assertEquals(3, tree.readingTotal)
        assertEquals(3, tree.readingActive)
        assertEquals(2, tree.regularTotal)
        assertEquals(1, tree.regularActive) // "Verbs" is excluded
    }

    @Test
    fun cyclesInBadDataAreCutAtTheLowestIdAndEveryDeckIsShown() {
        val cyclic = listOf(DeckLite(1, "A", 2), DeckLite(2, "B", 1))
        // B2.2a (HD-13): the loop is cut at its lowest id, as everywhere in the hierarchy; nothing disappears.
        val forest = buildDeckForest(cyclic, emptySet())
        assertEquals(listOf(1L), forest.map { it.id })
        assertEquals(listOf(2L), forest.single().children.map { it.id })
    }

    @Test
    fun aSelfParentIsARoot() {
        val forest = buildDeckForest(listOf(DeckLite(7, "Self", 7), DeckLite(8, "Below", 7)), emptySet())
        assertEquals(listOf(7L, 8L), forest.single().subtreeIds)
    }

    @Test
    fun countsAndSubtreeAreComputedWithoutRecursionAtAnyDepth() {
        val n = 50_000
        val chain = (1..n).map { DeckLite(it.toLong(), "D$it", if (it == 1) null else (it - 1).toLong()) }
        val root = buildDeckForest(chain, excluded = setOf(2L, 3L)).single()
        assertEquals(n, root.total)
        assertEquals(n - 2, root.active)
        assertTrue(root.partial)
        assertEquals((1L..n).toList(), root.subtreeIds)
    }

    @Test
    fun countsMatchAWalkOfTheTree() {
        val decks = (1..300).map { DeckLite(it.toLong(), "N${it % 7}", if (it <= 3) null else (it * 7L) % (it - 1) + 1) }
        val excluded = (1L..300L).filter { it % 5 == 0L }.toSet()
        for (node in buildDeckForest(decks, excluded).flatMap { it.subtree }) {
            assertEquals(node.subtree.size, node.total)
            assertEquals(node.subtree.count { it.included }, node.active)
        }
    }

    @Test
    fun repeatedIdsAreRefusedNotSilentlyMerged() {
        val repeated = listOf(DeckLite(1, "A", null), DeckLite(1, "A again", null))
        assertThrows(IllegalArgumentException::class.java) { buildDeckForest(repeated, emptySet()) }
    }
}
