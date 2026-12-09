package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.local.projection.DeckStats
import org.junit.Assert.assertEquals
import org.junit.Test

/** Subtree counts and progress (B2.2b): added along the hierarchy the engine shows, never averaged. */
class DeckCountsTest {

    private fun stats(id: Long, parent: Long?, total: Int, new: Int = 0, due: Int = 0, learned: Int = 0, ws: Long = 1) =
        DeckStats(id, "D$id", "", id, ws, parent, total, new, due, learned)

    @Test
    fun aDeckCountsItsOwnCardsAndEveryDeckBelowItAtAnyDepth() {
        // 1 › 2 › 3 › 4, and 5 beside 2 under 1; deck 1 holds cards *and* sub-decks.
        val rows = listOf(
            stats(1, null, 5, new = 2, due = 2, learned = 1), stats(2, 1, 5, 2, 2, 1), stats(3, 2, 5, 2, 2, 1),
            stats(4, 3, 5, 2, 2, 1), stats(5, 1, 3, new = 3)
        )
        val counts = subtreeCounts(rows)
        assertEquals(DeckCounts(total = 23, newCount = 11, dueCount = 8, learnedCount = 4), counts[1])
        assertEquals(DeckCounts(15, 6, 6, 3), counts[2])
        assertEquals(DeckCounts(5, 2, 2, 1), counts[4])
        assertEquals(DeckCounts(3, 3, 0, 0), counts[5])
        assertEquals("direct counts are kept apart", DeckCounts(5, 2, 2, 1), rows[0].directCounts())
    }

    @Test
    fun malformedLinksAreCountedAsTheHierarchyShowsThem() {
        val rows = listOf(
            stats(1, null, 1), stats(2, 1, 10),
            stats(20, 999, 100),            // missing parent: top-level, counted once, on its own
            stats(21, 21, 1_000),           // self-parent: top-level
            stats(22, 23, 1), stats(23, 22, 2), stats(24, 23, 4), // loop cut at 22
            stats(25, 1, 10_000, ws = 2)    // other workspace: never added to deck 1
        )
        val counts = subtreeCounts(rows)
        assertEquals(11, counts.getValue(1).total)
        assertEquals(100, counts.getValue(20).total)
        assertEquals(1_000, counts.getValue(21).total)
        assertEquals(7, counts.getValue(22).total)
        assertEquals("23 does not wrap round the loop to 22", 6, counts.getValue(23).total)
        assertEquals(10_000, counts.getValue(25).total)
        assertEquals("every card counted exactly once at the top", rows.sumOf { it.total },
            listOf(1L, 20L, 21L, 22L, 25L).sumOf { counts.getValue(it).total })
    }

    @Test
    fun progressIsLearnedCardsOverCardsNotAnAverageOfPercentages() {
        // A small fully learned deck under a large barely learned one: 1 + 100 learned of 1 + 1000 cards.
        val counts = subtreeCounts(listOf(stats(1, null, 1_000, learned = 1), stats(2, 1, 1, learned = 1)))
        assertEquals(2f / 1_001f, counts.getValue(1).learnedFraction, 1e-6f)
        assertEquals(0f, DeckCounts().learnedFraction, 0f)
    }

    @Test
    fun aDeepChainIsCountedWithoutRecursion() {
        val n = 100_000
        val rows = (1..n).map { stats(it.toLong(), if (it == 1) null else it - 1L, 1, due = 1) }
        val counts = subtreeCounts(rows)
        assertEquals(DeckCounts(n, 0, n, 0), counts[1L])
        assertEquals(DeckCounts(1, 0, 1, 0), counts[n.toLong()])
    }
}
