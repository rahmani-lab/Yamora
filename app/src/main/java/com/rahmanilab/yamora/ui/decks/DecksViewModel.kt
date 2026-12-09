package com.rahmanilab.yamora.ui.decks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

/**
 * A top-level deck ("book") together with its lessons (sub-decks). A [DeckStats] holds a deck's **own** cards only;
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
    private val operations: DeckOperations
) : ViewModel() {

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

    @OptIn(ExperimentalCoroutinesApi::class)
    val groups: StateFlow<List<DeckGroup>> =
        settings.activePairId.flatMapLatest { pairId -> deckRepository.observeDeckStats(pairId) }
            .map { flat -> buildGroups(flat) }
            .flowOn(Dispatchers.Default) // the hierarchy is built off the main thread
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The screen's rows are unchanged (top-level decks and their direct sub-decks; deeper levels arrive with B2.4), but
     * every count is now the deck's whole subtree, computed from the same query's rows (one snapshot).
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
        val Factory = viewModelFactory {
            initializer {
                DecksViewModel(
                    appContainer.deckRepository,
                    appContainer.settingsRepository,
                    appContainer.bundleRepository,
                    appContainer.deckOperations
                )
            }
        }
    }
}
