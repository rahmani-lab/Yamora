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

/** Why a delete offered by today's Decks screen is not available for a deck (B2.2c). */
sealed interface DeletionBlock {
    /** The deck holds sub-decks this screen cannot show: deleting it here would remove more than the user can see. */
    data object HiddenSubDecks : DeletionBlock

    /** Stored links from older data point into what would be deleted (another workspace, part of a loop): B2.3. */
    data object OldLinks : DeletionBlock

    /** Keeping the lessons needs a choice for the deck's own [count] cards, which this screen cannot ask for yet. */
    data class OwnCards(val count: Int) : DeletionBlock
}

/**
 * The delete dialog's content, built from **precise previews** (B2.2c): each option the dialog offers carries the
 * preview its confirmation carries out — exactly, or not at all. An option the screen cannot present truthfully is
 * not offered, with the reason.
 */
sealed interface DeckDeletionUi {
    val name: String

    /** A deck without sub-decks: delete it and its [DeckDeletionPreview.deletedCardIds]. */
    data class ConfirmDeck(override val name: String, val preview: DeckDeletionPreview) : DeckDeletionUi

    /** A book and its lessons (all visible on the screen): "delete everything" and/or "keep the lessons". */
    data class ConfirmBook(
        override val name: String,
        val lessons: Int,
        val deleteAll: DeckDeletionPreview?,
        val deleteAllBlock: DeletionBlock?,
        val keepLessons: DeckDeletionPreview?,
        val keepLessonsBlock: DeletionBlock?
    ) : DeckDeletionUi

    /** Nothing can be deleted from here for now. */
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
    private val searchDebounceMillis: Long = 120L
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
     * The B2.2 grouping (a top-level deck and its direct sub-decks), kept for the deletion safeguards, which are
     * unchanged in B2.4b (deep deletion stays blocked until B2.5b, O-1). The screen itself shows [state].
     */
    val groups: StateFlow<List<DeckGroup>> =
        snapshot.filterNotNull()
            .map { buildGroups(it.stats) }
            .flowOn(Dispatchers.Default) // the hierarchy is built off the main thread
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A presentation model with the dataset its snapshot was read from (see [Snapshot.dataset]). */
    private class TaggedModel(val model: DeckTreeModel, val dataset: Long?)

    /** The presentation model of one snapshot (B2.4a): forest, subtree counts and exclusion marks, built once. */
    private val taggedModel: Flow<TaggedModel> =
        combine(snapshot.filterNotNull(), settings.excludedDeckIds) { s, excluded ->
            TaggedModel(DeckTreeModel.build(s.stats, s.workspaceId, excluded), s.dataset)
        }.flowOn(Dispatchers.Default)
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
    private data class SearchInput(val query: String, val pages: Int, val workspaceId: Long, val epoch: Long)

    private val _search = MutableStateFlow(if (focus == null) restoreSearch() else null)

    /** The text in the search field, updated synchronously; null when search is closed. */
    private val _searchText = MutableStateFlow(_search.value?.query)
    val searchText: StateFlow<String?> = _searchText.asStateFlow()

    private fun restoreSearch(): SearchInput? {
        val h = savedState ?: return null
        val q = h.get<String>(KEY_QUERY) ?: return null
        return SearchInput(q, h.get<Int>(KEY_PAGES) ?: 1, h.get<Long>(KEY_WS) ?: return null, h.get<Long>(KEY_EPOCH) ?: return null)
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
        setSearch(SearchInput("", 1, s.workspaceId, s.epoch))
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
    private class IndexFor(val model: DeckTreeModel, val index: DeckSearchIndex, val dataset: Long?)

    @Volatile
    private var latestIndex: IndexFor? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchIndex: Flow<IndexFor?> =
        _search.map { it != null }.distinctUntilChanged().flatMapLatest { open ->
            if (!open) flowOf(null)
            // A newer snapshot cancels the build of an older one (mapLatest); never on the main thread.
            else taggedModel.mapLatest { t ->
                IndexFor(t.model, DeckSearchIndex.build(t.model.forest(), t.model.workspaceId), t.dataset)
            }.flowOn(Dispatchers.Default)
        }.onEach { latestIndex = it }

    /** The query the results are computed for: debounced while typing (S-6), at once when cleared. */
    @OptIn(FlowPreview::class)
    private val settledQuery: Flow<String?> =
        _search.map { it?.query }.distinctUntilChanged().debounce { q -> if (q.isNullOrBlank()) 0L else searchDebounceMillis }

    private data class SearchStep(val input: SearchInput?, val query: String?, val index: IndexFor?, val settled: Long?)

    /** The current search, or null when closed. Outdated computations are cancelled and their results dropped. */
    private class SearchComputed(val input: SearchInput, val ui: DeckSearchUi?, val model: DeckTreeModel?)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchResults: Flow<SearchComputed?> =
        combine(_search, settledQuery, searchIndex, settledNow) { input, q, ix, settled -> SearchStep(input, q, ix, settled?.epoch) }
            .mapLatest { (input, q, ix, settled) ->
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

    /**
     * Delete tapped on a row. Top-level decks with sub-decks get the B2.2c book dialog (a deeper subtree blocks "delete
     * everything"), every other deck the single-deck dialog (a deck with sub-decks is blocked) — the B2.2c safeguards,
     * unchanged; deep deletion arrives with B2.5b (O-1).
     */
    fun requestDelete(deckId: Long) {
        val stats = snapshot.value?.stats ?: return
        val deck = stats.firstOrNull { it.id == deckId } ?: return
        val children = stats.filter { it.parentId == deckId }
        if (deck.parentId == null && children.isNotEmpty()) requestDeleteBook(DeckGroup(deck, children))
        else requestDeleteDeck(deck)
    }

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

    /** Create a top-level deck, or a lesson when [parentId] is given (it inherits the active pair). */
    fun createDeck(name: String, description: String, parentId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch(dataSession) {
            try {
                deckRepository.createDeck(name, description, settings.currentActivePairId(), parentId)
            } catch (_: InvalidDeckParentException) {
                // The book was deleted (or the workspace switched) while the dialog was open: nothing was created.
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

    private val _deletion = MutableStateFlow<DeckDeletionUi?>(null)

    /** The delete dialog to show, or null. */
    val deletion: StateFlow<DeckDeletionUi?> = _deletion.asStateFlow()

    /**
     * Delete tapped on a deck shown **without** sub-decks (a top-level deck without lessons, or a lesson). Its preview is
     * its whole subtree: if that holds any other deck, those sub-decks are not on this screen, so the delete is blocked
     * rather than silently removing more than the user can see (B2.2c). A deck without sub-decks is deleted as before.
     */
    fun requestDeleteDeck(deck: DeckStats) {
        viewModelScope.launch(dataSession) {
            _deletion.value = when (val plan = operations.previewSubtreeDeletion(deck.id)) {
                is DeletionPlan.Ready ->
                    if (plan.preview.descendantDeckCount > 0) DeckDeletionUi.Blocked(deck.name, DeletionBlock.HiddenSubDecks)
                    else DeckDeletionUi.ConfirmDeck(deck.name, plan.preview)
                is DeletionPlan.Refused ->
                    if (plan.reason == DeletionPlan.Reason.UNKNOWN_DECK) null else DeckDeletionUi.Blocked(deck.name, DeletionBlock.OldLinks)
            }
        }
    }

    /**
     * Delete tapped on a book (a top-level deck with lessons, all shown under it). "Delete everything" is offered only
     * when the whole subtree is what the screen shows (the book and its lessons); "Keep lessons" only when the book has
     * no cards of its own (their destination cannot be chosen here yet) — each with its precise preview.
     */
    fun requestDeleteBook(group: DeckGroup) {
        viewModelScope.launch(dataSession) {
            val book = group.parent
            val visible = group.children.map { it.id }.toSet() + book.id
            val all = operations.previewSubtreeDeletion(book.id)
            val keep = operations.previewDeletionKeepingDescendants(book.id, DirectCards.NoneExpected)
            if (all is DeletionPlan.Refused && all.reason == DeletionPlan.Reason.UNKNOWN_DECK) {
                _deletion.value = null
                return@launch
            }
            val allBlock = when (all) {
                is DeletionPlan.Ready -> if (all.preview.deletedDecks.all { it.id in visible }) null else DeletionBlock.HiddenSubDecks
                is DeletionPlan.Refused -> DeletionBlock.OldLinks
            }
            val keepBlock = when (keep) {
                is DeletionPlan.Ready -> null
                is DeletionPlan.Refused ->
                    if (keep.reason == DeletionPlan.Reason.DIRECT_CARDS_NEED_A_CHOICE) DeletionBlock.OwnCards(book.directCounts().total)
                    else DeletionBlock.OldLinks
            }
            _deletion.value = if (allBlock != null && keepBlock != null) {
                DeckDeletionUi.Blocked(book.name, allBlock)
            } else {
                DeckDeletionUi.ConfirmBook(
                    book.name, group.children.size,
                    deleteAll = (all as? DeletionPlan.Ready)?.preview?.takeIf { allBlock == null }, deleteAllBlock = allBlock,
                    keepLessons = (keep as? DeletionPlan.Ready)?.preview?.takeIf { keepBlock == null }, keepLessonsBlock = keepBlock
                )
            }
        }
    }

    fun dismissDeletion() {
        _deletion.value = null
    }

    /**
     * Carries out the confirmed [preview] — exactly, or not at all: if the decks, cards or links changed since the dialog
     * opened, nothing is deleted and the user is told to look again.
     */
    fun confirmDeletion(preview: DeckDeletionPreview) {
        _deletion.value = null
        viewModelScope.launch(dataSession) {
            if (operations.delete(preview) is DeletionOutcome.Stale) _messages.tryEmit(UiText.of(R.string.deck_operation_changed))
        }
    }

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
                    )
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
                    savedState = saved
                )
            }
        }

        private const val KEY_QUERY = "decks.search.query"
        private const val KEY_PAGES = "decks.search.pages"
        private const val KEY_WS = "decks.search.workspace"
        private const val KEY_EPOCH = "decks.search.epoch"
    }
}
