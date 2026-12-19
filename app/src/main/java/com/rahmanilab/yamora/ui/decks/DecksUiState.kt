package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass

/**
 * What the recursive Decks screen shows (B2.4b, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3, §4). Built off the main thread
 * from **one** deck snapshot of the active workspace; pure, so every rule below is unit-tested.
 */
sealed interface DecksUiState {
    /** The active workspace's decks have not arrived yet (or belong to a workspace that is no longer active). */
    data object Loading : DecksUiState

    data class Ready(
        val workspaceId: Long,
        /** The dataset epoch the expansion state belongs to (B2.4a): toggles are written for this epoch only. */
        val epoch: Long,
        val overview: DecksOverviewUi,
        /** The visible rows, top-level decks and the children of expanded decks, down to the inline limit. */
        val rows: List<DeckRowUi>,
        /** The expanded decks this screen uses (already pruned to decks with sub-decks in this snapshot). */
        val expanded: Set<Long>,
        /** Whether any deck has sub-decks (the More menu's Expand all / Collapse all). */
        val hasParents: Boolean,
        /** New cards the daily limit still admits today; null until known. Decides only whether Study is available. */
        val remainingNewToday: Int?
    ) : DecksUiState {
        val isEmpty: Boolean get() = rows.isEmpty()
    }
}

/**
 * The workspace overview (§3.2, D4): identity; learning progress from the raw counts; today's review from the global
 * session's selection ([DailyReviewEligibility]) — the **only** figures that depend on exclusions and the daily limit.
 */
data class DecksOverviewUi(
    val workspaceName: String,
    val mode: WorkspaceMode,
    val deckCount: Int,
    val topLevelCount: Int,
    val cards: Int,
    val learned: Int,
    /** What "Start review" on Home offers now; null while it is not known for this workspace. */
    val today: TodayReview?,
    /** The daily new-card limit setting. */
    val dailyNewLimit: Int,
    /** Decks of this workspace excluded from the daily review. */
    val decksNotInDailyReview: Int
)

/** Due and new cards of the global (daily) session now: the same figures Home shows. */
data class TodayReview(val due: Int, val new: Int)

/**
 * Today's review for [workspaceId], exactly as Home computes it (`selectHomeContent`): due as eligible, new capped by
 * the remaining daily allowance. Null while either input is missing or [eligible] belongs to another workspace, so the
 * figures of a previous workspace are never shown.
 */
fun todayReview(eligible: DailyReviewEligibility.Eligible?, workspaceId: Long, remainingNewToday: Int?): TodayReview? {
    if (eligible == null || remainingNewToday == null || eligible.pairId != workspaceId) return null
    return TodayReview(
        due = eligible.due.coerceAtLeast(0),
        new = minOf(eligible.newAvailable, remainingNewToday.coerceAtLeast(0)).coerceAtLeast(0)
    )
}

/**
 * Whether Study on [row] can start a session (§3.3, §4): the explicit deck queue — the whole subtree, exclusions
 * ignored, new cards capped by the remaining daily allowance — would not be empty. Raw counts only, so an unknown
 * allowance never disables the button.
 */
fun studyAvailable(row: DeckRowUi, remainingNewToday: Int?): Boolean =
    row.subtree.dueCount > 0 || (row.subtree.newCount > 0 && (remainingNewToday == null || remainingNewToday > 0))

/** Assembles [DecksUiState.Ready] from one snapshot's [model] and the screen's inputs. Pure. */
fun decksReadyState(
    model: DeckTreeModel,
    epoch: Long,
    expanded: Set<Long>,
    fontClass: FontClass,
    workspaceName: String,
    mode: WorkspaceMode,
    today: TodayReview?,
    dailyNewLimit: Int,
    remainingNewToday: Int?
): DecksUiState.Ready {
    val usable = model.prune(expanded)
    val o = model.overview()
    return DecksUiState.Ready(
        workspaceId = model.workspaceId,
        epoch = epoch,
        overview = DecksOverviewUi(
            workspaceName = workspaceName,
            mode = mode,
            deckCount = o.deckCount,
            topLevelCount = o.topLevelCount,
            cards = o.cards,
            learned = o.learned,
            today = today,
            dailyNewLimit = dailyNewLimit,
            decksNotInDailyReview = model.excludedCount
        ),
        rows = model.rows(usable, focus = null, fontClass = fontClass),
        expanded = usable,
        hasParents = model.parentIds().isNotEmpty(),
        remainingNewToday = remainingNewToday
    )
}
