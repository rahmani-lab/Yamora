package com.rahmanilab.yamora.ui.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.ReadingRepository
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.DeckNode
import com.rahmanilab.yamora.ui.settings.buildDeckForest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A Reading book in the picker, with the deck tree that belongs to it. */
data class BookItem(
    val id: Long,
    val title: String,
    val chapterCount: Int,
    val selected: Boolean,
    val deckTree: List<DeckNode>
)

data class SelectiveExportUi(
    val books: List<BookItem> = emptyList(),
    val regularDecks: List<DeckNode> = emptyList(),
    val includeProgress: Boolean = false,
    val selectedBooks: Int = 0,
    val selectedDecks: Int = 0,
    val busy: Boolean = false
) {
    val canExport: Boolean get() = (selectedBooks + selectedDecks) > 0 && !busy
}

/**
 * Custom multi-select export for the active workspace: Reading books (each with its own deck tree)
 * and regular decks, plus the "include review progress" switch.
 */
class SelectiveExportViewModel(
    private val bundleRepository: BundleRepository,
    private val readingRepository: ReadingRepository,
    private val deckRepository: DeckRepository,
    private val settings: SettingsRepository
) : ViewModel() {

    private val selectedBooks = MutableStateFlow<Set<Long>>(emptySet())
    private val selectedDecks = MutableStateFlow<Set<Long>>(emptySet())
    private val includeProgress = MutableStateFlow(false)
    private val busy = MutableStateFlow(false)

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val stats = settings.activePairId.flatMapLatest { deckRepository.observeDeckStats(it) }

    private val selection = combine(selectedBooks, selectedDecks, includeProgress, busy) { b, d, p, w ->
        arrayOf<Any>(b, d, p, w)
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<SelectiveExportUi> = combine(
        stats, readingRepository.observeBooks(), selection
    ) { deckStats, books, sel ->
        val pickedBooks = sel[0] as Set<Long>
        val pickedDecks = sel[1] as Set<Long>
        val progress = sel[2] as Boolean
        val working = sel[3] as Boolean

        val lites = deckStats.map { DeckLite(it.id, it.name, it.parentId, it.total) }
        val unselected = lites.map { it.id }.toSet() - pickedDecks
        val roots = buildDeckForest(lites, excluded = unselected)
        val claimed = books.mapNotNull { it.book.deckId }.toSet()

        SelectiveExportUi(
            books = books.map { s ->
                BookItem(
                    id = s.book.id,
                    title = s.book.title,
                    chapterCount = s.chapterCount,
                    selected = s.book.id in pickedBooks,
                    deckTree = roots.filter { it.id == s.book.deckId }
                )
            },
            regularDecks = roots.filter { it.id !in claimed },
            includeProgress = progress,
            selectedBooks = pickedBooks.size,
            selectedDecks = pickedDecks.size,
            busy = working
        )
    }.flowOn(Dispatchers.Default) // the tree is built off the main thread (B2.2)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SelectiveExportUi())

    fun toggleBook(id: Long, on: Boolean) = selectedBooks.update { if (on) it + id else it - id }

    fun toggleDecks(ids: Collection<Long>, on: Boolean) =
        selectedDecks.update { if (on) it + ids else it - ids.toSet() }

    fun setIncludeProgress(value: Boolean) { includeProgress.value = value }

    fun export(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            busy.value = true
            bundleRepository.exportToUri(
                resolver, uri,
                deckIds = selectedDecks.value,
                bookIds = selectedBooks.value,
                includeLinkedDecks = false, // the tree already says exactly which decks to include
                includeProgress = includeProgress.value
            ).onSuccess {
                _messages.tryEmit(UiText.of(R.string.bundle_exported, it.decks, it.books))
            }.onFailure {
                _messages.tryEmit(UiText.of(R.string.bundle_export_failed))
            }
            busy.value = false
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                SelectiveExportViewModel(
                    appContainer.bundleRepository,
                    appContainer.readingRepository,
                    appContainer.deckRepository,
                    appContainer.settingsRepository
                )
            }
        }
    }
}
