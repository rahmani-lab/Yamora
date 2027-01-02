package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2.4c: the focused view's pure rules — the breadcrumb ([breadcrumb]) and the focused state ([decksReadyState]). */
class DeckFocusStateTest {

    private fun path(n: Int) = (1..n).map { PathSegment(it.toLong(), "L$it") }

    @Test
    fun upToThreeSegmentsTheWholePathIsShown() {
        for (n in 1..3) assertEquals(path(n).map { Crumb.Segment(it) }, breadcrumb(path(n)))
    }

    @Test
    fun beyondThreeTheMiddleCollapsesAndEverySegmentStaysReachable() {
        for (n in 4..60) {
            val p = path(n)
            val crumbs = breadcrumb(p)
            assertEquals("constant size at depth $n", 4, crumbs.size)
            assertEquals(Crumb.Segment(p.first()), crumbs[0])
            assertEquals(Crumb.Segment(p[n - 2]), crumbs[2])
            assertEquals(Crumb.Segment(p.last()), crumbs[3])
            val hidden = (crumbs[1] as Crumb.Collapsed).hidden
            assertEquals(p.subList(1, n - 2), hidden)
            // every segment is either visible or in the "…" menu, once, in order
            val all = listOf(p.first()) + hidden + listOf(p[n - 2], p.last())
            assertEquals(p, all)
        }
    }

    private fun s(id: Long, parent: Long?, total: Int = 3) = DeckStats(id, "D$id", "", -id, 1L, parent, total, 1, 1, 1)

    @Test
    fun theFocusedStateShowsTheDecksSubDecksWithIndentationFromTheFocus() {
        // a 10-level chain 1 > 2 > … > 10, deck 4 also holds a leaf 11
        val stats = (1L..10L).map { s(it, if (it == 1L) null else it - 1) } + s(11, 4)
        val model = DeckTreeModel.build(stats, 1, emptySet())
        val st = decksReadyState(model, 3, setOf(5, 6, 7), FontClass.NORMAL, "W", WorkspaceMode.LANGUAGE, null, 20, 20, focusDeckId = 4)
        val f = st.focus!!
        assertEquals(4L, f.header.deckId)
        assertEquals(3L, f.parentId)
        assertEquals(listOf(1L, 2L, 3L, 4L), f.path.map { it.deckId })
        assertEquals(DeckCounts(total = 24, newCount = 8, dueCount = 8, learnedCount = 8), f.header.subtree) // decks 4–11
        assertEquals(2, f.header.childCount)
        // rows: deck 4's children, indentation counted from the focus and capped at 3; M2 (R-8): deck 8 expands inline
        // too, and the level shown counts on from the focused deck's (absolute). Newest first: deck 5 before deck 11.
        val deeper = decksReadyState(model, 3, setOf(5, 6, 7, 8, 9), FontClass.NORMAL, "W", WorkspaceMode.LANGUAGE, null, 20, 20, focusDeckId = 4)
        assertEquals(listOf(5L, 6L, 7L, 8L, 11L), st.rows.map { it.deckId })
        assertEquals(listOf(0, 1, 2, 3, 0), st.rows.map { it.indent })
        assertEquals(RowLead.EXPAND, st.rows.single { it.deckId == 8L }.lead)
        assertEquals(listOf(5L, 6L, 7L, 8L, 9L, 10L, 11L), deeper.rows.map { it.deckId })
        assertEquals(listOf(0, 1, 2, 3, 3, 3, 0), deeper.rows.map { it.indent })
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 5), deeper.rows.map { it.absoluteLevel })
        assertEquals(listOf(9L, 10L), deeper.rows.filter { it.showsDepthMarker }.map { it.deckId })
        assertEquals(RowLead.COLLAPSE, deeper.rows.single { it.deckId == 8L }.lead)
        // a focused top-level deck has no parent; Back returns to the list
        assertNull(decksReadyState(model, 3, emptySet(), FontClass.NORMAL, "W", WorkspaceMode.LANGUAGE, null, 20, 20, focusDeckId = 1).focus!!.parentId)
    }

    @Test
    fun theDeepestDeckOfALongChainCanBeFocusedWithItsFullPath() {
        val n = 5_000L
        val stats = (1L..n).map { s(it, if (it == 1L) null else it - 1) }
        val model = DeckTreeModel.build(stats, 1, emptySet())
        val st = decksReadyState(model, 0, emptySet(), FontClass.LARGE, "W", WorkspaceMode.LANGUAGE, null, 20, 20, focusDeckId = n)
        assertEquals(n.toInt(), st.focus!!.path.size)
        assertTrue(st.rows.isEmpty())
        assertEquals(4, breadcrumb(st.focus!!.path).size)
    }
}
