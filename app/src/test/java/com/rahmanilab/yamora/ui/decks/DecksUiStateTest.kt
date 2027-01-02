package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2.4b: the Decks screen's pure state rules ([todayReview], [studyAvailable], [decksReadyState]). */
class DecksUiStateTest {

    private fun s(id: Long, parent: Long?, total: Int = 5, new: Int = 2, due: Int = 2, learned: Int = 3, ws: Long = 1) =
        DeckStats(id, "D$id", "", -id, ws, parent, total, new, due, learned)

    private fun row(due: Int, new: Int) = DeckRowUi(
        deckId = 1, name = "D", level = 0, indent = 0, depth = 0, lead = RowLead.NONE,
        subtree = DeckCounts(total = due + new, newCount = new, dueCount = due), direct = DeckCounts(),
        childCount = 0, mark = EligibilityMark.NONE, groupId = 1
    )

    @Test
    fun todayReviewIsHomesFigureForTheSameWorkspaceOnly() {
        val e = DailyReviewEligibility.Eligible(pairId = 1, due = 7, newAvailable = 30)
        assertEquals(TodayReview(7, 20), todayReview(e, 1, remainingNewToday = 20))
        assertEquals(TodayReview(7, 0), todayReview(e, 1, remainingNewToday = 0))
        assertEquals(TodayReview(7, 30), todayReview(e, 1, remainingNewToday = 500))
        assertNull("another workspace's figures are never shown", todayReview(e, 2, 20))
        assertNull(todayReview(null, 1, 20))
        assertNull(todayReview(e, 1, null))
        assertEquals(TodayReview(0, 0), todayReview(DailyReviewEligibility.Eligible(1, -1, -3), 1, -2))
    }

    @Test
    fun studyIsAvailableWhenTheDeckQueueWouldNotBeEmpty() {
        assertTrue(studyAvailable(row(due = 1, new = 0), remainingNewToday = 0))
        assertTrue(studyAvailable(row(due = 0, new = 3), remainingNewToday = 1))
        assertFalse(studyAvailable(row(due = 0, new = 3), remainingNewToday = 0))
        assertFalse(studyAvailable(row(due = 0, new = 0), remainingNewToday = 20))
        assertTrue("an unknown allowance never disables Study", studyAvailable(row(due = 0, new = 3), remainingNewToday = null))
    }

    @Test
    fun theReadyStatePrunesExpansionAndRollsUpTheOverview() {
        // 1 > 2 > 3 > 4 > 5 (a chain), 6 a leaf, 7 of another workspace; deck 3 excluded.
        val stats = listOf(s(1, null), s(2, 1), s(3, 2), s(4, 3), s(5, 4), s(6, null, total = 0, new = 0, due = 0, learned = 0), s(7, null, ws = 2))
        val model = DeckTreeModel.build(stats, 1, excluded = setOf(3))
        val state = decksReadyState(
            model, epoch = 4, expanded = setOf(1, 2, 3, 4, 6, 7, 99), fontClass = FontClass.NORMAL,
            workspaceName = "W", mode = WorkspaceMode.GENERAL, today = TodayReview(1, 2), dailyNewLimit = 20, remainingNewToday = 5
        )
        // Leaves, foreign and unknown ids are pruned from what the screen uses.
        assertEquals(setOf(1L, 2L, 3L, 4L), state.expanded)
        // Newest first (O-6): deck 1 (created later) before deck 6; M2: deck 4 (level 3) expands inline too.
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), state.rows.map { it.deckId })
        assertEquals(RowLead.COLLAPSE, state.rows.single { it.deckId == 4L }.lead)
        assertEquals(listOf(0, 1, 2, 3, 3, 0), state.rows.map { it.indent })
        assertEquals(listOf(5L), state.rows.filter { it.showsDepthMarker }.map { it.deckId })
        assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, state.rows.single { it.deckId == 2L }.mark)
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, state.rows.single { it.deckId == 3L }.mark)
        assertEquals(DeckCounts(25, 10, 10, 15), state.rows.single { it.deckId == 1L }.subtree)
        assertTrue(state.hasParents)
        assertEquals(4L, state.epoch)
        assertEquals(5, state.remainingNewToday)
        with(state.overview) {
            assertEquals(6, deckCount)
            assertEquals(2, topLevelCount)
            assertEquals(25, cards)
            assertEquals(15, learned)
            assertEquals(1, decksNotInDailyReview)
            assertEquals(WorkspaceMode.GENERAL, mode)
            assertEquals(TodayReview(1, 2), today)
        }

        // At ≥ 130 %: one indentation step; deeper levels still expand inline and show their level.
        val large = decksReadyState(model, 4, setOf(1, 2), FontClass.LARGE, "W", WorkspaceMode.LANGUAGE, null, 20, null)
        assertEquals(listOf(1L, 2L, 3L, 6L), large.rows.map { it.deckId })
        assertEquals(RowLead.COLLAPSE, large.rows.single { it.deckId == 2L }.lead)
        assertEquals(listOf(0, 1, 1, 0), large.rows.map { it.indent })
        assertEquals(3, large.rows.single { it.deckId == 3L }.absoluteLevel)
    }

    @Test
    fun anEmptyWorkspaceIsReadyAndEmpty() {
        val state = decksReadyState(DeckTreeModel.build(emptyList(), 1, emptySet()), 0, emptySet(), FontClass.NORMAL, "W", WorkspaceMode.LANGUAGE, null, 20, null)
        assertTrue(state.isEmpty)
        assertFalse(state.hasParents)
        assertEquals(0, state.overview.deckCount)
    }
}
