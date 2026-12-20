package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.decks.DeckSearchResult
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

    /**
     * A focused view's route is no longer valid (B2.4c, §6.3): the dataset was replaced or a restore is pending, the
     * workspace changed, or the deck no longer exists. Nothing of it is shown or acted on; the screen returns to the list.
     * Final: once rejected, a route stays rejected.
     */
    data object Rejected : DecksUiState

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
        val remainingNewToday: Int?,
        /** The focused deck (B2.4c), or null for the list. When set, [rows] are its sub-decks. */
        val focus: DeckFocusUi? = null,
        /** Search results (B2.4d), while the list is in search mode with an index; null otherwise. */
        val search: DeckSearchUi? = null,
        /**
         * The settled dataset epoch the rows were read from (B2.4d; see `DecksViewModel.canOpenDeck`): null for data
         * read while a restore was pending. Decks are opened from this state only when it is the current dataset.
         */
        val dataset: Long? = null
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

/**
 * A focused deck (B2.4c, §3.4): its own row (subtree and direct counts, mark, sub-deck count), its path from the top
 * level, and its parent (Back goes one level up).
 */
data class DeckFocusUi(
    val header: DeckRowUi,
    /** Top-level deck first, the focused deck last. */
    val path: List<PathSegment>,
    val parentId: Long?
)

data class PathSegment(val deckId: Long, val name: String)

/**
 * The breadcrumb's visible items (§3.4): the whole path up to 3 segments; beyond that the first segment, a collapsed
 * "…" holding the hidden ancestors in order, the parent and the deck. Pure; every segment stays reachable (the hidden
 * ones through the "…" menu).
 */
sealed interface Crumb {
    data class Segment(val segment: PathSegment) : Crumb
    data class Collapsed(val hidden: List<PathSegment>) : Crumb
}

fun breadcrumb(path: List<PathSegment>): List<Crumb> =
    if (path.size <= 3) path.map { Crumb.Segment(it) }
    else listOf(Crumb.Segment(path.first()), Crumb.Collapsed(path.subList(1, path.size - 2)), Crumb.Segment(path[path.size - 2]), Crumb.Segment(path.last()))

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
    remainingNewToday: Int?,
    /** The focused deck (B2.4c), or null for the list. It must be a deck of [model]'s workspace. */
    focusDeckId: Long? = null
): DecksUiState.Ready {
    val usable = model.prune(expanded)
    val focus = focusDeckId?.let { id ->
        val forest = model.forest()
        DeckFocusUi(
            header = model.header(id) ?: error("deck $id is not in this snapshot"),
            path = forest.pathOf(id).map { PathSegment(it, forest.record(it)!!.name) },
            parentId = forest.parentOf(id)
        )
    }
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
        rows = model.rows(usable, focus = focusDeckId, fontClass = fontClass),
        expanded = usable,
        hasParents = model.parentIds().isNotEmpty(),
        remainingNewToday = remainingNewToday,
        focus = focus
    )
}

// ------------------------------------------------------------------------------------------------- search (B2.4d)

/**
 * The Decks list's search results (B2.4d, `B2.4D_PLAN.md` §1): every deck of the active workspace whose name and path
 * match [query] (B2.4a's rule), in the index's pre-order, [count] exact. [rows] are the rendered pages; "Show more" adds
 * the next page while [hasMore]. [pending]: the index or the typed query is not current yet (the rows shown are the
 * previous ones, or none). [dataset]: the settled dataset epoch the results were computed from; only results of the
 * current dataset are shown or opened.
 */
data class DeckSearchUi(
    val query: String,
    val count: Int,
    val rows: List<DeckSearchRowUi>,
    val hasMore: Boolean,
    val pending: Boolean,
    val dataset: Long? = null
) {
    val isBlank: Boolean get() = query.isBlank()
}

/**
 * One result: the deck's row figures from the **same** presentation model as the list ([row]: subtree and direct counts,
 * sub-deck count, daily-review mark), the [highlights] on its original name, the constant-size [path] to it (the deck
 * itself excluded; [pathElided]: "first › … › grandparent › parent"), and its [ordinal] among identically named siblings.
 */
data class DeckSearchRowUi(
    val row: DeckRowUi,
    val highlights: List<IntRange>,
    val path: List<String>,
    val pathElided: Boolean,
    val ordinal: DeckSearchIndex.Ordinal?
) {
    val deckId: Long get() = row.deckId
}

/**
 * The results for [result] of [index], rendered up to [pages] pages of [DeckSearchResult.PAGE_SIZE]. Figures come from
 * [model], the list's model of the same workspace; a match that [model] no longer holds (deleted since the index was
 * built) is left out of the rows.
 */
fun deckSearchUi(model: DeckTreeModel, index: DeckSearchIndex, result: DeckSearchResult, pages: Int, pending: Boolean = false): DeckSearchUi {
    val shown = result.page(0, maxOf(1, pages) * DeckSearchResult.PAGE_SIZE)
    val rows = shown.mapNotNull { id ->
        // The header row, at the deck's real depth (TalkBack reads the level).
        val row = model.header(id)?.copy(level = maxOf(0, index.depthOf(id))) ?: return@mapNotNull null
        val path = index.displayPath(id)
        DeckSearchRowUi(row, index.highlights(id, result.terms), path.segments, path.elided, index.duplicateOrdinal(id))
    }
    return DeckSearchUi(result.query, result.count, rows, hasMore = shown.size < result.count, pending = pending)
}
