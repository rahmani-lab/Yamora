package com.rahmanilab.yamora.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's state selection: every state the screen can be in, from the numbers of the active workspace alone. */
class HomeStateSelectionTest {

    private fun counts(pair: Long = 1L, due: Int = 0, new: Int = 0, total: Int = 50) =
        HomeCounts(pairId = pair, due = due, newAvailable = new, total = total)

    @Test
    fun dueAndNew() {
        assertEquals(HomeContent.Review(18, 6), selectHomeContent(counts(due = 18, new = 6), activePairId = 1, remainingNewToday = 20))
    }

    @Test
    fun dueOnly() {
        assertEquals(HomeContent.Review(12, 0), selectHomeContent(counts(due = 12, new = 0), 1, 20))
    }

    @Test
    fun newOnly_startsAReview() {
        assertEquals(HomeContent.Review(0, 10), selectHomeContent(counts(due = 0, new = 10), 1, 20))
    }

    @Test
    fun caughtUp_whenCardsExistButNothingIsDueOrNew() {
        assertEquals(HomeContent.CaughtUp, selectHomeContent(counts(due = 0, new = 0, total = 120), 1, 20))
    }

    @Test
    fun emptyWorkspace_whenThereAreNoCards() {
        assertEquals(HomeContent.EmptyWorkspace, selectHomeContent(counts(total = 0), 1, 20))
    }

    @Test
    fun emptyWorkspace_winsOverAnyCount() {
        // A workspace without cards can never be "caught up" or offer a review.
        assertEquals(HomeContent.EmptyWorkspace, selectHomeContent(counts(due = 3, new = 3, total = 0), 1, 20))
    }

    // ---- the daily new-card limit is preserved: New = min(available, limit - studied today)

    @Test
    fun newCount_isCappedByTheRemainingDailyLimit() {
        assertEquals(HomeContent.Review(4, 5), selectHomeContent(counts(due = 4, new = 40), 1, remainingNewToday = 5))
    }

    @Test
    fun newCount_isTheAvailableOnesWhenFewerThanTheLimit() {
        assertEquals(HomeContent.Review(0, 3), selectHomeContent(counts(due = 0, new = 3), 1, remainingNewToday = 20))
    }

    @Test
    fun dailyLimitReached_withNothingDue_isCaughtUp() {
        assertEquals(HomeContent.CaughtUp, selectHomeContent(counts(due = 0, new = 40), 1, remainingNewToday = 0))
    }

    @Test
    fun dailyLimitReached_dueCardsStillReviewable() {
        assertEquals(HomeContent.Review(7, 0), selectHomeContent(counts(due = 7, new = 40), 1, remainingNewToday = 0))
    }

    @Test
    fun negativeRemainingLimit_isTreatedAsZero() {
        assertEquals(HomeContent.CaughtUp, selectHomeContent(counts(due = 0, new = 5), 1, remainingNewToday = -3))
    }

    // ---- loading, and workspace switching without stale counts

    @Test
    fun loading_beforeAnyNumbersArrive() {
        assertEquals(HomeContent.Loading, selectHomeContent(null, activePairId = null, remainingNewToday = null))
        assertEquals(HomeContent.Loading, selectHomeContent(null, 1, 20))
        assertEquals(HomeContent.Loading, selectHomeContent(counts(due = 5), activePairId = null, remainingNewToday = 20))
        assertEquals(HomeContent.Loading, selectHomeContent(counts(due = 5), 1, remainingNewToday = null))
    }

    @Test
    fun loading_isNeverZeroCounts() {
        // Zero counts mean "caught up" or "empty"; they must never stand in for "not loaded yet".
        assertEquals(HomeContent.Loading, selectHomeContent(null, 1, 20))
    }

    @Test
    fun switchingWorkspace_neverShowsThePreviousWorkspacesCounts() {
        val previous = counts(pair = 1, due = 18, new = 6)
        // The user switched to workspace 2; workspace 1's numbers are still the latest ones received.
        assertEquals(HomeContent.Loading, selectHomeContent(previous, activePairId = 2, remainingNewToday = 20))
        // Once workspace 2's own numbers arrive they are shown.
        assertEquals(HomeContent.CaughtUp, selectHomeContent(counts(pair = 2, due = 0, new = 0, total = 9), 2, 20))
        assertEquals(HomeContent.EmptyWorkspace, selectHomeContent(counts(pair = 2, total = 0), 2, 20))
    }

    @Test
    fun switchingBack_ignoresTheOtherWorkspacesNumbers() {
        assertEquals(HomeContent.Loading, selectHomeContent(counts(pair = 2, due = 4), activePairId = 1, remainingNewToday = 20))
    }

    @Test
    fun initialUiState_isLoadingWithoutATitle() {
        val initial = HomeUiState()
        assertEquals(HomeContent.Loading, initial.content)
        assertEquals("", initial.workspaceTitle)
    }
}
