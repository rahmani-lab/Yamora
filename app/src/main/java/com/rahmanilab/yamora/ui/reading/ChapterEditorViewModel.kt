package com.rahmanilab.yamora.ui.reading

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.repository.ReadingRepository
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChapterEditorUiState(
    val title: String = "",
    val content: String = "",
    val loading: Boolean = true,
    val isEditing: Boolean = false,
    val saved: Boolean = false
) {
    val canSave: Boolean get() = title.isNotBlank() && content.isNotBlank()
}

/** Create or edit one chapter of a book. */
class ChapterEditorViewModel(
    private val repository: ReadingRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private val bookId: Long = savedStateHandle[Routes.ARG_BOOK_ID] ?: Routes.NO_ID
    private val chapterId: Long = savedStateHandle[Routes.ARG_CHAPTER_ID] ?: Routes.NO_ID

    private var original: ReadingChapterEntity? = null

    private val _uiState = MutableStateFlow(ChapterEditorUiState())
    val uiState: StateFlow<ChapterEditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(dataSession) {
            val chapter = if (chapterId != Routes.NO_ID) repository.getChapter(chapterId) else null
            original = chapter
            _uiState.update {
                if (chapter != null) {
                    it.copy(title = chapter.title, content = chapter.content, isEditing = true, loading = false)
                } else {
                    it.copy(loading = false)
                }
            }
        }
    }

    fun setTitle(value: String) = _uiState.update { it.copy(title = value) }
    fun setContent(value: String) = _uiState.update { it.copy(content = value) }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        viewModelScope.launch(dataSession) {
            val existing = original
            if (existing != null) {
                repository.updateChapter(existing, state.title, state.content)
            } else {
                repository.addChapter(bookId, state.title, state.content)
            }
            _uiState.update { it.copy(saved = true) }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { ChapterEditorViewModel(appContainer.readingRepository, createSavedStateHandle()) }
        }
    }
}
