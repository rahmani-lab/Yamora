package com.rahmanilab.yamora.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.net.AiErrors
import com.rahmanilab.yamora.data.practice.WritingPromptRepository
import com.rahmanilab.yamora.data.practice.WritingRepository
import com.rahmanilab.yamora.domain.practice.TipHighlight
import com.rahmanilab.yamora.domain.practice.WRITING_WORD_LIMIT
import com.rahmanilab.yamora.domain.practice.WritingAnalysis
import com.rahmanilab.yamora.domain.practice.WritingPrompt
import com.rahmanilab.yamora.domain.practice.WritingTopic
import com.rahmanilab.yamora.ui.appContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WritingPracticeUiState(
    val prompts: List<WritingPrompt> = emptyList(),
    val selectedPromptId: String = WritingPrompt.DEFAULT_ID,
    val topic: WritingTopic = WritingTopic(prompt = ""),
    val essay: String = "",
    val loadingTopic: Boolean = true,
    val checking: Boolean = false,
    val analysis: WritingAnalysis? = null,
    val highlights: List<TipHighlight> = emptyList(),
    /** Tip the carousel should jump to (set by tapping a highlight); cleared once consumed. */
    val focusTipIndex: Int? = null,
    val rewardedWords: List<String> = emptyList(),
    val error: String? = null
) {
    val wordCount: Int get() = essay.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    val overLimit: Boolean get() = wordCount > WRITING_WORD_LIMIT
    val canCheck: Boolean get() = essay.isNotBlank() && !overLimit && !checking
    val hasResult: Boolean get() = analysis != null
}

class WritingPracticeViewModel(
    private val writing: WritingRepository,
    private val promptRepository: WritingPromptRepository
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private val _uiState = MutableStateFlow(WritingPracticeUiState())
    val uiState: StateFlow<WritingPracticeUiState> = _uiState.asStateFlow()

    /** The prompt the current topic was built from, to notice edits to it in Settings. */
    private var topicSource: WritingPrompt? = null

    init {
        viewModelScope.launch(dataSession) {
            // Prompts come from Settings → Writing & Grammar Prompts; stay in sync with edits there.
            combine(promptRepository.prompts, promptRepository.activePromptId) { list, active -> list to active }
                .collect { (list, active) ->
                    val previous = _uiState.value.selectedPromptId
                    val selected = list.firstOrNull { it.id == active } ?: list.first()
                    _uiState.update { it.copy(prompts = list, selectedPromptId = selected.id) }
                    // First emission, a different prompt, or an edit to the selected one → new topic.
                    if (_uiState.value.loadingTopic || selected.id != previous || topicSource != selected) {
                        topicSource = selected
                        loadTopic()
                    }
                }
        }
    }

    /** Builds the topic for the currently selected prompt. */
    fun loadTopic() {
        viewModelScope.launch(dataSession) {
            _uiState.update { it.copy(loadingTopic = true) }
            val state = _uiState.value
            val prompt = state.prompts.firstOrNull { it.id == state.selectedPromptId }
                ?: WritingPrompt.default()
            val topic = runCatching { writing.buildTopic(prompt) }
                .getOrElse { WritingTopic(prompt = prompt.instructions) }
            _uiState.update { it.copy(topic = topic, loadingTopic = false) }
        }
    }

    /** Pick which prompt/topic to write about; remembered as the default for next time. */
    fun selectPrompt(id: String) {
        if (id == _uiState.value.selectedPromptId) return
        viewModelScope.launch(dataSession) { promptRepository.setActive(id) }
    }

    fun setEssay(value: String) = _uiState.update { it.copy(essay = value) }

    fun check() {
        val state = _uiState.value
        if (!state.canCheck) return
        viewModelScope.launch(dataSession) {
            _uiState.update { it.copy(checking = true, error = null) }
            writing.analyze(state.topic, state.essay)
                .onSuccess { analysis ->
                    // Reward target words the coach didn't flag, closing the SRS loop.
                    val rewarded = runCatching {
                        writing.rewardCorrectlyUsedWords(state.topic, state.essay, analysis)
                    }.getOrDefault(emptyList())
                    _uiState.update {
                        it.copy(
                            analysis = analysis,
                            highlights = writing.highlightsFor(it.essay, analysis),
                            rewardedWords = rewarded,
                            checking = false
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(error = AiErrors.friendlyMessage(e), checking = false) }
                }
        }
    }

    /** Tapping a highlighted phrase jumps the carousel to its tip. */
    fun focusTip(index: Int) = _uiState.update { it.copy(focusTipIndex = index) }

    fun consumeFocus() = _uiState.update { it.copy(focusTipIndex = null) }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    /** Back to a blank page with a fresh topic. */
    fun startOver() {
        _uiState.update {
            it.copy(
                essay = "",
                analysis = null,
                highlights = emptyList(),
                focusTipIndex = null,
                rewardedWords = emptyList(),
                error = null
            )
        }
        loadTopic()
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                WritingPracticeViewModel(appContainer.writingRepository, appContainer.writingPromptRepository)
            }
        }
    }
}
