package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * **[DeckForest] stays immutable whatever callers do (B2.1 final review).** The collections the forest holds cannot be
 * changed — not even through a cast to a mutable type, as Java code could do — and every query result is the caller's
 * own copy: clearing or rewriting it, or the input collection, never changes the forest or another caller's answer,
 * on one thread or many. Also pins the documented [DeckForest.rollUp] callback contract.
 */
class DeckForestImmutabilityTest {

    /** Every kind of issue, two workspaces, duplicate names, a loop with a tail, a deck holding cards and sub-decks. */
    private fun dirtyDecks(): MutableList<DeckRecord> = mutableListOf(
        DeckRecord(1, null, 1, "Book", 10), DeckRecord(2, 1, 1, "Unit", 11), DeckRecord(3, 1, 1, "Unit", 12),
        DeckRecord(4, 2, 1, "Lesson", 13), DeckRecord(5, 5, 1, "Self", 14), DeckRecord(6, 999, 1, "Orphan", 15),
        DeckRecord(7, 8, 1, "LoopA", 16), DeckRecord(8, 9, 1, "LoopB", 17), DeckRecord(9, 7, 1, "LoopC", 18),
        DeckRecord(10, 9, 1, "Tail", 19), DeckRecord(20, 1, 2, "Cross", 20), DeckRecord(21, null, 2, "Root2", 21),
        DeckRecord(22, 21, 2, "Child2", 22), DeckRecord(2, null, 1, "Repeated", 23)
    )

    /** Every answer the forest gives, as plain values, to compare before and after callers misbehave. */
    private fun answers(forest: DeckForest, allPairs: Boolean = true): String {
        val ids = forest.preOrder()
        return buildString {
            append(forest.issues.toString()).append(forest.workspaceIds).append(forest.size).append(forest.maxDepth)
            for (ws in forest.workspaceIds) append(forest.roots(ws)).append(forest.preOrder(ws))
            for (id in ids) {
                append('\n').append(id).append(forest.parentOf(id)).append(forest.childrenOf(id)).append(forest.ancestorsOf(id))
                append(forest.pathOf(id)).append(forest.pathNamesOf(id)).append(forest.subtreeOf(id)).append(forest.descendantsOf(id))
                append(forest.decksIn(id, DeckScope.DIRECT)).append(forest.decksIn(id, DeckScope.SUBTREE)).append(forest.depthOf(id))
                append(forest.subtreeSizeOf(id)).append(forest.record(id))
                if (allPairs) for (target in ids) append(forest.isInSubtree(id, target)).append(forest.checkMove(id, target))
            }
            append(forest.subtreeTotals { it })
            append(forest.resolvePath(1, listOf("Book", "Unit")))
        }
    }

    /** Tries every way of changing [list] a caller (Kotlin or Java) could reach; each must be refused. */
    private fun assertReadOnly(what: String, list: List<*>) {
        @Suppress("UNCHECKED_CAST")
        val mutable = list as MutableList<Any?> // what a Java caller holds: java.util.List
        val attempts = listOf<Pair<String, () -> Unit>>(
            "add" to { mutable.add(null) },
            "add at" to { mutable.add(0, null) },
            "set" to { mutable[0] = null },
            "remove at" to { mutable.removeAt(0) },
            "remove" to { mutable.remove(mutable.firstOrNull()) },
            "clear" to { mutable.clear() },
            "addAll" to { mutable.addAll(listOf(null)) },
            "retainAll" to { mutable.retainAll(emptyList<Any?>()) },
            "sort" to { mutable.sortWith(compareBy { it.hashCode() }) },
            "iterator remove" to { mutable.iterator().apply { next() }.remove() },
            "listIterator set" to { mutable.listIterator().apply { next() }.set(null) },
            "subList clear" to { mutable.subList(0, 1).clear() }
        )
        val before = list.toList()
        for ((name, attempt) in attempts) {
            assertThrows("$what: $name must be refused", UnsupportedOperationException::class.java) { attempt() }
        }
        assertEquals("$what is unchanged", before, list)
    }

    @Test
    fun theCollectionsTheForestHoldsCannotBeChanged() {
        val forest = DeckForest.build(dirtyDecks())
        val before = answers(forest)
        assertEquals(
            "every kind of issue is present",
            setOf("SelfParent", "MissingParent", "CrossWorkspaceParent", "Cycle", "DuplicateId"),
            forest.issues.map { it::class.simpleName }.toSet()
        )
        assertReadOnly("issues", forest.issues)
        assertReadOnly("workspaceIds", forest.workspaceIds)
        val cycle = forest.issues.filterIsInstance<HierarchyIssue.Cycle>().single()
        assertEquals(listOf(7L, 8L, 9L), cycle.members)
        assertReadOnly("cycle members", cycle.members)
        assertEquals("the forest answers exactly as before", before, answers(forest))
    }

    @Test
    fun changingAQueryResultNeverChangesTheForest() {
        val forest = DeckForest.build(dirtyDecks())
        val before = answers(forest)
        val ids = forest.preOrder()
        // Results are the caller's own: rewrite every one that can be written (some are immutable, which is fine too).
        fun vandalise(list: List<*>) {
            try {
                @Suppress("UNCHECKED_CAST")
                val mutable = list as MutableList<Any?>
                if (mutable.isNotEmpty()) mutable[0] = -1L
                mutable.add(-2L)
                mutable.reverse()
            } catch (_: UnsupportedOperationException) {
                // a single-element result is an immutable singleton list: nothing to change
            } catch (_: ClassCastException) {
                // the shared empty list is a read-only Kotlin object: nothing to change
            }
        }
        for (ws in forest.workspaceIds) {
            vandalise(forest.roots(ws))
            vandalise(forest.preOrder(ws))
        }
        vandalise(forest.preOrder())
        vandalise(forest.resolvePath(1, listOf("Book", "Unit")))
        for (id in ids) {
            vandalise(forest.childrenOf(id))
            vandalise(forest.ancestorsOf(id))
            vandalise(forest.pathOf(id))
            vandalise(forest.subtreeOf(id))
            vandalise(forest.descendantsOf(id))
            vandalise(forest.decksIn(id, DeckScope.DIRECT))
            vandalise(forest.decksIn(id, DeckScope.SUBTREE))
            vandalise(forest.pathNamesOf(id))
        }
        (forest.subtreeTotals { 1L } as MutableMap<Long, Long>).clear()
        (forest.rollUp({ mutableListOf(it) }) { a, b -> a.apply { addAll(b) } } as MutableMap<Long, MutableList<Long>>).values.forEach { it.clear() }
        vandalise(DepthAdvisory.check(forest, levelLimit = 1)!!.decksBeyond)

        assertEquals(before, answers(forest))
        assertNotSame("each call returns a new list", forest.subtreeOf(1), forest.subtreeOf(1))
    }

    @Test
    fun changingTheInputAfterBuildingNeverChangesTheForest() {
        val input = dirtyDecks()
        val forest = DeckForest.build(input)
        val before = answers(forest)
        input.clear()
        input += DeckRecord(1, 1, 1, "changed")
        assertEquals(before, answers(forest))
    }

    @Test
    fun manyThreadsReadOneForestWhileChangingTheirOwnResults() {
        val decks = dirtyDecks() + (100L..1_100L).map { DeckRecord(it, if (it % 10 == 0L) null else it - 1, 1, "N${it % 7}", it % 5) }
        val forest = DeckForest.build(decks)
        val expected = answers(forest, allPairs = false)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val results = (1..16).map {
                pool.submit(Callable {
                    repeat(5) {
                        @Suppress("UNCHECKED_CAST")
                        (forest.preOrder() as MutableList<Long>).clear()
                        (forest.subtreeTotals { 1L } as MutableMap<Long, Long>).clear()
                    }
                    answers(forest, allPairs = false)
                })
            }
            for (r in results) assertEquals(expected, r.get(2, TimeUnit.MINUTES))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun rollUpCallsOwnOncePerDeckAndCombineOncePerLinkAndMayMutateItsFirstArgument() {
        val forest = DeckForest.build(dirtyDecks())
        val ownCalls = HashMap<Long, Int>()
        var combineCalls = 0
        // Set union by mutating the accumulator (allowed by the contract); each deck gets a fresh set from `own`.
        val sets = forest.rollUp({ id -> ownCalls.merge(id, 1, Int::plus); mutableSetOf(id) }) { acc, child ->
            combineCalls++
            acc.apply { addAll(child) }
        }
        assertEquals("own once per deck", forest.preOrder().associateWith { 1 }, ownCalls)
        assertEquals("combine once per parent–child link", forest.preOrder().count { forest.parentOf(it) != null }, combineCalls)
        for (id in forest.preOrder()) {
            assertEquals("deck $id: its whole subtree, children's totals untouched", forest.subtreeOf(id).toSet(), sets[id])
        }
        assertEquals("pre-order keys", forest.preOrder(), sets.keys.toList())
        assertTrue(forest.subtreeTotals { 1L }.all { (id, total) -> total == forest.subtreeSizeOf(id).toLong() })
    }
}
