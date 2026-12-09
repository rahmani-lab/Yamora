package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * **[DeckForest] against an independent reference model (B2.1).** Thousands of deterministic generated hierarchies —
 * dirty on purpose: self-parents, missing parents, parents in other workspaces, loops of every length, repeated ids,
 * repeated and case-variant names, equal creation times — and every query compared with [ReferenceHierarchy], under
 * both sibling orders. Plus the invariants that must hold for any input.
 */
class DeckForestReferenceTest {

    /** A dirty hierarchy of up to [maxSize] decks over up to three workspaces; the same [seed] gives the same decks. */
    private fun generate(seed: Int, maxSize: Int = 40): List<DeckRecord> {
        val rnd = Random(seed)
        val n = rnd.nextInt(maxSize + 1)
        val ids = (1L..(3L * n + 5)).shuffled(rnd).take(n)
        val workspaces = 1 + rnd.nextInt(3)
        val names = listOf("Unit 1", "unit 1", "Grammar", "Vocabulary", "", "Ä")
        val decks = ids.map { id ->
            val parent = when (rnd.nextInt(100)) {
                in 0 until 25 -> null
                in 25 until 30 -> id
                in 30 until 37 -> 10_000L + rnd.nextInt(50)
                else -> if (ids.isEmpty()) null else ids[rnd.nextInt(ids.size)]
            }
            DeckRecord(id, parent, 1L + rnd.nextInt(workspaces), names[rnd.nextInt(names.size)], rnd.nextInt(4).toLong())
        }
        // Now and then a repeated id with different contents (as a corrupted import could hold).
        return if (decks.isNotEmpty() && rnd.nextInt(10) == 0) decks + decks[rnd.nextInt(decks.size)].copy(name = "dup", parentId = null) else decks
    }

    private fun compare(seed: Int, decks: List<DeckRecord>, order: SiblingOrder) {
        val forest = DeckForest.build(decks, order)
        val ref = ReferenceHierarchy(decks, order)
        val where = "seed $seed, $order"
        val ids = ref.decks.map { it.id }

        assertEquals(where, ids.size, forest.size)
        assertEquals("$where: issues", ref.issues(decks), forest.issues.toSet())
        assertEquals("$where: issues are reported once each", forest.issues.size, forest.issues.toSet().size)
        assertEquals("$where: issues sorted by deck", forest.issues.map { it.deckId }.sorted(), forest.issues.map { it.deckId })
        assertEquals(where, ref.issues(decks).isEmpty(), forest.isWellFormed)
        assertEquals(where, ref.workspaces(), forest.workspaceIds)
        for (ws in ref.workspaces()) {
            assertEquals("$where: roots of $ws", ref.roots(ws), forest.roots(ws))
            assertEquals("$where: pre-order of $ws", ref.preOrder(ws), forest.preOrder(ws))
        }
        assertEquals("$where: pre-order", ref.preOrder(), forest.preOrder())

        val own = { id: Long -> id % 7 + 1 }
        val totals = forest.subtreeTotals(own)
        for (id in ids) {
            val w = "$where, deck $id"
            assertEquals(w, ref.parentOf(id), forest.parentOf(id))
            assertEquals(w, ref.parentOf(id) == null, forest.isRoot(id))
            assertEquals(w, ref.childrenOf(id), forest.childrenOf(id))
            assertEquals(w, ref.ancestorsOf(id), forest.ancestorsOf(id))
            assertEquals(w, ref.ancestorsOf(id).reversed() + id, forest.pathOf(id))
            assertEquals(w, ref.pathNames(id), forest.pathNamesOf(id))
            assertEquals(w, ref.depthOf(id), forest.depthOf(id))
            assertEquals(w, ref.preOrderFrom(id), forest.subtreeOf(id))
            assertEquals(w, ref.descendantsOf(id), forest.descendantsOf(id).toSet())
            assertEquals(w, ref.descendantsOf(id).size + 1, forest.subtreeSizeOf(id))
            assertEquals(w, listOf(id), forest.decksIn(id, DeckScope.DIRECT))
            assertEquals(w, forest.subtreeOf(id), forest.decksIn(id, DeckScope.SUBTREE))
            assertEquals(w, ref.subtreeTotal(id, own), totals[id])
            for (other in ids) {
                assertEquals("$w in subtree of $other", other == id || other in ref.ancestorsOf(id), forest.isInSubtree(id, other))
            }
            // Path resolution: the deck's own path finds it and every other deck with the same names, in pre-order.
            val ws = forest.record(id)!!.workspaceId
            val names = ref.pathNames(id)
            val expected = ref.preOrder(ws).filter { ref.pathNames(it) == names }
            assertEquals(w, expected, forest.resolvePath(ws, names))
            val folded = ref.preOrder(ws).filter { other -> ref.pathNames(other).map { it.lowercase() } == names.map { it.lowercase() } }
            assertEquals(w, folded, forest.resolvePath(ws, names.map { it.uppercase() }, ignoreCase = true))
        }

        // Moves: every pair, plus to the top level and to unknown decks.
        for (id in ids) {
            for (target in ids + listOf(null, 99_999L)) assertEquals("$where: move $id → $target", ref.checkMove(id, target), forest.checkMove(id, target))
        }
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_DECK), forest.checkMove(99_999L, null))

        // Invariants that must hold for any input.
        assertEquals("$where: every deck exactly once", ids.sorted(), forest.preOrder().sorted())
        for (id in ids) {
            val parent = forest.parentOf(id) ?: continue
            assertEquals("$where: no edge leaves its workspace", forest.record(id)!!.workspaceId, forest.record(parent)!!.workspaceId)
            assertTrue("$where: a parent comes before its children", forest.preOrder().indexOf(parent) < forest.preOrder().indexOf(id))
        }
        assertEquals(where, (ids.maxOfOrNull { ref.depthOf(it) } ?: -1), forest.maxDepth)
    }

    @Test
    fun matchesTheReferenceModelOnThousandsOfDirtyHierarchies() {
        val seen = HashMap<String, Int>()
        var longestLoop = 0
        for (seed in 0 until 3_000) {
            val decks = generate(seed)
            for (order in SiblingOrder.values()) compare(seed, decks, order)
            for (issue in DeckForest.build(decks).issues) {
                seen.merge(issue::class.simpleName!!, 1, Int::plus)
                if (issue is HierarchyIssue.Cycle) longestLoop = maxOf(longestLoop, issue.members.size)
            }
        }
        // The generated data really contains every kind of malformation, loops of several lengths included.
        for (kind in listOf("SelfParent", "MissingParent", "CrossWorkspaceParent", "Cycle", "DuplicateId")) {
            assertTrue("$kind generated ${seen[kind]} times", (seen[kind] ?: 0) >= 50)
        }
        assertTrue("longest loop $longestLoop", longestLoop >= 5)
    }

    /** Valid trees only (no anomalies), larger, so that deep and wide shapes occur too. */
    @Test
    fun matchesTheReferenceModelOnCleanTrees() {
        for (seed in 0 until 300) {
            val rnd = Random(10_000 + seed)
            val n = 1 + rnd.nextInt(80)
            val decks = (1L..n).map { id ->
                val parent = if (id == 1L || rnd.nextInt(6) == 0) null else 1L + rnd.nextLong(id - 1)
                DeckRecord(id, parent, 1L, "d${rnd.nextInt(5)}", rnd.nextInt(3).toLong())
            }
            for (order in SiblingOrder.values()) {
                compare(seed, decks, order)
                assertTrue(DeckForest.build(decks, order).isWellFormed)
            }
        }
    }

    /** The same decks in any input order give the same forest (ids identify decks; nothing depends on input order). */
    @Test
    fun inputOrderDoesNotMatter() {
        for (seed in 0 until 500) {
            val decks = generate(seed).distinctBy { it.id }
            val a = DeckForest.build(decks)
            val b = DeckForest.build(decks.shuffled(Random(seed)))
            assertEquals(a.preOrder(), b.preOrder())
            assertEquals(a.issues, b.issues)
            for (d in decks) {
                assertEquals(a.childrenOf(d.id), b.childrenOf(d.id))
                assertEquals(a.pathOf(d.id), b.pathOf(d.id))
            }
        }
    }

    @Test
    fun theViewNeverChangesTheRecords() {
        for (seed in 0 until 200) {
            val decks = generate(seed)
            val forest = DeckForest.build(decks)
            for (d in decks.distinctBy { it.id }) assertEquals(d, forest.record(d.id))
            assertFalse(forest.contains(-1L))
        }
    }
}
