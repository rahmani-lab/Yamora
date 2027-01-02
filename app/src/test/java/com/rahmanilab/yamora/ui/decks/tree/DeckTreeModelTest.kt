package com.rahmanilab.yamora.ui.decks.tree

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DeckCounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2.4a: the presentation engine (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3, §4). */
class DeckTreeModelTest {

    private val ws = 1L

    /** A deck with its own counts: total, new, due, learned. */
    private fun s(id: Long, parent: Long? = null, total: Int = 0, new: Int = 0, due: Int = 0, learned: Int = 0, wsId: Long = ws, created: Long = -id) =
        DeckStats(id, "D$id", "", created, wsId, parent, total, new, due, learned)

    //   1 (5 own)            created newest first: ids ordered 1 < 2 … by created = -id
    //   ├── 2 (10 own)
    //   │   ├── 4 (20)
    //   │   │   └── 6 (1)
    //   │   │       └── 7 (2)
    //   │   └── 5 (0)  empty
    //   └── 3 (3)
    //   8 (7)
    private val stats = listOf(
        s(1, null, 5, 1, 1, 3), s(2, 1, 10, 2, 2, 5), s(3, 1, 3, 0, 0, 3), s(4, 2, 20, 4, 4, 10), s(5, 2),
        s(6, 4, 1, 0, 1, 1), s(7, 6, 2, 1, 0, 1), s(8, null, 7, 0, 0, 7), s(99, null, 100, wsId = 2)
    )

    private fun model(excluded: Set<Long> = emptySet()) = DeckTreeModel.build(stats, ws, excluded)

    @Test
    fun collapsedShowsTopLevelDecksOnlyWithSubtreeAndDirectCountsApart() {
        val rows = model().rows(emptySet())
        assertEquals(listOf(1L, 8L), rows.map { it.deckId })
        val r1 = rows[0]
        assertEquals(DeckCounts(total = 41, newCount = 8, dueCount = 8, learnedCount = 23), r1.subtree)
        assertEquals(DeckCounts(total = 5, newCount = 1, dueCount = 1, learnedCount = 3), r1.direct)
        assertEquals(2, r1.childCount)
        assertTrue(r1.isMixed)
        assertEquals(RowLead.EXPAND, r1.lead)
        assertEquals(RowLead.NONE, rows[1].lead)
        assertTrue(rows.all { it.firstInGroup && it.lastInGroup })
    }

    @Test
    fun expandingShowsChildrenInOrderAtAnyDepthWithTheIndentationCapped() {
        val m = model()
        // M2 (row 16): deck 6 at level 3 expands inline; its child 7 (level 4) is indented no further and shows its level.
        val rows = m.rows(setOf(1, 2, 4, 6))
        assertEquals(listOf(1L, 2L, 4L, 6L, 7L, 5L, 3L, 8L), rows.map { it.deckId })
        assertEquals(listOf(0, 1, 2, 3, 4, 2, 1, 0), rows.map { it.level })
        assertEquals(listOf(0, 1, 2, 3, 3, 2, 1, 0), rows.map { it.indent })
        assertEquals(listOf(1, 2, 3, 4, 5, 3, 2, 1), rows.map { it.absoluteLevel })
        assertEquals(listOf(7L), rows.filter { it.showsDepthMarker }.map { it.deckId })
        assertEquals(RowLead.COLLAPSE, rows[3].lead)           // deck 6 at level 3: expanded inline
        assertEquals(RowLead.NONE, rows[4].lead)               // deck 7: a leaf
        assertEquals(RowLead.NONE, rows[5].lead)               // empty leaf
        assertTrue(rows[5].isEmpty)
        assertEquals(listOf(true, false, false, false, false, false, false, true), rows.map { it.firstInGroup })
        assertEquals(listOf(false, false, false, false, false, false, true, true), rows.map { it.lastInGroup })
        assertEquals(1L, rows[6].groupId)
        // At large font sizes the indentation stops after one step; every level still expands inline.
        val large = m.rows(setOf(1, 2, 4), fontClass = FontClass.LARGE)
        assertEquals(listOf(1L, 2L, 4L, 6L, 5L, 3L, 8L), large.map { it.deckId })
        assertEquals(RowLead.COLLAPSE, large[1].lead)
        assertEquals(listOf(0, 1, 1, 1, 1, 1, 0), large.map { it.indent })
        assertEquals(listOf(4L, 6L, 5L), large.filter { it.showsDepthMarker }.map { it.deckId })
    }

    @Test
    fun aFocusedDeckListsItsChildrenAsTheTopLevel() {
        val rows = model().rows(setOf(4), focus = 2)
        assertEquals(listOf(4L, 6L, 5L), rows.map { it.deckId })
        assertEquals(listOf(0, 1, 0), rows.map { it.level })
        // The level shown (chip and TalkBack) is absolute, the same as in the list (M2, R-8).
        assertEquals(listOf(3, 4, 3), rows.map { it.absoluteLevel })
        assertEquals(1, model().header(1)!!.absoluteLevel)
        assertEquals(3, model().header(4)!!.absoluteLevel)
        assertEquals(DeckCounts(3, 1, 1, 2), rows[1].subtree)
        assertTrue(model().rows(emptySet(), focus = 999).isEmpty())
        assertEquals(41, model().header(1)!!.subtree.total)
        assertNull(model().header(999))
    }

    @Test
    fun theOverviewCountsEveryCardOnceAndIgnoresOtherWorkspaces() {
        val o = model().overview()
        assertEquals(DeckTreeModel.Overview(deckCount = 8, topLevelCount = 2, cards = 48, learned = 30), o)
        assertEquals(o.cards, model().rows(emptySet()).sumOf { it.subtree.total })
    }

    @Test
    fun exclusionMarksAreEligibilityOnlyAndNotInherited() {
        val m = model(excluded = setOf(4, 8, 999))
        val rows = m.rows(setOf(1, 2, 4))
        val byId = rows.associateBy { it.deckId }
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, byId[4]!!.mark)
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, byId[8]!!.mark)
        assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, byId[1]!!.mark)
        assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, byId[2]!!.mark)
        assertEquals(EligibilityMark.NONE, byId[6]!!.mark)  // below an excluded deck, but not excluded itself
        assertEquals(EligibilityMark.NONE, byId[3]!!.mark)
        // counts are the same with or without exclusions
        val plain = model().rows(setOf(1, 2, 4)).associateBy { it.deckId }
        for (id in byId.keys) {
            assertEquals(plain[id]!!.subtree, byId[id]!!.subtree)
            assertEquals(plain[id]!!.direct, byId[id]!!.direct)
        }
        assertEquals(model().overview(), m.overview())
    }

    @Test
    fun pruneKeepsOnlyExpandableDecksOfThisWorkspace() {
        assertEquals(setOf(1L, 4L), model().prune(setOf(1, 4, 3, 99, 12345)))
    }

    @Test
    fun deepAndWideHierarchiesNeedNoRecursion() {
        val n = 50_000L
        val chain = (1L..n).map { s(it, if (it == 1L) null else it - 1, total = 1, learned = if (it % 2 == 0L) 1 else 0) }
        val m = DeckTreeModel.build(chain, ws, emptySet())
        val all = (1L..n).toSet()
        val rows = m.rows(all)
        assertEquals(n.toInt(), rows.size)                  // M2: every level inline
        assertEquals(RowLead.NONE, rows.last().lead)
        assertEquals(n.toInt(), rows.last().absoluteLevel)
        assertEquals(3, rows.last().indent)
        assertEquals(n.toInt(), rows.first().subtree.total)
        val focused = m.rows(all, focus = 40_000)
        assertEquals((40_001L..n).toList(), focused.map { it.deckId })
        assertEquals(40_001, focused.first().absoluteLevel)
        val wide = DeckTreeModel.build(listOf(s(1)) + (2L..50_001L).map { s(it, 1, total = 1) }, ws, emptySet())
        assertEquals(50_001, wide.rows(setOf(1)).size)
        assertEquals(1, wide.rows(emptySet()).size)
        assertFalse(wide.rows(emptySet()).single().isMixed)
    }
}
