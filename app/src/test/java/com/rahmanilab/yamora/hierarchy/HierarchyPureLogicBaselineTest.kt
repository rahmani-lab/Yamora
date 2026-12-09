package com.rahmanilab.yamora.hierarchy

import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.backup.checkFullBackup
import com.rahmanilab.yamora.data.backup.descendantsOf
import com.rahmanilab.yamora.data.backup.planDeckSteps
import com.rahmanilab.yamora.data.backup.readFullBackup
import com.rahmanilab.yamora.data.backup.restoreProblems
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.buildDeckForest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun forest(vararg links: Pair<Long, Long?>) = DeckForest.build(links.map { (id, parent) -> DeckRecord(id, parent, 1) })
    private fun chainForest(n: Int) = DeckForest.build((1..n).map { DeckRecord(it.toLong(), if (it == 1) null else (it - 1).toLong(), 1) })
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

    // ---------------------------------------------------------------- fixed defects (regression tests)

    /**
     * HD-13 (fixed in B2.2a: the helper is built on the B2.1 engine). `buildDeckForest` (Study-decks settings, selective
     * export/import pickers) used to start only from roots and decks with a missing parent, so decks on a parent cycle —
     * and everything below them — were left out of the tree entirely. Now every deck appears exactly once: the loop is
     * cut at its lowest id (A), a self-parent is a root.
     */
    @Test
    fun hd13_everyDeckAppearsOnceIncludingLoopsAndSelfParents() {
        val decks = listOf(
            DeckLite(1, "A", 2), DeckLite(2, "B", 1), DeckLite(3, "UnderA", 1),
            DeckLite(4, "Self", 4), DeckLite(5, "Root", null)
        )
        val forest = buildDeckForest(decks, excluded = emptySet())
        assertEquals(listOf("A", "Root", "Self"), forest.map { it.name })
        assertEquals(listOf("B", "UnderA"), forest.first().children.map { it.name })
        assertEquals(listOf(1L, 2L, 3L, 5L, 4L), forest.flatMap { it.subtreeIds })
    }

    /**
     * HD-14, tree part (fixed in B2.2a). The tree helpers used to recurse once per level and overflow the stack on a deep
     * enough chain. Now `buildDeckForest` (with its node counts and subtree list) and `descendantsOf` are iterative:
     * 200 000 levels on a 512 KB stack complete.
     */
    @Test
    fun hd14_treeHelpersHandleAnyDepth() {
        val n = 200_000
        var thrown = onSmallStack {
            val root = buildDeckForest(chainLite(n), excluded = setOf(n.toLong())).single()
            assertEquals(n, root.total)
            assertEquals(n - 1, root.active)
            assertEquals(n, root.subtreeIds.size)
        }
        assertNull(thrown)
        thrown = onSmallStack { assertEquals(n, descendantsOf(chainForest(n), setOf(1L)).size) }
        assertNull(thrown)
    }

    // ---------------------------------------------------------------- known defects (reproductions)

    /**
     * HD-14, import-plan part (fix: B2.6). The import planner recurses once per level, so a deep enough chain overflows
     * the stack (measured on Android: 1.5 k–74 k levels depending on helper and thread). Here: 200 000 levels on a
     * 512 KB stack. Target: an iterative planner that handles any depth.
     */
    @Test
    fun hd14_importPlanOverflowsOnVeryDeepChains() {
        // Children listed before their parents: the planner recurses up the parent chain.
        val bundle = chainBundle(200_000).let { it.copy(decks = it.decks.reversed()) }
        assertTrue(onSmallStack { planDeckSteps(bundle, bundle.decks.map { it.id }.toSet()) } is StackOverflowError)
    }

    // ---------------------------------------------------------------- behaviour to keep

    @Test
    fun descendantsCoverEveryDepthAndStopOnCycles() {
        assertEquals((1L..300L).toSet(), descendantsOf(chainForest(300), setOf(1L)))
        val cyclic = forest(1L to 2L, 2L to 1L, 3L to 2L)
        assertEquals(setOf(1L, 2L, 3L), descendantsOf(cyclic, setOf(1L)))
        // The loop is cut at its lowest id (1), as everywhere in the hierarchy: 2's subtree no longer wraps round to 1.
        assertEquals(setOf(2L, 3L), descendantsOf(cyclic, setOf(2L)))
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

    /**
     * HD-16 (found in B2.2a; fixed before B2.2c). A full backup that names one deck id twice (only a corrupted or
     * hand-edited file can) used to pass the restore's pre-check, and the restore's REPLACE insert then kept the last
     * record without a word. Now the pre-check names it, and both full-backup readers refuse the file (so the preview,
     * restore, merge and recovery restore do; device tests: `backup.RepeatedDeckIdBackupTest`).
     */
    @Test
    fun hd16_repeatedDeckIdsAreRefused() {
        val backup = BackupData(
            decks = listOf(DeckEntity(id = 1, name = "First", createdAt = 0), DeckEntity(id = 1, name = "Second", createdAt = 0))
        )
        assertEquals(listOf("1 deck id(s) appear more than once"), backup.restoreProblems())
        val text = FullBackupJson.encodeToString(BackupData.serializer(), backup)
        assertTrue(checkFullBackup(text, FullBackupJson) is FullBackupCheck.Invalid)
        assertTrue(readFullBackup(BackupSource.of(text), FullBackupJson, null) is FullBackupCheck.Invalid)
    }
}
