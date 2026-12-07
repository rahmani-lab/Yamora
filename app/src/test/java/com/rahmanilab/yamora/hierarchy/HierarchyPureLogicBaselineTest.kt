package com.rahmanilab.yamora.hierarchy

import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.DeckRef
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.backup.descendantsOf
import com.rahmanilab.yamora.data.backup.planDeckSteps
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.buildDeckForest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase B2.0 baseline of the **pure** (JVM) hierarchy helpers, run by required CI.
 *
 * Tests named `hdNN_…` reproduce a known defect from `docs/engineering/HIERARCHY_BASELINE.md`: they assert today's
 * defective behaviour and are expected to start failing when the named phase fixes it; the fixing PR then turns them
 * into regression tests for the target behaviour. The other tests pin behaviour that must not change.
 */
class HierarchyPureLogicBaselineTest {

    private fun chainRefs(n: Int) = (1..n).map { DeckRef(it.toLong(), if (it == 1) null else (it - 1).toLong()) }
    private fun chainLite(n: Int) = (1..n).map { DeckLite(it.toLong(), "D$it", if (it == 1) null else (it - 1).toLong()) }
    private fun chainBundle(n: Int) = SelectiveBundle(decks = (1..n).map { BundleDeck(it.toLong(), if (it == 1) null else (it - 1).toLong(), "D$it") })

    /** Runs [block] on a thread with a small, fixed stack and returns what it threw (null when it completed). */
    private fun onSmallStack(block: () -> Unit): Throwable? {
        var thrown: Throwable? = null
        val t = Thread(null, { try { block() } catch (e: Throwable) { thrown = e } }, "small-stack", 512L * 1024)
        t.start()
        t.join()
        return thrown
    }

    // ---------------------------------------------------------------- known defects (reproductions)

    /**
     * HD-13 (fix: B2.1). `buildDeckForest` (Study-decks settings, selective export/import pickers) starts only from roots
     * and decks with a missing parent, so decks on a parent cycle — and everything below them — are left out of the tree
     * entirely. Target: every deck appears exactly once (the cycle is cut and surfaced at the root).
     */
    @Test
    fun hd13_forestDropsDecksOnAndBelowACycle() {
        val decks = listOf(
            DeckLite(1, "A", 2), DeckLite(2, "B", 1), DeckLite(3, "UnderA", 1),
            DeckLite(4, "Self", 4), DeckLite(5, "Root", null)
        )
        val forest = buildDeckForest(decks, excluded = emptySet())
        assertEquals(listOf(5L), forest.flatMap { it.subtreeIds })
    }

    /**
     * HD-14 (fix: B2.1 for the tree helpers, B2.6 for the import planner). The helpers recurse once per level, so a deep
     * enough chain overflows the stack (measured on Android: 1.5 k–74 k levels depending on helper and thread). Here:
     * 200 000 levels on a 512 KB stack. Target: iterative implementations that handle any depth.
     */
    @Test
    fun hd14_recursiveHelpersOverflowOnVeryDeepChains() {
        val n = 200_000
        val refs = chainRefs(n)
        val lite = chainLite(n)
        // Children listed before their parents: the planner recurses up the parent chain.
        val bundle = chainBundle(n).let { it.copy(decks = it.decks.reversed()) }
        assertTrue(onSmallStack { descendantsOf(refs, setOf(1L)) } is StackOverflowError)
        assertTrue(onSmallStack { buildDeckForest(lite, emptySet()) } is StackOverflowError)
        assertTrue(onSmallStack { planDeckSteps(bundle, bundle.decks.map { it.id }.toSet()) } is StackOverflowError)
    }

    // ---------------------------------------------------------------- behaviour to keep

    @Test
    fun descendantsCoverEveryDepthAndStopOnCycles() {
        assertEquals((1L..300L).toSet(), descendantsOf(chainRefs(300), setOf(1L)))
        val cyclic = listOf(DeckRef(1, 2), DeckRef(2, 1), DeckRef(3, 2))
        assertEquals(setOf(1L, 2L, 3L), descendantsOf(cyclic, setOf(1L)))
        assertEquals(emptySet<Long>(), descendantsOf(cyclic, setOf(99L)))
    }

    @Test
    fun forestTreatsAMissingParentAsARootAndKeepsDepth() {
        val decks = chainLite(50) + DeckLite(100, "Orphan", 999)
        val forest = buildDeckForest(decks, excluded = setOf(3L))
        assertEquals(listOf("D1", "Orphan"), forest.map { it.name })
        val root = forest.first()
        assertEquals(50, root.total)
        assertEquals(49, root.active)
        assertTrue(root.partial)
    }

    @Test
    fun importPlanOrdersParentsBeforeChildrenAtAnyListOrder() {
        val bundle = chainBundle(300).let { it.copy(decks = it.decks.reversed()) }
        val steps = planDeckSteps(bundle, bundle.decks.map { it.id }.toSet())
        assertEquals(300, steps.size)
        val position = steps.withIndex().associate { (i, s) -> s.bundleId to i }
        steps.forEach { s -> s.parentBundleId?.let { assertTrue(position.getValue(it) < position.getValue(s.bundleId)) } }
    }

    @Test
    fun importPlanBreaksParentCycles() {
        val bundle = SelectiveBundle(decks = listOf(BundleDeck(1, 2, "A"), BundleDeck(2, 1, "B"), BundleDeck(3, 1, "UnderA")))
        val steps = planDeckSteps(bundle, setOf(1L, 2L, 3L))
        assertEquals(setOf(1L, 2L, 3L), steps.map { it.bundleId }.toSet())
        // Every referenced parent was emitted earlier, so the import cannot recreate the cycle.
        val seen = HashSet<Long>()
        steps.forEach { s -> s.parentBundleId?.let { assertTrue(it in seen) }; seen += s.bundleId }
    }

    /**
     * HD-15 (fix: B2.6; harmless today). For a self-parented deck the plan keeps `parentBundleId` pointing at the deck
     * itself; the importer stores it as a root only because that id has no local deck yet when it is created (observed
     * in the B2.0 diagnostics and pinned by `HierarchyBaselineInvariantsTest.bundleImportBreaksCycles`). Target: the plan
     * itself emits no self-reference.
     */
    @Test
    fun hd15_importPlanKeepsASelfReference() {
        val steps = planDeckSteps(SelectiveBundle(decks = listOf(BundleDeck(3, 3, "Self"))), setOf(3L))
        assertEquals(3L, steps.single().parentBundleId)
    }
}
