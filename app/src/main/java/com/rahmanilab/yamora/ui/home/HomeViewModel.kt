package com.rahmanilab.yamora.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.StatsRepository
import com.rahmanilab.yamora.data.repository.displayTitle
import com.rahmanilab.yamora.ui.appContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** What the primary learning area of Home shows. Exactly one applies at any time. */
sealed interface HomeContent {
    /** The active workspace's numbers have not arrived yet: placeholders, never zeros. */
    data object Loading : HomeContent

    /** The active workspace has no cards: the welcome card, which carries the only "Add a card". */
    data object EmptyWorkspace : HomeContent

    /** Cards exist and at least one is due or new today: counts and "Start review". */
    data class Review(val dueCount: Int, val newCount: Int) : HomeContent

    /** Cards exist but none is due or new today: a calm "nothing to review" state, no action. */
    data object CaughtUp : HomeContent
}

data class HomeUiState(
    /** Name of the active workspace, e.g. "Persian → German". Blank until it is known. */
    val workspaceTitle: String = "",
    val content: HomeContent = HomeContent.Loading
)

/** Due, new-available and total card counts of one workspace (language pair). */
data class HomeCounts(val pairId: Long, val due: Int, val newAvailable: Int, val total: Int)

/**
 * Chooses the [HomeContent] for the active workspace. Pure, so every state is unit-tested.
 *
 * [counts] belong to the workspace they were observed for ([HomeCounts.pairId]). If they do not belong
 * to [activePairId] (the user has just switched workspace and the new numbers have not arrived yet), or
 * there are none yet, the result is [HomeContent.Loading]: stale counts of the previous workspace are
 * never shown. [remainingNewToday] is the daily new-card limit minus the new cards already studied today.
 */
fun selectHomeContent(counts: HomeCounts?, activePairId: Long?, remainingNewToday: Int?): HomeContent {
    if (counts == null || activePairId == null || remainingNewToday == null || counts.pairId != activePairId) {
        return HomeContent.Loading
    }
    if (counts.total <= 0) return HomeContent.EmptyWorkspace
    val due = counts.due.coerceAtLeast(0)
    val new = minOf(counts.newAvailable, remainingNewToday.coerceAtLeast(0)).coerceAtLeast(0)
    return if (due + new > 0) HomeContent.Review(due, new) else HomeContent.CaughtUp
}

class HomeViewModel(
    private val stats: StatsRepository,
    private val settings: SettingsRepository,
    private val languagePairRepository: LanguagePairRepository,
    private val eligibility: DailyReviewEligibility
) : ViewModel() {

    // Counts follow the active workspace. Each emission is tagged with the workspace it belongs to, so
    // after a switch the previous workspace's numbers can be recognised as stale (see selectHomeContent).
    // Due and new are what "Start review" offers (DailyReviewEligibility: the global session's own selection, Study
    // decks exclusions included); the total only tells an empty workspace apart (raw, every card).
    @OptIn(ExperimentalCoroutinesApi::class)
    private val countsFlow = settings.activePairId.flatMapLatest { pairId ->
        combine(
            eligibility.observe(pairId),
            stats.observeTotalCardsForPair(pairId)
        ) { eligible, total -> HomeCounts(pairId, eligible.due, eligible.newAvailable, total) }
    }

    /** The daily new-card allowance left; follows the day, so it resets at midnight while Home stays open. */
    private val remainingNewFlow = eligibility.observeRemainingNewToday()

    private val workspaceTitleFlow = combine(
        languagePairRepository.observePairs(),
        languagePairRepository.activePairId
    ) { pairs, id -> (pairs.firstOrNull { it.id == id } ?: pairs.firstOrNull())?.displayTitle.orEmpty() }

    val uiState: StateFlow<HomeUiState> =
        combine(
            countsFlow,
            remainingNewFlow,
            workspaceTitleFlow,
            settings.activePairId
        ) { counts, remainingNew, title, activePairId ->
            HomeUiState(
                workspaceTitle = title,
                content = selectHomeContent(counts, activePairId, remainingNew)
            )
        }.stateIn(
            viewModelScope,
            // replayExpirationMillis = 0: once Home has been off screen long enough for collection to stop, the
            // last value is dropped, so coming back never flashes the numbers or title of an earlier workspace.
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
            HomeUiState()
        )

    companion object {
        val Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    appContainer.statsRepository,
                    appContainer.settingsRepository,
                    appContainer.languagePairRepository,
                    appContainer.dailyReviewEligibility
                )
            }
        }
    }
}
