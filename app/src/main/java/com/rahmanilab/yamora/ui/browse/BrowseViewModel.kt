package com.rahmanilab.yamora.ui.browse

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BrowseFilter(@StringRes val labelRes: Int) {
    ALL(R.string.browse_filter_all),
    NEW(R.string.browse_filter_new),
    LEARNING(R.string.browse_filter_learning),
    DUE(R.string.browse_filter_due),
    DIFFICULT(R.string.browse_filter_difficult)
}

data class BrowseUiState(
    val cards: List<CardWithDetails> = emptyList(),
    val decks: List<DeckEntity> = emptyList(),
    val tags: List<String> = emptyList(),
    val query: String = "",
    val deckFilter: Long? = null,
    val tagFilter: String? = null,
    val stateFilter: BrowseFilter = BrowseFilter.ALL,
    val loading: Boolean = true
)

class BrowseViewModel(
    private val cardRepository: CardRepository,
    private val deckRepository: DeckRepository,
    private val settings: SettingsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private val query = MutableStateFlow("")
    private val deckFilter = MutableStateFlow(savedStateHandle.get<Long>(Routes.ARG_DECK_ID)?.takeIf { it > 0 })
    private val tagFilter = MutableStateFlow<String?>(null)
    private val stateFilter = MutableStateFlow(BrowseFilter.ALL)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val sourceCards = query
        .debounce(200)
        .flatMapLatest { q ->
            if (q.isBlank()) cardRepository.observeAll() else cardRepository.search(q)
        }

    private val filteredCards = combine(
        sourceCards, deckFilter, tagFilter, stateFilter
    ) { cards, deck, tag, filter ->
        val now = System.currentTimeMillis()
        cards.filter { card ->
            (deck == null || card.card.deckId == deck) &&
                (tag == null || card.tags.any { it.name.equals(tag, ignoreCase = true) }) &&
                matchesState(card, filter, now)
        }
    }

    // Decks belonging to the active language pair, so browsing stays inside the workspace.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val pairDecks = settings.activePairId.flatMapLatest { pairId ->
        deckRepository.observeDecksForPair(pairId)
    }

    val uiState: StateFlow<BrowseUiState> = combine(
        filteredCards,
        pairDecks,
        cardRepository.observeTags()
    ) { cards, decks, tags ->
        val deckIds = decks.map { it.id }.toSet()
        BrowseUiState(
            cards = cards.filter { it.card.deckId in deckIds },
            decks = decks,
            tags = tags.map { it.name },
            query = query.value,
            deckFilter = deckFilter.value,
            tagFilter = tagFilter.value,
            stateFilter = stateFilter.value,
            loading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowseUiState())

    private fun matchesState(card: CardWithDetails, filter: BrowseFilter, now: Long): Boolean {
        val schedule = card.schedule
        return when (filter) {
            BrowseFilter.ALL -> true
            BrowseFilter.NEW -> schedule?.state == "NEW"
            BrowseFilter.LEARNING -> schedule?.state == "LEARNING" || schedule?.state == "RELEARNING"
            BrowseFilter.DUE -> schedule != null && schedule.state != "NEW" && schedule.dueAt <= now
            BrowseFilter.DIFFICULT -> (schedule?.lapses ?: 0) >= 2
        }
    }

    /** Current search text, used to seed the screen's local text-field state. */
    val currentQuery: String get() = query.value

    fun setQuery(value: String) { query.value = value }
    fun setDeckFilter(value: Long?) { deckFilter.value = value }
    fun setTagFilter(value: String?) { tagFilter.value = value }
    fun setStateFilter(value: BrowseFilter) { stateFilter.value = value }

    fun deleteCard(card: CardWithDetails) {
        viewModelScope.launch(dataSession) { cardRepository.deleteCard(card.card) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                BrowseViewModel(
                    appContainer.cardRepository,
                    appContainer.deckRepository,
                    appContainer.settingsRepository,
                    createSavedStateHandle()
                )
            }
        }
    }
}
