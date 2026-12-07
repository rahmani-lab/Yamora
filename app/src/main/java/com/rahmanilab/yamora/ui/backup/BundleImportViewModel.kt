package com.rahmanilab.yamora.ui.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BundleParse
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.DeckNode
import com.rahmanilab.yamora.ui.settings.buildDeckForest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreviewBook(val id: Long, val title: String, val chapterCount: Int, val selected: Boolean)

/** What the Import Preview dialog shows. */
data class ImportPreviewUi(
    val books: List<PreviewBook>,
    val decks: List<DeckNode>,
    val selectedBooks: Int,
    val selectedDecks: Int,
    /** The file carries review progress, so the "reset" switch is meaningful. */
    val hasProgress: Boolean,
    val resetProgress: Boolean,
    val fromFullBackup: Boolean,
    val busy: Boolean
) {
    val canImport: Boolean get() = (selectedBooks + selectedDecks) > 0 && !busy
}

/**
 * Reads any Yamora (or legacy LingoDo) JSON file (selective bundle or full backup), shows what is inside with
 * checkboxes, and imports the ticked items into the **active workspace**.
 */
class BundleImportViewModel(private val repository: BundleRepository) : ViewModel() {

    private val bundle = MutableStateFlow<SelectiveBundle?>(null)
    private var fromFullBackup = false
    private val selectedDecks = MutableStateFlow<Set<Long>>(emptySet())
    private val selectedBooks = MutableStateFlow<Set<Long>>(emptySet())
    private val resetProgress = MutableStateFlow(false)
    private val busy = MutableStateFlow(false)

    private val _preview = MutableStateFlow<ImportPreviewUi?>(null)
    val preview: StateFlow<ImportPreviewUi?> = _preview.asStateFlow()

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    /** Read the picked file and open the preview (everything ticked by default). */
    fun load(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val text = repository.readText(resolver, uri).getOrElse {
                _messages.tryEmit(UiText.of(R.string.import_invalid))
                return@launch
            }
            when (val parsed = repository.parse(text)) {
                BundleParse.Invalid -> _messages.tryEmit(UiText.of(R.string.import_invalid))
                is BundleParse.Success -> {
                    val b = parsed.bundle
                    if (b.decks.isEmpty() && b.books.isEmpty()) {
                        _messages.tryEmit(UiText.of(R.string.import_empty))
                        return@launch
                    }
                    fromFullBackup = parsed.fromFullBackup
                    bundle.value = b
                    selectedDecks.value = b.decks.map { it.id }.toSet()
                    selectedBooks.value = b.books.map { it.id }.toSet()
                    resetProgress.value = false
                    refresh()
                }
            }
        }
    }

    fun toggleDecks(ids: Collection<Long>, on: Boolean) {
        selectedDecks.update { if (on) it + ids else it - ids.toSet() }
        refresh()
    }

    fun toggleBook(id: Long, on: Boolean) {
        selectedBooks.update { if (on) it + id else it - id }
        refresh()
    }

    fun setResetProgress(value: Boolean) {
        resetProgress.value = value
        refresh()
    }

    fun dismiss() {
        bundle.value = null
        _preview.value = null
    }

    fun confirm() {
        val b = bundle.value ?: return
        viewModelScope.launch {
            busy.value = true
            refresh()
            val report = runCatching {
                repository.import(b, ImportSelection(selectedDecks.value, selectedBooks.value, resetProgress.value))
            }
            busy.value = false
            report.onSuccess {
                _messages.tryEmit(
                    UiText.of(
                        R.string.import_done,
                        it.cardsImported, it.decksCreated + it.decksReused, it.booksImported, it.cardsSkipped
                    )
                )
                dismiss()
            }.onFailure {
                _messages.tryEmit(UiText.of(if (it is DataOperationBusyException) R.string.data_operation_busy else R.string.import_invalid))
                refresh()
            }
        }
    }

    private fun refresh() {
        val b = bundle.value ?: return
        val pickedDecks = selectedDecks.value
        val lites = b.decks.map { DeckLite(it.id, it.name, it.parentId, it.cards.size) }
        _preview.value = ImportPreviewUi(
            books = b.books.map { PreviewBook(it.id, it.title, it.chapters.size, it.id in selectedBooks.value) },
            decks = buildDeckForest(lites, excluded = lites.map { it.id }.toSet() - pickedDecks),
            selectedBooks = selectedBooks.value.size,
            selectedDecks = pickedDecks.size,
            hasProgress = b.includeProgress,
            resetProgress = resetProgress.value,
            fromFullBackup = fromFullBackup,
            busy = busy.value
        )
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { BundleImportViewModel(appContainer.bundleRepository) }
        }
    }
}
