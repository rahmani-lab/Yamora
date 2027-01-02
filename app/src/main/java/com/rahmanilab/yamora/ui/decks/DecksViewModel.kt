package com.rahmanilab.yamora.ui.decks

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.content.ContentResolver
import android.net.Uri
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.repository.DeckReorganizer
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationOutcome
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.ui.backup.DataOperationRunner
import com.rahmanilab.yamora.ui.backup.DataOperationUi
import com.rahmanilab.yamora.ui.backup.TransferText
import com.rahmanilab.yamora.ui.backup.UndoOffer
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeFlow
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeUi
import com.rahmanilab.yamora.ui.decks.reorganize.SelectRowUi
import com.rahmanilab.yamora.ui.decks.reorganize.SelectSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.InvalidDeckParentException
import com.rahmanilab.yamora.data.repository.ChildDestination
import com.rahmanilab.yamora.data.repository.MoveOutcome
import com.rahmanilab.yamora.data.repository.MovePlan
import com.rahmanilab.yamora.domain.decks.DeckSiblingNames
import com.rahmanilab.yamora.domain.hierarchy.DeckDestinations
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.rahmanilab.yamora.data.repository.directCounts
import com.rahmanilab.yamora.data.repository.subtreeCounts
import com.rahmanilab.yamora.ui.UiText
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.ui.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.rahmanilab.yamora.data.preferences.DeckExpansionSession
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.displayTitle
import com.rahmanilab.yamora.data.repository.workspaceMode
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart

/**
 * B2.4e: starts sharing at once, then behaves as `SharingStarted.WhileSubscribed(5_000)`: stops 5 s after the last
 * subscriber leaves (and if none arrives within 5 s), restarts with the next. For the screen's own data, which its
 * ViewModel (created as the screen opens) can start loading before the screen's first frame has been drawn.
 */
private object StartedNowThenWhileSubscribed : SharingStarted {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun command(subscriptionCount: StateFlow<Int>): Flow<SharingCommand> =
        subscriptionCount
            .transformLatest { count ->
                if (count > 0) emit(SharingCommand.START)
                else {
                    delay(5_000)
                    emit(SharingCommand.STOP)
                }
            }
            .onStart { emit(SharingCommand.START) }
            .distinctUntilChanged()
}

/**
 * A top-level deck together with its direct sub-decks (the B2.2 grouping, kept for the deletion safeguards). A [DeckStats] holds a deck's **own** cards only;
 * [subtreeCounts] holds every deck's **subtree** counts — the deck and every deck below it, at any depth (B2.2b) — which
 * is what each row shows and what its Study button covers.
 */
data class DeckGroup(
    val parent: DeckStats,
    val children: List<DeckStats>,
    val subtreeCounts: Map<Long, DeckCounts> = emptyMap()
) {
    val hasChildren: Boolean get() = children.isNotEmpty()

    /** The counts of [deck]'s whole subtree (its own counts when the subtree was not computed). */
    fun counts(deck: DeckStats): DeckCounts = subtreeCounts[deck.id] ?: deck.directCounts()

    val totalCards: Int get() = counts(parent).total
    val dueCount: Int get() = counts(parent).dueCount
    val newCount: Int get() = counts(parent).newCount
    val learnedCount: Int get() = counts(parent).learnedCount
}

/** Why a deck cannot be deleted from the Decks screen (B2.2c). */
sealed interface DeletionBlock {
    /** Stored links from older data point into what would be deleted (another workspace, part of a loop): B2.3. */
    data object OldLinks : DeletionBlock
}

/**
 * The delete dialog's content, built from **precise previews** (B2.2c, B2.5b): "Delete" carries out exactly the preview
 * computed for what the dialog shows, or nothing.
 */
sealed interface DeckDeletionUi {
    val name: String

    /** A deck without sub-decks: delete it and its [DeckDeletionPreview.deletedCardIds]. */
    data class ConfirmDeck(override val name: String, val preview: DeckDeletionPreview) : DeckDeletionUi

    /** A deck with sub-decks, at any depth: the explicit choices of R3 (B2.5b). */
    data class Choose(val choices: DeletionChoices) : DeckDeletionUi {
        override val name: String get() = choices.name
    }

    /** Nothing can be deleted from here. */
    data class Blocked(override val name: String, val block: DeletionBlock) : DeckDeletionUi
}

class DecksViewModel(
    private val deckRepository: DeckRepository,
    private val settings: SettingsRepository,
    private val bundleRepository: BundleRepository,
    private val operations: DeckOperations,
    private val workspaces: LanguagePairRepository,
    private val eligibility: DailyReviewEligibility,
    private val clock: () -> Long = System::currentTimeMillis,
    /** How often "due now" is re-evaluated while the screen is shown (the same tick as [DailyReviewEligibility]). */
    private val tickMillis: Long = 60_000L,
    /**
     * Where the debounced expansion writes run. Not the ViewModel's scope, so the last toggle is still written when the
     * screen is closed; every write is fenced by its dataset epoch either way (B2.4a).
     */
    writerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** The app's shared expanded-deck state (B2.4c, P-2); a private one over [writerScope] when not given (tests). */
    expansionSession: DeckExpansionSession? = null,
    /** The focused deck this screen shows (B2.4c), or null for the Decks list. */
    private val focus: DeckFocusRoute? = null,
    /** Where the list's search mode is kept across process death (B2.4d); null in tests that do not need it. */
    private val savedState: SavedStateHandle? = null,
    /** The search debounce (B2.4d, S-6). */
    private val searchDebounceMillis: Long = 120L,
    /** Merge and Group Decks (M2); null in tests that do not use it. */
    private val reorganizer: DeckReorganizer? = null,
    /** Undo after a merge or group: restoring its recovery backup (M2); null in tests that do not use it. */
    private val recovery: RecoveryBackupRepository? = null
) : ViewModel() {

    /** A focused view's route arguments (§5.1): the deck, and the workspace and dataset epoch it was opened in. */
    data class DeckFocusRoute(val deckId: Long, val workspaceId: Long, val epoch: Long)

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    /** Export one deck together with its sub-decks and cards to [uri]. */
    fun exportDeck(resolver: ContentResolver, uri: Uri, deckId: Long, includeProgress: Boolean) {
        viewModelScope.launch(dataSession) {
            bundleRepository.exportToUri(
                resolver, uri,
                deckIds = setOf(deckId), bookIds = emptySet(),
                includeLinkedDecks = false, includeProgress = includeProgress
            ).onSuccess {
                _messages.tryEmit(UiText.of(R.string.bundle_exported, it.decks, it.books))
            }.onFailure {
                _messages.tryEmit(UiText.of(R.string.bundle_export_failed))
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ the snapshot

    /** The settled dataset epoch as read: [epoch] is null while a restore is pending. */
    private data class Settled(val epoch: Long?)

    /**
     * The settled dataset epoch **now** (null before it is first read), followed eagerly, whether or not the screen is
     * shown: what a tap is checked against (B2.4d), so a state kept from before a restore or its Undo is never taken
     * for the current one. Followed off the main thread, and the screen state is built from it (B2.4e): no state is
     * shown before it has been read, so a tap on what is shown is never checked against a value not yet read.
     */
    private val settledNow: StateFlow<Settled?> =
        settings.settledDatasetEpoch.map { Settled(it) }
            .stateIn(CoroutineScope(viewModelScope.coroutineContext + Dispatchers.Default), SharingStarted.Eagerly, null)

    /**
     * One `observeDeckStats` emission of one workspace: every deck's own counts (B2.2b), with the [dataset] it was read
     * from (B2.4d): the settled dataset epoch when its query was started, or null when a restore was pending then.
     */
    private data class Snapshot(val workspaceId: Long, val stats: List<DeckStats>, val dataset: Long?)

    private val ticks: Flow<Long> = flow {
        while (true) {
            emit(clock())
            delay(tickMillis)
        }
    }

    /**
     * The active workspace's decks. Re-queried on every [ticks] tick as well as on every data change, so cards that
     * fall due while the screen stays open are counted as due (the same clock as Home's daily-review figures).
     *
     * Also re-queried when the settled dataset changes (B2.4d): a restore settles only after its data is committed, so a
     * snapshot tagged with a settled epoch was read from that dataset; one read before (still showing the replaced data
     * for a moment) keeps the earlier tag and is never offered to search.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val snapshot: StateFlow<Snapshot?> =
        combine(settings.activePairId, settings.settledDatasetEpoch) { ws, ds -> ws to ds }
            .distinctUntilChanged()
            .flatMapLatest { (pairId, dataset) ->
                ticks.flatMapLatest { now -> deckRepository.observeDeckStats(pairId, now) }
                    .distinctUntilChanged()
                    .map { Snapshot(pairId, it, dataset) }
            }
            // B2.4e: collected off the main thread, so the deck query never waits for the main thread to finish the
            // frame it is drawing, and comparing two 5,000-deck lists (distinctUntilChanged) never runs on it. Started
            // when this ViewModel is created (the screen is opening), not a frame later when the screen first
            // subscribes; then kept while subscribed, as before. The values and their order are unchanged.
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, StartedNowThenWhileSubscribed, null)

    /**
     * The B2.2 grouping (a top-level deck and its direct sub-decks), kept for tests that read the first two levels. The
     * screen shows [state]; deletion and moves (B2.5b) work at any depth from the presentation model.
     */
    val groups: StateFlow<List<DeckGroup>> =
        snapshot.filterNotNull()
            .map { buildGroups(it.stats) }
            .flowOn(Dispatchers.Default) // the hierarchy is built off the main thread
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A presentation model with the dataset its snapshot was read from (see [Snapshot.dataset]). */
    private class TaggedModel(val model: DeckTreeModel, val dataset: Long?)

    /**
     * The newest presentation model (B2.5b): what the management actions build their pickers and checks from. Declared
     * before [taggedModel], which starts at once and sets it from another thread.
     */
    @Volatile
    private var latestTagged: TaggedModel? = null

    /** The presentation model of one snapshot (B2.4a): forest, subtree counts and exclusion marks, built once. */
    private val taggedModel: Flow<TaggedModel> =
        combine(snapshot.filterNotNull(), settings.excludedDeckIds) { s, excluded ->
            TaggedModel(DeckTreeModel.build(s.stats, s.workspaceId, excluded), s.dataset)
        }.onEach { latestTagged = it } // read by the management actions (B2.5b)
            .flowOn(Dispatchers.Default)
            // Shared: the list and its search (B2.4d) use the same model, built once per snapshot. Built as soon as the
            // snapshot arrives, like the snapshot itself (B2.4e); it writes nothing. The screen state (below), which
            // prunes stored preferences, still starts only when the screen subscribes.
            .shareIn(viewModelScope, StartedNowThenWhileSubscribed, replay = 1)

    private val model: Flow<DeckTreeModel> = taggedModel.map { it.model }

    // ----------------------------------------------------------------------------------------------- expansion (O-2)

    private val expansions = expansionSession ?: DeckExpansionSession(settings, writerScope)

    /**
     * The active workspace's expanded decks (shared by the list and every focused view, P-2), with the dataset epoch
     * they belong to: empty for an earlier dataset or while a restore is pending.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val expansion: Flow<Triple<Long, Long, Set<Long>>> =
        settings.activePairId.flatMapLatest { ws -> expansions.observe(ws).map { Triple(ws, it.epoch, it.ids.toSet()) } }

    private val _fontClass = MutableStateFlow(FontClass.NORMAL)

    /** The screen's font class (inline indentation levels: 3, or 1 at ≥ 130 %), from the composition's font scale. */
    fun setFontClass(fontClass: FontClass) {
        _fontClass.value = fontClass
    }

    // ------------------------------------------------------------------------------------------------- the overview

    private data class Workspace(val id: Long, val name: String, val mode: WorkspaceMode)

    private val workspace: Flow<Workspace> =
        combine(workspaces.observePairs(), settings.activePairId) { pairs, id ->
            val pair = pairs.firstOrNull { it.id == id }
            Workspace(id, pair?.displayTitle.orEmpty(), pair?.workspaceMode ?: WorkspaceMode.LANGUAGE)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val eligible: Flow<DailyReviewEligibility.Eligible> =
        settings.activePairId.flatMapLatest { eligibility.observe(it) }

    private data class Daily(val eligible: DailyReviewEligibility.Eligible?, val remainingNew: Int?, val limit: Int)

    private val daily: Flow<Daily> =
        combine(eligible, eligibility.observeRemainingNewToday(), settings.settings.map { it.dailyNewLimit }) { e, r, l -> Daily(e, r, l) }

    // ------------------------------------------------------------------------------------------------ search (B2.4d)

    /**
     * The list's search mode (S-1): the query, the pages shown, and the workspace and dataset epoch it was opened in. It
     * is closed when either changes, so no query or result outlives its workspace or dataset (also after process death:
     * it is restored from [savedState] only to be checked against the current ones).
     */
    private data class SearchInput(val query: String, val pages: Int, val workspaceId: Long, val epoch: Long, val session: Long)

    /**
     * Search sessions (M3a): one per opening of search mode (and per restore after process death). The debounced query
     * and the index each carry the session they were computed for, so the results are never built from parts of two
     * sessions (see [searchResults]). Not saved: a restored search starts a new session.
     */
    private val sessions = java.util.concurrent.atomic.AtomicLong()

    private val _search = MutableStateFlow(if (focus == null) restoreSearch() else null)

    /** The text in the search field, updated synchronously; null when search is closed. */
    private val _searchText = MutableStateFlow(_search.value?.query)
    val searchText: StateFlow<String?> = _searchText.asStateFlow()

    private fun restoreSearch(): SearchInput? {
        val h = savedState ?: return null
        val q = h.get<String>(KEY_QUERY) ?: return null
        return SearchInput(
            q, h.get<Int>(KEY_PAGES) ?: 1, h.get<Long>(KEY_WS) ?: return null, h.get<Long>(KEY_EPOCH) ?: return null,
            sessions.incrementAndGet()
        )
    }

    private fun setSearch(input: SearchInput?) {
        _search.value = input
        _searchText.value = input?.query
        val h = savedState ?: return
        // SavedStateHandle is written on the main thread (the auto-close above runs off it).
        viewModelScope.launch(Dispatchers.Main.immediate) {
            h[KEY_QUERY] = input?.query
            h[KEY_PAGES] = input?.pages
            h[KEY_WS] = input?.workspaceId
            h[KEY_EPOCH] = input?.epoch
        }
    }

    /** Opens search mode for the workspace and dataset shown now (no effect on a focused view or before data). */
    fun openSearch() {
        if (focus != null || _search.value != null) return
        val s = state.value as? DecksUiState.Ready ?: return
        setSearch(SearchInput("", 1, s.workspaceId, s.epoch, sessions.incrementAndGet()))
    }

    fun setSearchQuery(query: String) {
        val cur = _search.value ?: return
        if (cur.query != query) setSearch(cur.copy(query = query, pages = 1))
    }

    /** Renders the next page of results ("Show more"); every match stays reachable. */
    fun showMoreResults() {
        val cur = _search.value ?: return
        setSearch(cur.copy(pages = cur.pages + 1))
    }

    fun closeSearch() = setSearch(null)

    /**
     * The index of the current snapshot, built lazily while search is open (S-4), with the model it was built from and
     * that model's [dataset].
     */
    private class IndexFor(val model: DeckTreeModel, val index: DeckSearchIndex, val dataset: Long?, val session: Long)

    @Volatile
    private var latestIndex: IndexFor? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchIndex: Flow<IndexFor?> =
        _search.map { it?.session }.distinctUntilChanged().flatMapLatest { session ->
            if (session == null) flowOf(null)
            // A newer snapshot cancels the build of an older one (mapLatest); never on the main thread.
            else taggedModel.mapLatest { t ->
                IndexFor(t.model, DeckSearchIndex.build(t.model.forest(), t.model.workspaceId), t.dataset, session)
            }.flowOn(Dispatchers.Default)
        }.onEach { latestIndex = it }

    /** A settled query, with the search session it was typed in (M3a). */
    private data class SettledQuery(val session: Long, val query: String)

    /** The query the results are computed for: debounced while typing (S-6), at once when cleared. */
    @OptIn(FlowPreview::class)
    private val settledQuery: Flow<SettledQuery?> =
        _search.map { it?.let { SettledQuery(it.session, it.query) } }.distinctUntilChanged()
            .debounce { q -> if (q == null || q.query.isBlank()) 0L else searchDebounceMillis }

    private data class SearchStep(val input: SearchInput?, val query: String?, val index: IndexFor?, val settled: Long?)

    /** The current search, or null when closed. Outdated computations are cancelled and their results dropped. */
    private class SearchComputed(val input: SearchInput, val ui: DeckSearchUi?, val model: DeckTreeModel?)

    /**
     * The results of the current search ([SearchComputed]).
     *
     * M3a: [settledQuery] and [searchIndex] observe [_search] on their own, so either may still hold a value of an
     * earlier search session when this combine already sees the current one (e.g. the search of a replaced dataset
     * closes itself and is opened again at once). Only a query and an index of the **current** session are used; a
     * value of an earlier one counts as not there yet. Results are therefore never built from an earlier session and
     * then taken back when that session's later values arrive.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchResults: Flow<SearchComputed?> =
        combine(_search, settledQuery, searchIndex, settledNow) { input, q, ix, settled ->
            SearchStep(
                input,
                q?.takeIf { it.session == input?.session }?.query,
                ix?.takeIf { it.session == input?.session },
                settled?.epoch
            )
        }.mapLatest { (input, q, ix, settled) ->
            when {
                input == null -> null
                // No index yet, or one of a snapshot read before the current dataset (right after a restore or its
                // Undo, deck ids may name other decks now): nothing is shown, the screen shows that the results are
                // loading, until the snapshot of the current dataset arrives.
                ix == null || ix.dataset != input.epoch || input.epoch != settled -> SearchComputed(input, null, null)
                else -> {
                    val query = q ?: ""
                    val result = ix.index.search(query)
                    val ui = deckSearchUi(ix.model, ix.index, result, input.pages, pending = query != input.query)
                    SearchComputed(input, ui.copy(dataset = ix.dataset), ix.model)
                }
            }
        }.flowOn(Dispatchers.Default)
            .onStart { emit(null) }

    /** A result's whole path, top-level first, the deck itself last (for the full-path dialog and TalkBack). */
    fun searchFullPath(deckId: Long): List<String> = latestIndex?.index?.fullPath(deckId).orEmpty()

    /**
     * Whether the search result [deckId] of the [shown] state may be opened (B2.4d): only a result of the search on
     * screen, computed from the current dataset, with no restore pending. A tap on a result shown just before a restore
     * or its Undo replaced the data is ignored, so it can never open the deck that reuses its id in the new data.
     */
    fun canOpenSearchResult(shown: DecksUiState, deckId: Long): Boolean {
        val s = shown as? DecksUiState.Ready ?: return false
        val search = s.search ?: return false
        val settled = settledNow.value?.epoch ?: return false
        return search.dataset == settled && s.epoch == settled && search.rows.any { it.deckId == deckId }
    }

    fun canOpenSearchResult(deckId: Long): Boolean = canOpenSearchResult(state.value, deckId)

    /**
     * Whether a deck of the [shown] list or focused view may be opened (its cards, its focused view, Study, a
     * breadcrumb, Up): only when what is shown was read from the current dataset, with no restore pending. A state kept
     * from before a restore or its Undo (shown for a moment, e.g. on returning to the screen) is not acted on, so its
     * ids can never open the deck that reuses them in the new data.
     */
    fun canOpenDeck(shown: DecksUiState): Boolean {
        val s = shown as? DecksUiState.Ready ?: return false
        val settled = settledNow.value?.epoch ?: return false
        return s.dataset == settled && s.epoch == settled
    }

    fun canOpenDeck(): Boolean = canOpenDeck(state.value)

    // ------------------------------------------------------------------------------------------------- screen state

    private var workspacesPruned = false

    /**
     * The screen (B2.4b). [DecksUiState.Loading] until the snapshot, the expansion state and the workspace all belong to
     * the active workspace, so nothing of a previous workspace is ever shown with another's.
     */
    private class Inputs(
        val model: DeckTreeModel, val ws: Long, val epoch: Long, val ids: Set<Long>, val font: FontClass,
        val workspace: Workspace, val daily: Daily, val dataset: Long?
    )

    /** Once a focused view's route is rejected, it stays rejected (§6.3). */
    @Volatile
    private var rejected = false

    /** The list or focused view without search results (B2.4c), recomputed on data, expansion and settings changes. */
    private val baseState: Flow<DecksUiState> =
        combine(
            combine(taggedModel, expansion, _fontClass, workspace, daily) { t, (ws, epoch, ids), font, w, d ->
                Inputs(t.model, ws, epoch, ids, font, w, d, t.dataset)
            },
            // The same value a tap is checked against, once read (B2.4e).
            settledNow.filterNotNull().map { it.epoch }
        ) { i, settled ->
            when (val verdict = focus?.let { focusVerdict(it, i, settled) }) {
                is DecksUiState.Rejected, is DecksUiState.Loading -> verdict
                else -> if (i.model.workspaceId != i.ws || i.workspace.id != i.ws) DecksUiState.Loading
                else decksReadyState(
                    model = i.model, epoch = i.epoch, expanded = i.ids, fontClass = i.font,
                    workspaceName = i.workspace.name, mode = i.workspace.mode,
                    today = todayReview(i.daily.eligible, i.ws, i.daily.remainingNew),
                    dailyNewLimit = i.daily.limit, remainingNewToday = i.daily.remainingNew,
                    focusDeckId = focus?.deckId
                ).let { ready ->
                    // Pruned on load (§6): decks deleted since, or without sub-decks now, drop out of the stored state.
                    if (ready.expanded.size != i.ids.size) expansions.update(i.ws, i.epoch, i.ids) { i.model.prune(it) }
                    ready.copy(dataset = i.dataset)
                }
            }
        }.flowOn(Dispatchers.Default)

    /**
     * The screen (B2.4b, B2.4c), with the list's search results (B2.4d) attached separately, so typing recomputes only
     * the search, never the list's rows.
     */
    val state: StateFlow<DecksUiState> =
        combine(baseState, searchResults) { base, found ->
            if (base is DecksUiState.Ready && base.focus == null) base.copy(search = searchFor(found, base)) else base
        }.flowOn(Dispatchers.Default)
            .onStart { pruneWorkspacesOnce() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecksUiState.Loading)

    /**
     * The search results to show with this state, or null. Search closes when the workspace or the dataset changed since
     * it was opened (or a restore is pending); results built from another workspace's model are never shown.
     */
    private fun searchFor(found: SearchComputed?, base: DecksUiState.Ready): DeckSearchUi? {
        val input = _search.value ?: return null
        // A restore advances the epoch at once (also while it is pending); a workspace switch changes the workspace.
        if (input.workspaceId != base.workspaceId || input.epoch != base.epoch) {
            setSearch(null)
            return null
        }
        if (found == null || found.input.workspaceId != base.workspaceId || found.input.epoch != base.epoch) return null
        if (found.model?.workspaceId != base.workspaceId) return null
        return found.ui
    }

    /**
     * Route validation (§6.3), on opening and on every change: the route's dataset epoch must be the current one with no
     * restore pending, its workspace the active one, and its deck a deck of that workspace in this snapshot. Returns
     * [DecksUiState.Rejected] (final), [DecksUiState.Loading] while the snapshot is not yet the workspace's, or null when
     * the route is valid.
     */
    private fun focusVerdict(route: DeckFocusRoute, i: Inputs, settled: Long?): DecksUiState? {
        if (rejected) return DecksUiState.Rejected
        val stale = settled == null || settled != route.epoch || i.ws != route.workspaceId ||
            (i.model.workspaceId == route.workspaceId && route.deckId !in i.model)
        if (stale) {
            rejected = true
            return DecksUiState.Rejected
        }
        return if (i.model.workspaceId != route.workspaceId) DecksUiState.Loading else null
    }

    /**
     * Drops the remembered expansion of workspaces that no longer exist (§6, bounded state), once, when the screen first
     * shows. Not at construction: only a shown screen writes its preferences.
     */
    private fun pruneWorkspacesOnce() {
        if (workspacesPruned) return
        workspacesPruned = true
        viewModelScope.launch {
            val existing = workspaces.observePairs().first().map { it.id }.toSet()
            if (existing.isNotEmpty()) settings.pruneDeckExpansionWorkspaces(existing)
        }
    }

    /** Expands or collapses [deckId] (a deck with sub-decks), remembered per workspace for this dataset. */
    fun toggleExpanded(deckId: Long) {
        val s = state.value as? DecksUiState.Ready ?: return
        // What the user saw decides the direction; the change applies to the shared set as it is now (P-2).
        val expand = deckId !in s.expanded
        expansions.update(s.workspaceId, s.epoch, s.expanded) { if (expand) it + deckId else it - deckId }
    }

    /** Expands every deck that has sub-decks (rows beyond the inline limit stay behind their drill-in mark). */
    fun expandAll() {
        val s = state.value as? DecksUiState.Ready ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val m = model.first()
            if (m.workspaceId == s.workspaceId) setExpanded(s, m.parentIds().toSet())
        }
    }

    fun collapseAll() {
        val s = state.value as? DecksUiState.Ready ?: return
        setExpanded(s, emptySet())
    }

    private fun setExpanded(s: DecksUiState.Ready, ids: Set<Long>) {
        expansions.set(s.workspaceId, s.epoch, ids)
    }

    /** Writes a pending expansion change now (the screen calls it when it stops, before a possible process death). */
    fun flushExpansion() {
        viewModelScope.launch { flushPendingExpansion() }
    }

    /** Writes a pending expansion change and returns whether one was stored (false: none, or dropped by its epoch). */
    suspend fun flushPendingExpansion(): Boolean = expansions.flush()

    /** The deck of [deckId] in the current snapshot (for the edit, export and sub-deck dialogs). */
    fun deck(deckId: Long): DeckStats? = snapshot.value?.stats?.firstOrNull { it.id == deckId }

    /**
     * Every count is the deck's whole subtree, computed from the same query's rows (one snapshot).
     */
    private fun buildGroups(flat: List<DeckStats>): List<DeckGroup> {
        val subtree = subtreeCounts(flat)
        val childrenByParent = flat.filter { it.parentId != null }.groupBy { it.parentId }
        return flat.filter { it.parentId == null }
            .map { top -> DeckGroup(top, childrenByParent[top.id].orEmpty(), subtree) }
    }

    // ------------------------------------------------------------------------------------ management (B2.5b)

    /**
     * The newest model of what the screen shows: the active workspace's, read from the current dataset with no restore
     * pending (as [canOpenDeck]). Null otherwise (before data, right after a workspace switch, a restore or its Undo), and
     * the management actions then do nothing: ids of a replaced dataset may name other decks now.
     */
    private fun shownModel(): DeckTreeModel? {
        val s = state.value as? DecksUiState.Ready ?: return null
        if (!canOpenDeck(s)) return null
        val t = latestTagged ?: return null
        return t.model.takeIf { it.workspaceId == s.workspaceId && t.dataset == s.dataset }
    }

    /**
     * Whether a deck named [name] under [parentId] (null: the top level) would share its name with a sibling other than
     * [ignoreDeckId] (decision 1.7, B2.5a). A warning only: such a deck is still created, renamed or moved as asked.
     */
    suspend fun siblingNameTaken(parentId: Long?, name: String, ignoreDeckId: Long? = null): Boolean {
        val m = shownModel() ?: return false
        return withContext(Dispatchers.Default) { DeckSiblingNames.isTaken(m.forest(), m.workspaceId, parentId, name, ignoreDeckId) }
    }

    /**
     * Once the snapshot shows [parentId] with sub-decks (a deck was just created or moved under it), expands it and every
     * deck above it in the shared expansion state, so the new or moved deck is visible where it went (beyond the inline
     * limit, behind its drill-in mark). Waits for that snapshot, so the expansion is not pruned by an older one in which
     * [parentId] had no sub-decks yet.
     */
    private fun expandWhenShown(parentId: Long) {
        viewModelScope.launch {
            val m = withTimeoutOrNull(5_000) { model.first { parentId in it && it.forest().childrenOf(parentId).isNotEmpty() } } ?: return@launch
            val s = state.value as? DecksUiState.Ready ?: return@launch
            if (s.workspaceId != m.workspaceId) return@launch
            val path = m.forest().pathOf(parentId)
            if (s.expanded.containsAll(path)) return@launch
            expansions.update(s.workspaceId, s.epoch, s.expanded) { it + path }
        }
    }

    /**
     * Creates a deck: top-level, or under [parentId], **at any depth** (B2.5b, R1); it inherits the active workspace. The
     * parent is checked inside the write transaction (it exists, in the same workspace); a parent that vanished, or a
     * workspace switched meanwhile, creates nothing. A new sub-deck's parent is then expanded, so it can be seen.
     */
    fun createDeck(name: String, description: String, parentId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch(dataSession) {
            try {
                deckRepository.createDeck(name, description, settings.currentActivePairId(), parentId)
                parentId?.let { expandWhenShown(it) }
            } catch (_: InvalidDeckParentException) {
                // The parent was deleted (or the workspace switched) while the dialog was open: nothing was created.
                _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
            }
        }
    }

    fun updateDeck(id: Long, name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch(dataSession) {
            deckRepository.getDeck(id)?.let {
                deckRepository.updateDeck(it.copy(name = name.trim(), description = description.trim()))
            }
        }
    }

    // --------------------------------------------------------------------------------- the picker (B2.5b)

    private val _picker = MutableStateFlow<DeckPickerUi?>(null)

    /** The destination picker to show, or null. */
    val picker: StateFlow<DeckPickerUi?> = _picker.asStateFlow()

    /** Move to… tapped on a deck: the picker of every valid new parent, the top level included (B2.5b, R2). */
    fun requestMove(deckId: Long) = openPicker(PickerPurpose.MOVE, deckId)

    /** The delete dialog's "Move them to another deck…" for the sub-decks (R3). */
    fun pickChildDestination() {
        (_deletion.value as? DeckDeletionUi.Choose)?.let { openPicker(PickerPurpose.CHILDREN, it.choices.deckId) }
    }

    /** The delete dialog's "Move them to another deck…" for the deck's own cards (decision 1.3). */
    fun pickCardDestination() {
        (_deletion.value as? DeckDeletionUi.Choose)?.let { openPicker(PickerPurpose.CARDS, it.choices.deckId) }
    }

    private fun openPicker(purpose: PickerPurpose, deckId: Long) {
        viewModelScope.launch(Dispatchers.Default) {
            val m = shownModel() ?: return@launch
            val forest = m.forest()
            val record = forest.record(deckId) ?: return@launch
            val ws = m.workspaceId
            val parent = forest.parentOf(deckId)
            val candidates = when (purpose) {
                // Moving under the current parent changes nothing: it is shown as the current place, not offered.
                PickerPurpose.MOVE -> DeckDestinations.outsideSubtree(forest, ws, deckId).filter { it != parent }
                PickerPurpose.CHILDREN -> DeckDestinations.outsideSubtree(forest, ws, deckId)
                PickerPurpose.CARDS -> DeckDestinations.allExcept(forest, ws, deckId)
                PickerPurpose.PLACE -> return@launch // opened by pickReorganizePlace()
            }
            _picker.value = DeckPickerUi(
                purpose, deckId, record.name, DeckSearchIndex.build(forest, ws), candidates.toLongArray(),
                allowTopLevel = purpose == PickerPurpose.MOVE && parent != null,
                currentParentId = parent.takeIf { purpose == PickerPurpose.MOVE }
            )
        }
    }

    fun dismissPicker() {
        _picker.value = null
    }

    /** A destination was picked. */
    fun pick(choice: DeckPick) {
        val p = _picker.value ?: return
        _picker.value = null
        val target = (choice as? DeckPick.Deck)?.deckId
        when (p.purpose) {
            PickerPurpose.MOVE -> previewMove(p.deckId, p.deckName, target)
            PickerPurpose.CHILDREN -> target?.let { chooseChildren(ChildChoice.ToDeck(it, p.index.fullPath(it))) }
            PickerPurpose.CARDS -> target?.let { chooseCards(CardChoice.MoveTo(it, p.index.fullPath(it))) }
            PickerPurpose.PLACE -> setReorganizePlace(target)
        }
    }

    // ---------------------------------------------------------------------------------------- moves (B2.5b, R2)

    private val _move = MutableStateFlow<DeckMoveUi?>(null)

    /** The move preview to confirm, or null. */
    val move: StateFlow<DeckMoveUi?> = _move.asStateFlow()

    private fun previewMove(deckId: Long, name: String, target: Long?) {
        viewModelScope.launch(dataSession) {
            when (val plan = operations.previewMove(deckId, target)) {
                is MovePlan.Ready -> {
                    val m = shownModel()
                    val path = if (target == null) null else m?.forest()?.pathNamesOf(target).orEmpty()
                    val taken = m != null && DeckSiblingNames.isTaken(m.forest(), m.workspaceId, target, name, deckId)
                    _move.value = DeckMoveUi(name, plan.preview, path, taken)
                }
                MovePlan.Unchanged -> _messages.tryEmit(UiText.of(R.string.deck_move_unchanged, name))
                is MovePlan.Refused -> _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
            }
        }
    }

    fun dismissMove() {
        _move.value = null
    }

    /**
     * Carries out the confirmed move: exactly its preview, or nothing (if the decks changed since, the user is told to
     * look again). The deck keeps its id, its whole subtree, every card, schedule, review and preference.
     */
    fun confirmMove(confirmed: DeckMoveUi) {
        _move.value = null
        viewModelScope.launch(dataSession) {
            when (operations.move(confirmed.preview)) {
                MoveOutcome.Moved -> {
                    confirmed.preview.toParentId?.let { expandWhenShown(it) }
                    _messages.tryEmit(UiText.of(R.string.deck_moved, confirmed.name))
                }
                is MoveOutcome.Stale -> _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
            }
        }
    }

    // ------------------------------------------------------------------------------------ deletion (B2.5b, R3)

    private val _deletion = MutableStateFlow<DeckDeletionUi?>(null)

    /** The delete dialog to show, or null. */
    val deletion: StateFlow<DeckDeletionUi?> = _deletion.asStateFlow()

    /** Where a focused view goes after the user deleted its own deck (instead of being rejected as stale). */
    data class FocusExit(val parentId: Long?, val workspaceId: Long, val epoch: Long)

    /** Set just before the focused deck itself is deleted (B2.5b); cleared again if the deletion did not happen. */
    @Volatile
    var exitAfterOwnDeletion: FocusExit? = null
        private set

    /**
     * Delete tapped on a deck, at any depth (B2.5b). A deck without sub-decks gets its precise preview ("… and its N
     * cards will be permanently deleted"), as before. A deck with sub-decks gets the explicit choices of R3: delete
     * everything; or keep the sub-decks, each with its whole subtree, under its parent, at the top level or under another
     * deck, with a separate choice for its own cards. Nothing is chosen in advance, and every count is shown first.
     */
    fun requestDelete(deckId: Long) {
        viewModelScope.launch(dataSession) {
            val m = shownModel() ?: return@launch
            val forest = m.forest()
            val record = forest.record(deckId) ?: return@launch
            val all = operations.previewSubtreeDeletion(deckId)
            if (all is DeletionPlan.Refused && all.reason == DeletionPlan.Reason.UNKNOWN_DECK) {
                _deletion.value = null
                return@launch
            }
            val keep = operations.previewDeletionKeepingDescendants(deckId, ChildDestination.DeletedDecksParent, DirectCards.NoneExpected)
            // Keeping is possible unless older data refuses it; a missing choice for the own cards is asked, not refused.
            val keepAvailable = keep is DeletionPlan.Ready ||
                (keep is DeletionPlan.Refused && keep.reason == DeletionPlan.Reason.DIRECT_CARDS_NEED_A_CHOICE)
            // The counts: from the whole-subtree preview, or (if older data refuses it) from a keeping one.
            val counts = (all as? DeletionPlan.Ready)?.preview
                ?: (keep as? DeletionPlan.Ready)?.preview
                ?: (operations.previewDeletionKeepingDescendants(deckId, ChildDestination.DeletedDecksParent, DirectCards.Delete) as? DeletionPlan.Ready)?.preview
            if (counts == null || (all !is DeletionPlan.Ready && !keepAvailable)) {
                _deletion.value = DeckDeletionUi.Blocked(record.name, DeletionBlock.OldLinks)
                return@launch
            }
            if (counts.descendantDeckCount == 0) {
                _deletion.value = if (all is DeletionPlan.Ready) DeckDeletionUi.ConfirmDeck(record.name, all.preview)
                else DeckDeletionUi.Blocked(record.name, DeletionBlock.OldLinks)
                return@launch
            }
            _deletion.value = DeckDeletionUi.Choose(
                DeletionChoices(
                    deckId = deckId,
                    name = record.name,
                    parentName = forest.parentOf(deckId)?.let { forest.record(it)?.name },
                    subDeckCount = counts.descendantDeckCount,
                    subDeckCardCount = counts.descendantCardCount,
                    childCount = forest.childrenOf(deckId).size,
                    ownCardCount = counts.directCardCount,
                    deleteAllAvailable = all is DeletionPlan.Ready,
                    keepAvailable = keepAvailable
                )
            )
        }
    }

    /** A choice for the sub-decks of the deck being deleted ([ChildChoice.ToDeck] comes from the picker). */
    fun chooseChildren(choice: ChildChoice) = updateChoices { it.copy(children = choice) }

    /** A choice for the own cards of the deck being deleted ([CardChoice.MoveTo] comes from the picker). */
    fun chooseCards(choice: CardChoice) = updateChoices { it.copy(cards = choice) }

    /** Counts the choice updates, so a preview computed for earlier choices is never shown for later ones. */
    @Volatile
    private var choiceRequest = 0

    private fun updateChoices(change: (DeletionChoices) -> DeletionChoices) {
        val current = (_deletion.value as? DeckDeletionUi.Choose)?.choices ?: return
        val next = change(current).copy(preview = null, problem = null, nameConflicts = emptyList())
        _deletion.value = DeckDeletionUi.Choose(next)
        val request = ++choiceRequest
        if (!next.complete) return
        viewModelScope.launch(dataSession) {
            val (plan, conflicts) = planFor(next)
            val shown = (_deletion.value as? DeckDeletionUi.Choose)?.choices
            if (request != choiceRequest || shown == null || shown.deckId != next.deckId) return@launch
            _deletion.value = DeckDeletionUi.Choose(
                when (plan) {
                    is DeletionPlan.Ready -> shown.copy(preview = plan.preview, nameConflicts = conflicts)
                    is DeletionPlan.Refused -> shown.copy(
                        problem = when (plan.reason) {
                            DeletionPlan.Reason.INVALID_CHILD_DESTINATION -> ChoiceProblem.CHILD_DESTINATION
                            DeletionPlan.Reason.INVALID_DESTINATION -> ChoiceProblem.CARD_DESTINATION
                            else -> ChoiceProblem.CHANGED
                        }
                    )
                }
            )
        }
    }

    /** The precise plan for [c]'s choices, and the kept sub-decks whose names their new siblings already use. */
    private suspend fun planFor(c: DeletionChoices): Pair<DeletionPlan, List<String>> {
        val children = when (val ch = c.children) {
            null, ChildChoice.DeleteAll -> return operations.previewSubtreeDeletion(c.deckId) to emptyList()
            ChildChoice.ToParent -> ChildDestination.DeletedDecksParent
            ChildChoice.ToTopLevel -> ChildDestination.TopLevel
            is ChildChoice.ToDeck -> ChildDestination.Deck(ch.deckId)
        }
        val cards = when (val cc = c.cards) {
            null -> DirectCards.NoneExpected
            is CardChoice.MoveTo -> DirectCards.MoveTo(cc.deckId)
            CardChoice.Delete -> DirectCards.Delete
        }
        val plan = operations.previewDeletionKeepingDescendants(c.deckId, children, cards)
        val conflicts = (plan as? DeletionPlan.Ready)?.preview?.let { p ->
            shownModel()?.let { m ->
                DeckSiblingNames.conflicts(
                    m.forest(), m.workspaceId, p.reparented.firstOrNull()?.toParentId, p.reparented.map { it.deckId }, leavingId = c.deckId
                )
            }
        }.orEmpty()
        return plan to conflicts
    }

    fun dismissDeletion() {
        ++choiceRequest
        _deletion.value = null
    }

    /**
     * Carries out the confirmed [preview] — exactly, or not at all: if the decks, cards or links changed since the dialog
     * opened, nothing is deleted and the user is told to look again. When a focused view deletes its own deck, it then
     * returns to that deck's parent (or the list) instead of reporting its route as no longer available.
     */
    fun confirmDeletion(preview: DeckDeletionPreview) {
        dismissDeletion()
        val own = focus?.takeIf { it.deckId == preview.deckId }
        if (own != null) {
            val parent = (state.value as? DecksUiState.Ready)?.focus?.parentId
            exitAfterOwnDeletion = FocusExit(parent, own.workspaceId, own.epoch)
        }
        viewModelScope.launch(dataSession) {
            var outcome: DeletionOutcome? = null
            try {
                outcome = operations.delete(preview)
            } finally {
                // Not deleted (changed meanwhile, or refused after a restore): the view must not leave as if it had been.
                if (outcome != DeletionOutcome.Done) exitAfterOwnDeletion = null
            }
            if (outcome is DeletionOutcome.Stale) _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
        }
    }

    // -------------------------------------------------------------------- Merge and Group Decks (M2, B2.7, row 13)

    private val _reorganize = MutableStateFlow<ReorganizeUi?>(null)

    /** The Merge or Group flow, or null when it is closed. */
    val reorganize: StateFlow<ReorganizeUi?> = _reorganize.asStateFlow()

    /** What the flow shows: its state, the selection rows and the selection bar, from the current snapshot's model. */
    data class ReorganizeView(val ui: ReorganizeUi, val rows: List<SelectRowUi>, val summary: SelectSummary)

    /** The selection search's index, built once per model (B2.4d's index; searched off the main thread). */
    @Volatile
    private var reorganizeIndex: Pair<DeckTreeModel, DeckSearchIndex>? = null

    val reorganizeView: StateFlow<ReorganizeView?> =
        combine(_reorganize, taggedModel, _fontClass, settledNow) { ui, t, font, settled ->
            if (ui == null) return@combine null
            // Stale-screen protection: the flow belongs to the workspace and dataset it was opened in. A restore (or its
            // Undo) or a workspace switch closes it; nothing it shows is acted on afterwards.
            if (settled != null && settled.epoch != ui.epoch) {
                closeStaleReorganize(ui)
                return@combine null
            }
            val m = t.model
            if (m.workspaceId != ui.workspaceId) return@combine null
            val matches = ui.query.takeIf { it.isNotBlank() }?.let { q ->
                val index = reorganizeIndex?.takeIf { it.first === m }?.second
                    ?: DeckSearchIndex.build(m.forest(), m.workspaceId).also { reorganizeIndex = m to it }
                index.search(q).ids().toList()
            }
            ReorganizeView(ui, ReorganizeFlow.rows(ui, m, font, matches), ReorganizeFlow.summary(ui, m))
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun closeStaleReorganize(ui: ReorganizeUi) {
        if (ui.step != ReorganizeStep.RUNNING && _reorganize.compareAndSet(ui, null)) {
            _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
        }
    }

    /** The newest model, if it is the flow's workspace's. */
    private fun reorganizeModel(ui: ReorganizeUi): DeckTreeModel? =
        latestTagged?.model?.takeIf { it.workspaceId == ui.workspaceId }

    private fun updateReorganize(block: (ReorganizeUi, DeckTreeModel) -> ReorganizeUi) {
        val ui = _reorganize.value ?: return
        val m = reorganizeModel(ui) ?: return
        _reorganize.update { current -> if (current === ui) block(ui, m) else current }
    }

    /**
     * Opens Merge or Group (M2): from the Decks list's More, or from a deck ([fromDeckId]: a row's or a focused view's
     * More, a search result's More), which is then selected once the operation is chosen. Only from a state of the
     * current dataset (the caller checks [canOpenDeck] or [canOpenSearchResult]).
     */
    fun openReorganize(fromDeckId: Long? = null) {
        val s = state.value as? DecksUiState.Ready ?: return
        if (reorganizer == null || !canOpenDeck(s)) return
        val m = latestTagged?.model?.takeIf { it.workspaceId == s.workspaceId } ?: return
        _reorganize.value = ReorganizeFlow.open(s.workspaceId, s.epoch, fromDeckId?.takeIf { it in m })
    }

    fun closeReorganize() {
        _reorganize.update { if (it?.step == ReorganizeStep.RUNNING) it else null }
    }

    fun chooseReorganizeKind(kind: ReorganizationKind) = updateReorganize { ui, m -> ReorganizeFlow.chooseKind(ui, kind, m) }

    fun toggleReorganizeSelection(deckId: Long) = updateReorganize { ui, m -> ReorganizeFlow.toggle(ui, deckId, m) }

    fun setReorganizeScope(deckId: Long, scope: DeckScope) = updateReorganize { ui, m -> ReorganizeFlow.setScope(ui, deckId, scope, m) }

    fun toggleReorganizeExpanded(deckId: Long) = updateReorganize { ui, _ ->
        ui.copy(expanded = if (deckId in ui.expanded) ui.expanded - deckId else ui.expanded + deckId)
    }

    fun setReorganizeQuery(query: String) = updateReorganize { ui, _ -> ui.copy(query = query) }

    fun setReorganizeName(name: String) = updateReorganize { ui, m ->
        ui.copy(name = name, nameTaken = DeckSiblingNames.isTaken(m.forest(), m.workspaceId, ui.parentId, name.trim(), null), refusal = null)
    }

    fun setReorganizeDeleteEmptied(delete: Boolean) = updateReorganize { ui, _ -> ui.copy(deleteEmptied = delete, refusal = null) }

    fun setReorganizeDailyReview(include: Boolean) = updateReorganize { ui, _ -> ui.copy(includeInDailyReview = include) }

    fun setReorganizeRecoveryBackup(backup: Boolean) = updateReorganize { ui, _ -> ui.copy(recoveryBackup = backup) }

    /** "At the top level": the new deck has no parent. */
    fun reorganizeAtTopLevel() = setReorganizePlace(null)

    private fun setReorganizePlace(parentId: Long?) = updateReorganize { ui, m ->
        ui.copy(
            parentId = parentId,
            parentPath = parentId?.let { m.forest().pathNamesOf(it) },
            nameTaken = DeckSiblingNames.isTaken(m.forest(), m.workspaceId, parentId, ui.name.trim(), null),
            refusal = null
        )
    }

    /** Next: the operation, then the decks, then the form (whose Next is the preview). */
    fun reorganizeNext() {
        val ui = _reorganize.value ?: return
        when (ui.step) {
            ReorganizeStep.OPERATION -> if (ui.kind != null) updateReorganize { u, _ -> u.copy(step = ReorganizeStep.SELECT) }
            ReorganizeStep.SELECT -> updateReorganize { u, m ->
                if (ReorganizeFlow.summary(u, m).canProceed) u.copy(step = ReorganizeStep.FORM, query = "") else u
            }
            ReorganizeStep.FORM -> requestReorganizePreview()
            ReorganizeStep.PREVIEW, ReorganizeStep.RUNNING -> Unit
        }
    }

    /** Back: one step back; from the first step, the flow closes. Nothing goes back while the operation runs. */
    fun reorganizeBack() {
        _reorganize.update { ui ->
            when (ui?.step) {
                null, ReorganizeStep.OPERATION -> null
                ReorganizeStep.SELECT -> ui.copy(step = ReorganizeStep.OPERATION)
                ReorganizeStep.FORM -> ui.copy(step = ReorganizeStep.SELECT)
                ReorganizeStep.PREVIEW -> ui.copy(step = ReorganizeStep.FORM, preview = null, previewChanged = false)
                ReorganizeStep.RUNNING -> ui
            }
        }
    }

    /** "Inside…": the place picker, without the decks the operation may not place the new deck in (§2.4). */
    fun pickReorganizePlace() {
        val ui = _reorganize.value ?: return
        val r = reorganizer ?: return
        viewModelScope.launch(dataSession) {
            val m = reorganizeModel(ui) ?: return@launch
            // A merge that deletes emptied decks: not inside one of them (the planner refuses that as well).
            val deleted = if (ui.isMerge && ui.deleteEmptied == true) {
                (r.preview(ReorganizeFlow.request(ui).copy(name = ui.name.ifBlank { "-" }, parentId = null)) as? ReorganizationPlan.Ready)
                    ?.preview?.deletedDecks?.map { it.id }?.toSet().orEmpty()
            } else emptySet()
            val candidates = withContext(Dispatchers.Default) { ReorganizeFlow.placeCandidates(ui, m, deleted) }
            _picker.value = DeckPickerUi(
                PickerPurpose.PLACE, -1L, ui.name, DeckSearchIndex.build(m.forest(), m.workspaceId), candidates.toLongArray(),
                allowTopLevel = ui.parentId != null,
                currentParentId = null
            )
        }
    }

    /** The preview: planned from the stored rows and the exclusions as they are now, as one snapshot. */
    private fun requestReorganizePreview() {
        val ui = _reorganize.value ?: return
        val r = reorganizer ?: return
        if (ui.step != ReorganizeStep.FORM || !ReorganizeFlow.formComplete(ui)) return
        viewModelScope.launch(dataSession) {
            val plan = r.preview(ReorganizeFlow.request(ui))
            _reorganize.update { current ->
                if (current !== ui) current
                else when (plan) {
                    is ReorganizationPlan.Ready -> current.copy(step = ReorganizeStep.PREVIEW, preview = plan.preview, previewChanged = false, refusal = null)
                    is ReorganizationPlan.Refused -> current.copy(refusal = plan.reason)
                }
            }
        }
    }

    /**
     * Carries out the confirmed preview — exactly, or nothing (M2). Stale: the fresh preview is shown instead, saying the
     * decks changed. Done: the flow closes, the new deck is shown (its place expanded), and the result message offers
     * Undo when a recovery backup was made.
     */
    fun confirmReorganize() {
        val ui = _reorganize.value ?: return
        val preview = ui.preview ?: return
        val r = reorganizer ?: return
        if (ui.step != ReorganizeStep.PREVIEW) return
        val running = ui.copy(step = ReorganizeStep.RUNNING)
        if (!_reorganize.compareAndSet(ui, running)) return
        viewModelScope.launch(dataSession) {
            val result = try {
                r.reorganize(preview, ui.recoveryBackup)
            } catch (e: CancellationException) {
                throw e
            } catch (e: StaleDatasetException) {
                _reorganize.value = null
                _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
                return@launch
            } catch (e: Exception) {
                _reorganize.compareAndSet(running, ui)
                _messages.tryEmit(UiText.of(R.string.reorganize_failed))
                return@launch
            }
            when (val outcome = result.outcome) {
                is ReorganizationOutcome.Done -> {
                    _reorganize.value = null
                    if (preview.kind == ReorganizationKind.GROUP) expandWhenShown(outcome.newDeckId)
                    else preview.parentId?.let { expandWhenShown(it) }
                    // The name isolated for the sentence's direction (a Latin name in a Persian message, and the reverse).
                    val name = androidx.core.text.BidiFormatter.getInstance().unicodeWrap(preview.name)
                    val done = if (preview.kind == ReorganizationKind.MERGE) {
                        UiText.plural(R.plurals.reorganize_merged, preview.movedCardIds.size, preview.movedCardIds.size, name)
                    } else {
                        UiText.plural(R.plurals.reorganize_grouped, preview.movingDecks.size, preview.movingDecks.size, name)
                    }
                    val text = if (result.dailyReviewApplied) done else UiText.join(listOf(done, UiText.of(R.string.reorganize_daily_review_not_saved)))
                    val backup = outcome.recoveryBackup
                    if (backup != null) _undoOffers.tryEmit(UndoOffer(text, backup, System.currentTimeMillis())) else _messages.tryEmit(text)
                }
                is ReorganizationOutcome.Stale -> _reorganize.update { current ->
                    if (current !== running) current
                    else when (val now = outcome.now) {
                        is ReorganizationPlan.Ready -> running.copy(step = ReorganizeStep.PREVIEW, preview = now.preview, previewChanged = true)
                        is ReorganizationPlan.Refused -> running.copy(step = ReorganizeStep.FORM, preview = null, refusal = now.reason)
                    }
                }
                is ReorganizationOutcome.RecoveryBackupFailed -> {
                    _reorganize.compareAndSet(running, ui)
                    _messages.tryEmit(UiText.join(listOf(UiText.of(R.string.transfer_recovery_failed), TransferText.recoveryReason(outcome.reason))))
                }
                ReorganizationOutcome.Busy -> {
                    _reorganize.compareAndSet(running, ui)
                    _messages.tryEmit(UiText.of(R.string.data_operation_busy))
                }
            }
        }
    }

    // ------------------------------------------------------------------------- Undo (M2: the recovery-restore path)

    /** The recovery restore behind Undo, with its confirmation and stages (the Backup & Restore screen's). */
    val dataOperations = DataOperationRunner(viewModelScope)

    private val _undoOffers = MutableSharedFlow<UndoOffer>(extraBufferCapacity = 1)

    /** A result message with Undo: after a merge or group that made a recovery backup (or an Undo that made one). */
    val undoOffers: Flow<UndoOffer> = merge(_undoOffers, dataOperations.undoOffers)

    /** Undo: asks first, with what else is replaced (every change since, not only this one: R-5). */
    fun requestUndo(offer: UndoOffer) {
        val r = recovery ?: return
        viewModelScope.launch {
            dataOperations.show(DataOperationUi.ConfirmRecovery(offer.backup, undo = true, reviewsSince = r.reviewsSince(offer.finishedAt)))
        }
    }

    fun setUndoSafetyBackup(backup: Boolean) =
        dataOperations.update { (it as? DataOperationUi.ConfirmRecovery)?.copy(safetyBackup = backup) ?: it }

    fun confirmUndo() {
        val confirm = dataOperations.ui.value as? DataOperationUi.ConfirmRecovery ?: return
        val r = recovery ?: return
        val safety = if (confirm.safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP
        dataOperations.run { progress -> r.restore(confirm.backup, safety, progress) }
    }

    fun cancelDataOperation() = dataOperations.cancel()

    fun dismissDataOperation() = dataOperations.dismiss()

    companion object {
        /** The focused view's ViewModel (B2.4c): the route's arguments come from its saved state, kept across process death. */
        val FocusFactory = viewModelFactory {
            initializer {
                val args = createSavedStateHandle()
                DecksViewModel(
                    appContainer.deckRepository,
                    appContainer.settingsRepository,
                    appContainer.bundleRepository,
                    appContainer.deckOperations,
                    appContainer.languagePairRepository,
                    appContainer.dailyReviewEligibility,
                    writerScope = appContainer.applicationScope,
                    expansionSession = appContainer.deckExpansionSession,
                    focus = DeckFocusRoute(
                        deckId = args.get<Long>(com.rahmanilab.yamora.ui.navigation.Routes.ARG_DECK_ID) ?: -1L,
                        workspaceId = args.get<Long>(com.rahmanilab.yamora.ui.navigation.Routes.ARG_WORKSPACE_ID) ?: -1L,
                        epoch = args.get<Long>(com.rahmanilab.yamora.ui.navigation.Routes.ARG_EPOCH) ?: -1L
                    ),
                    reorganizer = appContainer.deckReorganizer,
                    recovery = appContainer.recoveryBackupRepository
                )
            }
        }

        val Factory = viewModelFactory {
            initializer {
                val saved = createSavedStateHandle()
                DecksViewModel(
                    appContainer.deckRepository,
                    appContainer.settingsRepository,
                    appContainer.bundleRepository,
                    appContainer.deckOperations,
                    appContainer.languagePairRepository,
                    appContainer.dailyReviewEligibility,
                    writerScope = appContainer.applicationScope,
                    expansionSession = appContainer.deckExpansionSession,
                    savedState = saved,
                    reorganizer = appContainer.deckReorganizer,
                    recovery = appContainer.recoveryBackupRepository
                )
            }
        }

        private const val KEY_QUERY = "decks.search.query"
        private const val KEY_PAGES = "decks.search.pages"
        private const val KEY_WS = "decks.search.workspace"
        private const val KEY_EPOCH = "decks.search.epoch"
    }
}
