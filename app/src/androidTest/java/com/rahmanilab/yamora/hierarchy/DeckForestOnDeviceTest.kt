package com.rahmanilab.yamora.hierarchy

import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * **The B2.1 hierarchy engine on a device (API 26 and 36).** First on the real rows of the v9 fixture — which holds the
 * dirty data found in B2.0: a missing parent, a self-parent, a loop, a parent in another workspace and duplicate
 * sibling names — read through Room; then large, deep and wide hierarchies on ART, on a thread with a small stack.
 * Timings are logged as `YamoraTestMetrics` (emulator figures).
 */
@RunWith(AndroidJUnit4::class)
class DeckForestOnDeviceTest {

    private fun DeckEntity.toRecord() = DeckRecord(id, parentId, languagePairId, name, createdAt)

    @Test
    fun theStoredV9DirtyDataIsReportedAndEveryDeckKept() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), YamoraDatabase::class.java).build()
        try {
            V9Fixture.write(db.openHelper.writableDatabase)
            val decks = runBlocking { db.deckDao().getAll() }.map { it.toRecord() }
            val forest = DeckForest.build(decks, SiblingOrder.BY_NAME)

            assertEquals(
                listOf(
                    HierarchyIssue.MissingParent(20, 999),
                    HierarchyIssue.SelfParent(21),
                    HierarchyIssue.Cycle(listOf(22, 23)),
                    HierarchyIssue.CrossWorkspaceParent(25, 1, 2, 1)
                ),
                forest.issues
            )
            assertEquals("every stored deck appears exactly once", V9Fixture.DECKS.keys.sorted(), forest.preOrder().sorted())
            assertEquals("the six-level chain", listOf(1L, 2L, 3L, 4L, 5L, 6L), forest.pathOf(6))
            assertEquals(5, forest.depthOf(6))
            assertEquals("two siblings named D2, both kept, told apart by id", listOf(2L, 26L), forest.resolvePath(1, listOf("D1", "D2")))
            assertEquals(listOf(22L, 23L, 24L), forest.subtreeOf(22))
            assertFalse("no traversal crosses workspaces", forest.isInSubtree(25, 1))
            assertEquals(listOf(25L, 30L), forest.roots(2))
            assertEquals(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), forest.checkMove(1, 6))
            assertEquals(MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE), forest.checkMove(30, 1))

            // Subtree card counts from the stored cards (each fixture deck holds V9Fixture.CARDS_PER_DECK cards).
            val cardsPerDeck = runBlocking { db.cardDao().getAllCards() }.groupingBy { it.deckId }.eachCount()
            val totals = forest.subtreeTotals { (cardsPerDeck[it] ?: 0).toLong() }
            assertEquals(6L * V9Fixture.CARDS_PER_DECK + V9Fixture.CARDS_PER_DECK, totals[1L]) // 1–6 plus 26 (25 is in workspace 2)
            assertEquals(forest.decksIn(1, DeckScope.SUBTREE).sumOf { (cardsPerDeck[it] ?: 0).toLong() }, totals[1L])
        } finally {
            db.close()
        }
    }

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
        Log.i("YamoraTestMetrics", "hierarchy engine: $label: ${(System.nanoTime() - start) / 1_000_000} ms")
        return result
    }

    @Test
    fun largeDeepAndWideHierarchiesOnArt() = onSmallStack {
        val n = 100_000L
        val chain = (1L..n).map { DeckRecord(it, if (it == 1L) null else it - 1, 1, "L$it", it) }
        val deep = timed("deep chain of $n: build") { DeckForest.build(chain) }
        assertEquals(n.toInt(), timed("deep chain of $n: subtree totals") { deep.subtreeTotals { 1L } }[1L]!!.toInt())
        assertEquals(n.toInt(), timed("deep chain of $n: path of the deepest") { deep.pathOf(n) }.size)

        val star = listOf(DeckRecord(0, null, 1)) + (1L..n).map { DeckRecord(it, 0, 1, "C$it", it % 1000) }
        val wide = timed("wide tree of $n children: build") { DeckForest.build(star) }
        assertEquals(n.toInt(), wide.childrenOf(0).size)
        timed("wide tree of $n children: subtree totals") { wide.subtreeTotals { 1L } }

        val rnd = Random(1)
        val realistic = (1L..2_000).map { DeckRecord(it, if (it <= 40 || rnd.nextInt(5) == 0) null else 1 + rnd.nextLong(it - 1), 1, "D$it", it) }
        val typical = timed("2000-deck collection: build") { DeckForest.build(realistic) }
        timed("2000-deck collection: subtree totals") { typical.subtreeTotals { 3L } }
        assertTrue(typical.isWellFormed)

        val loop = (1L..n).map { DeckRecord(it, if (it == n) 1L else it + 1, 1) }
        val looping = timed("one loop of $n decks: build") { DeckForest.build(loop) }
        assertEquals(1, looping.issues.size)
    }
}
