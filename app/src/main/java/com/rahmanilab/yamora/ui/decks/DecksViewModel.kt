package com.rahmanilab.yamora.ui.decks

import androidx.lifecycle.ViewModel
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
    private val focus: DeckFocusRoute? = null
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

    /** One `observeDeckStats` emission of one workspace: every deck's own counts (B2.2b). */
    private data class Snapshot(val workspaceId: Long, val stats: List<DeckStats>)

    private val ticks: Flow<Long> = flow {
        while (true) {
            emit(clock())
            delay(tickMillis)
        }
    }

    /**
     * The active workspace's decks. Re-queried on every [ticks] tick as well as on every data change, so cards that
     * fall due while the screen stays open are counted as due (the same clock as Home's daily-review figures).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val snapshot: StateFlow<Snapshot?> =
        settings.activePairId.flatMapLatest { pairId ->
            ticks.flatMapLatest { now -> deckRepository.observeDeckStats(pairId, now) }
                .distinctUntilChanged()
                .map { Snapshot(pairId, it) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * The B2.2 grouping (a top-level deck and its direct sub-decks), kept for the deletion safeguards, which are
     * unchanged in B2.4b (deep deletion stays blocked until B2.5b, O-1). The screen itself shows [state].
     */
    val groups: StateFlow<List<DeckGroup>> =
        snapshot.filterNotNull()
            .map { buildGroups(it.stats) }
            .flowOn(Dispatchers.Default) // the hierarchy is built off the main thread
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The presentation model of one snapshot (B2.4a): forest, subtree counts and exclusion marks, built once. */
    private val model: Flow<DeckTreeModel> =
        combine(snapshot.filterNotNull(), settings.excludedDeckIds) { s, excluded ->
            DeckTreeModel.build(s.stats, s.workspaceId, excluded)
        }.flowOn(Dispatchers.Default)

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

    // ------------------------------------------------------------------------------------------------- screen state

    private var workspacesPruned = false

    /**
     * The screen (B2.4b). [DecksUiState.Loading] until the snapshot, the expansion state and the workspace all belong to
     * the active workspace, so nothing of a previous workspace is ever shown with another's.
     */
    private class Inputs(
        val model: DeckTreeModel, val ws: Long, val epoch: Long, val ids: Set<Long>, val font: FontClass,
        val workspace: Workspace, val daily: Daily
    )

    /** Once a focused view's route is rejected, it stays rejected (§6.3). */
    @Volatile
    private var rejected = false

    val state: StateFlow<DecksUiState> =
        combine(
            combine(model, expansion, _fontClass, workspace, daily) { m, (ws, epoch, ids), font, w, d -> Inputs(m, ws, epoch, ids, font, w, d) },
            settings.settledDatasetEpoch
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
                ).also { ready ->
                    // Pruned on load (§6): decks deleted since, or without sub-decks now, drop out of the stored state.
                    if (ready.expanded.size != i.ids.size) expansions.update(i.ws, i.epoch, i.ids) { i.model.prune(it) }
                }
            }
        }.flowOn(Dispatchers.Default)
            .onStart { pruneWorkspacesOnce() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DecksUiState.Loading)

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
                DecksViewModel(
                    appContainer.deckRepository,
                    appContainer.settingsRepository,
                    appContainer.bundleRepository,
                    appContainer.deckOperations,
                    appContainer.languagePairRepository,
                    appContainer.dailyReviewEligibility,
                    writerScope = appContainer.applicationScope,
                    expansionSession = appContainer.deckExpansionSession
                )
            }
        }
    }
}
