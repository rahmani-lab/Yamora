package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * **Large, deep, wide and looping hierarchies (B2.1).** Every scenario runs on a thread with a deliberately small
 * stack (256 KB, where today's recursive helpers overflowed at roughly 1.5k–10k levels), so any recursion would fail
 * here. Timings are printed as `HierarchyMetrics:` lines (JVM; not a phone).
 */
class DeckForestScaleTest {

    private val n = System.getProperty("hierarchy.scale")?.toIntOrNull() ?: 100_000

    private fun onSmallStack(block: () -> Unit) {
        var failure: Throwable? = null
        val thread = Thread(null, { try { block() } catch (t: Throwable) { failure = t } }, "small-stack", 256L * 1024)
        thread.start()
        thread.join()
        failure?.let { throw it }
    }

    private fun <T> timed(label: String, block: () -> T): T {
        val start = System.nanoTime()
        val result = block()
        println("HierarchyMetrics: $label (n=$n): ${"%.1f".format((System.nanoTime() - start) / 1e6)} ms")
        return result
    }

    @Test
    fun aDeepChain() = onSmallStack {
        val decks = (1L..n).map { DeckRecord(it, if (it == 1L) null else it - 1, 1, "L$it", it) }
        val forest = timed("deep chain: build") { DeckForest.build(decks) }
        assertTrue(forest.isWellFormed)
        assertEquals(n - 1, forest.maxDepth)
        assertEquals(n, timed("deep chain: subtree of the top") { forest.subtreeOf(1) }.size)
        assertEquals(n, timed("deep chain: path of the deepest") { forest.pathOf(n.toLong()) }.size)
        assertTrue(forest.isInSubtree(n.toLong(), 1))
        assertEquals(n.toLong(), timed("deep chain: subtree totals") { forest.subtreeTotals { 1L } }[1])
        assertEquals(
            MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE),
            timed("deep chain: move the top under the deepest") { forest.checkMove(1, n.toLong()) }
        )
        assertEquals(listOf(n.toLong()), timed("deep chain: resolve the full path") { forest.resolvePath(1, decks.map { it.name }) })
        assertEquals(n - DepthAdvisory.SOFT_LEVEL_LIMIT, DepthAdvisory.check(forest)!!.decksBeyond.size)
    }

    @Test
    fun aWideTree() = onSmallStack {
        val decks = listOf(DeckRecord(0, null, 1, "root", 0)) + (1L..n).map { DeckRecord(it, 0, 1, "C${it % 100}", it % 1000) }
        val forest = timed("wide tree: build") { DeckForest.build(decks) }
        val children = forest.childrenOf(0)
        assertEquals(n, children.size)
        assertEquals("newest first, ties by higher id", decks.drop(1).sortedWith(SiblingOrder.NEWEST_FIRST.comparator).map { it.id }, children)
        assertEquals(n.toLong() + 1, timed("wide tree: subtree totals") { forest.subtreeTotals { 1L } }[0])
        assertEquals(n / 100, timed("wide tree: resolve a duplicated name") { forest.resolvePath(1, listOf("root", "C7")) }.size)
        assertEquals(1, forest.maxDepth)
    }

    /** Many workspaces, random shapes, 1 % malformed links. */
    @Test
    fun aLargeRandomCollection() = onSmallStack {
        val rnd = Random(42)
        val decks = (1L..n).map { id ->
            val ws = 1L + id % 5
            val parent = when {
                id <= 5 || rnd.nextInt(10) == 0 -> null
                rnd.nextInt(100) == 0 -> listOf(id, 10_000_000L + id, id - 1).random(rnd) // self / missing / maybe other workspace
                else -> (id - 5 * (1 + rnd.nextLong(minOf(id / 5, 50L)))).coerceAtLeast(1) // an earlier deck of the same workspace
            }
            DeckRecord(id, parent, ws, "D${rnd.nextInt(50)}", rnd.nextLong(1_000))
        }
        val forest = timed("random collection: build") { DeckForest.build(decks) }
        assertEquals(n, forest.preOrder().size)
        val totals = timed("random collection: subtree totals") { forest.subtreeTotals { 1L } }
        assertEquals(n.toLong(), forest.workspaceIds.sumOf { ws -> forest.roots(ws).sumOf { totals.getValue(it) } })
        assertTrue(forest.issues.isNotEmpty())
        for (id in listOf(1L, n / 2L, n.toLong())) {
            val path = forest.pathOf(id)
            assertTrue(path.all { forest.record(it)!!.workspaceId == forest.record(id)!!.workspaceId })
        }
    }

    @Test
    fun oneHugeLoopAndManySmallOnes() = onSmallStack {
        val loop = (1L..n).map { DeckRecord(it, if (it == n.toLong()) 1 else it + 1, 1) }
        val big = timed("one loop of n decks: build") { DeckForest.build(loop) }
        assertEquals(1, big.issues.size)
        assertEquals(n, (big.issues.single() as HierarchyIssue.Cycle).members.size)
        assertEquals(listOf(1L), big.roots(1))
        assertEquals(n - 1, big.maxDepth)

        val pairs = (1L..n).map { DeckRecord(it, if (it % 2 == 1L) it + 1 else it - 1, 2) }
        val small = timed("n/2 loops of two decks: build") { DeckForest.build(pairs) }
        assertEquals(n / 2, small.issues.size)
        assertEquals(n / 2, small.roots(2).size)
    }

    /** Aggregation is one linear pass: each deck's own value is asked for once, each parent–child pair combined once. */
    @Test
    fun noSubtreeIsWalkedTwice() {
        val rnd = Random(7)
        val decks = (1L..10_000).map { DeckRecord(it, if (it == 1L || rnd.nextInt(8) == 0) null else 1 + rnd.nextLong(it - 1), 1) }
        val forest = DeckForest.build(decks)
        var owns = 0
        var combines = 0
        forest.rollUp({ owns++; 1 }) { a, b -> combines++; a + b }
        assertEquals(10_000, owns)
        assertEquals(10_000 - forest.roots(1).size, combines)
    }
}
