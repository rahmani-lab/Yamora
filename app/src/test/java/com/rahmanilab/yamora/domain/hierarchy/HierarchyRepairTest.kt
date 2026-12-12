package com.rahmanilab.yamora.domain.hierarchy

import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair.Change
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * **The B2.3 repair policy by example** ([HierarchyRepair]): each malformation with its exact repair, valid hierarchies
 * untouched at any depth, and — over thousands of generated dirty hierarchies — the repaired links are exactly the view
 * [DeckForest] showed before the repair, nothing else changes, and repairing twice changes nothing more.
 */
class HierarchyRepairTest {

    private fun deck(id: Long, parent: Long? = null, ws: Long = 1, name: String = "D$id") = DeckRecord(id, parent, ws, name, id)

    /** [decks] with the plan's repaired parents written back, as the migration and the restore store them. */
    private fun HierarchyRepair.Plan.applyTo(decks: List<DeckRecord>): List<DeckRecord> {
        val changed = changes.associateBy { it.deckId }
        return decks.map { d -> if (d.id in changed) d.copy(parentId = null) else d }
    }

    // ---------------------------------------------------------------- each malformation

    @Test
    fun aMissingParentBecomesTopLevelInItsOwnWorkspace() {
        val decks = listOf(deck(1), deck(2, 1), deck(20, 999))
        val plan = HierarchyRepair.plan(decks)
        assertEquals(listOf(Change(20, 999, Reason.MISSING_PARENT)), plan.changes)
        assertEquals(null, plan.repairedParentOf(20))
        assertEquals("valid links are kept", 1L, plan.repairedParentOf(2))
        assertTrue(20L in plan.forest.roots(1))
    }

    @Test
    fun aParentInAnotherWorkspaceIsRemovedAndTheDeckStaysInItsWorkspace() {
        val decks = listOf(deck(1, ws = 1), deck(25, 1, ws = 2), deck(26, 25, ws = 2))
        val plan = HierarchyRepair.plan(decks)
        assertEquals(listOf(Change(25, 1, Reason.CROSS_WORKSPACE_PARENT)), plan.changes)
        assertEquals(listOf(25L), plan.forest.roots(2))
        assertEquals("its own subtree stays below it", 25L, plan.repairedParentOf(26))
        assertEquals(2L, plan.applyTo(decks).single { it.id == 25L }.workspaceId)
    }

    @Test
    fun aSelfParentLosesTheLink() {
        val plan = HierarchyRepair.plan(listOf(deck(21, 21), deck(22, 21)))
        assertEquals(listOf(Change(21, 21, Reason.SELF_PARENT)), plan.changes)
        assertEquals(21L, plan.repairedParentOf(22))
    }

    @Test
    fun aLoopIsBrokenAtItsLowestIdAndTheOthersKeepTheirLinks() {
        // 30 → 40 → 35 → 30, with 41 below 40.
        val decks = listOf(deck(40, 30), deck(35, 40), deck(30, 35), deck(41, 40))
        val plan = HierarchyRepair.plan(decks)
        assertEquals(listOf(Change(30, 35, Reason.CYCLE)), plan.changes)
        assertEquals(null, plan.repairedParentOf(30))
        assertEquals(30L, plan.repairedParentOf(40))
        assertEquals(40L, plan.repairedParentOf(35))
        assertEquals(40L, plan.repairedParentOf(41))
        assertEquals(listOf(30L, 40L, 35L, 41L).sorted(), plan.forest.subtreeOf(30).sorted())
    }

    @Test
    fun severalLoopsAreEachBrokenAtTheirOwnLowestId() {
        val decks = listOf(
            deck(5, 6), deck(6, 5), // two-deck loop
            deck(12, 11), deck(11, 13), deck(13, 12), // three-deck loop
            deck(50, 52, ws = 2), deck(51, 50, ws = 2), deck(52, 51, ws = 2), // a loop in another workspace
            deck(7, 5) // hangs below the first loop
        )
        val plan = HierarchyRepair.plan(decks)
        assertEquals(listOf(Change(5, 6, Reason.CYCLE), Change(11, 13, Reason.CYCLE), Change(50, 52, Reason.CYCLE)), plan.changes)
        assertEquals(mapOf(Reason.CYCLE to 3), plan.counts)
        assertEquals(5L, plan.repairedParentOf(7))
    }

    @Test
    fun theV9FixtureIsRepairedExactlyAsDocumented() {
        // The androidTest V9Fixture: 1›2›3›4›5›6, 10 with 11–13, 20 (missing 999), 21 (self), 22↔23 with 24 below 23,
        // 25 in workspace 2 under 1, 26 named like 2 under 1, 30 in workspace 2.
        val decks = listOf(
            deck(1), deck(2, 1), deck(3, 2), deck(4, 3), deck(5, 4), deck(6, 5),
            deck(10), deck(11, 10), deck(12, 10), deck(13, 10),
            deck(20, 999), deck(21, 21), deck(22, 23), deck(23, 22), deck(24, 23),
            deck(25, 1, ws = 2), deck(26, 1, name = "D2"), deck(30, ws = 2)
        )
        val plan = HierarchyRepair.plan(decks)
        assertEquals(
            listOf(
                Change(20, 999, Reason.MISSING_PARENT),
                Change(21, 21, Reason.SELF_PARENT),
                Change(22, 23, Reason.CYCLE),
                Change(25, 1, Reason.CROSS_WORKSPACE_PARENT)
            ),
            plan.changes
        )
        assertEquals("4 of 18 deck links repaired (MISSING_PARENT=1, CROSS_WORKSPACE_PARENT=1, SELF_PARENT=1, CYCLE=1)", plan.summary())
        assertEquals("23 keeps its link to 22, 24 its link to 23", listOf(22L, 23L), listOf(plan.repairedParentOf(23), plan.repairedParentOf(24)))
        assertEquals("the duplicate name is kept as it is", "D2", plan.applyTo(decks).single { it.id == 26L }.name)
    }

    // ---------------------------------------------------------------- what is never changed

    @Test
    fun aValidHierarchyIsLeftExactlyAsItIsAtAnyDepth() {
        val chain = (1L..10_000L).map { deck(it, if (it == 1L) null else it - 1) }
        val wide = (20_001L..30_000L).map { deck(it, 1) }
        val mixed = listOf(deck(40_000, ws = 3), deck(40_001, 40_000, ws = 3), deck(40_002, 40_001, ws = 3))
        val decks = chain + wide + mixed
        val plan = HierarchyRepair.plan(decks)
        assertTrue(plan.isEmpty)
        assertEquals("no deck links repaired (${decks.size} decks)", plan.summary())
        assertEquals(decks, plan.applyTo(decks))
        assertEquals(9_999, plan.forest.maxDepth)
    }

    @Test
    fun duplicateSiblingNamesAreNeverTouched() {
        val decks = listOf(deck(1), deck(2, 1, name = "Unit"), deck(3, 1, name = "Unit"), deck(4, 1, name = "unit"))
        assertTrue(HierarchyRepair.plan(decks).isEmpty)
    }

    @Test
    fun anEmptyCollectionNeedsNoRepair() {
        val plan = HierarchyRepair.plan(emptyList())
        assertTrue(plan.isEmpty)
        assertEquals(emptyList<Long>(), plan.parentsFirst())
    }

    @Test
    fun aRepeatedIdIsRefusedNeverResolved() {
        try {
            HierarchyRepair.plan(listOf(deck(1), deck(1, name = "other")))
            fail("a repeated id must be refused")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("deck id 1"))
        }
    }

    // ---------------------------------------------------------------- generated dirty hierarchies

    /**
     * For thousands of generated hierarchies (any mix of valid links, missing parents, self-parents, loops and
     * other-workspace parents): the repair changes only malformed links (to null), the repaired hierarchy is exactly the
     * view shown before it, it is well formed, its parents-first order puts every parent before its children, and
     * repairing it again changes nothing.
     */
    @Test
    fun theRepairWritesBackExactlyTheViewShownBeforeIt() {
        for (seed in 0 until 3_000) {
            val rnd = Random(seed)
            val n = 1 + rnd.nextInt(40)
            val ids = (1L..(3L * n)).shuffled(rnd).take(n)
            val decks = ids.map { id ->
                val parent = when (rnd.nextInt(100)) {
                    in 0 until 20 -> null
                    in 20 until 25 -> id
                    in 25 until 32 -> 10_000L + rnd.nextInt(50)
                    else -> ids[rnd.nextInt(ids.size)]
                }
                DeckRecord(id, parent, 1L + rnd.nextInt(3), "D${rnd.nextInt(5)}", rnd.nextLong(100))
            }
            val before = DeckForest.build(decks)
            val plan = HierarchyRepair.plan(decks)
            val repaired = plan.applyTo(decks)
            val after = DeckForest.build(repaired)

            assertTrue("seed $seed: well formed after the repair", after.isWellFormed)
            assertEquals("seed $seed: one change per issue", before.issues.size, plan.changes.size)
            for (d in decks) {
                assertEquals("seed $seed: deck ${d.id} has the parent the view showed", before.parentOf(d.id), after.parentOf(d.id))
            }
            assertEquals("seed $seed: the same tree, in the same order", before.preOrder(), after.preOrder())
            assertEquals("seed $seed: ids, workspaces, names and times unchanged", decks.map { it.copy(parentId = null) }, repaired.map { it.copy(parentId = null) })
            assertTrue("seed $seed: only removed links", plan.changes.all { c -> decks.single { it.id == c.deckId }.parentId == c.storedParentId })
            assertTrue("seed $seed: idempotent", HierarchyRepair.plan(repaired).isEmpty)

            val seen = HashSet<Long>()
            for (id in plan.parentsFirst()) {
                val parent = repaired.single { it.id == id }.parentId
                assertTrue("seed $seed: $parent before $id", parent == null || parent in seen)
                assertFalse("seed $seed: $id once", !seen.add(id))
            }
            assertEquals("seed $seed: every deck", ids.toSet(), seen)
        }
    }
}
