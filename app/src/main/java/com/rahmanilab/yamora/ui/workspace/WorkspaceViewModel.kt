package com.rahmanilab.yamora.ui.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.appContainer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkspaceUiState(
    val pairs: List<LanguagePairEntity> = emptyList(),
    val activePairId: Long = 1L
)

class WorkspaceViewModel(
    private val repository: LanguagePairRepository
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    val uiState: StateFlow<WorkspaceUiState> =
        combine(repository.observePairs(), repository.activePairId) { pairs, active ->
            WorkspaceUiState(pairs = pairs, activePairId = active)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkspaceUiState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun setActive(id: Long) = viewModelScope.launch(dataSession) { repository.setActive(id) }

    /** Creates a workspace of the chosen [mode] and makes it the active one. */
    fun createWorkspace(mode: WorkspaceMode, source: Language, target: Language, name: String) = viewModelScope.launch(dataSession) {
        if (mode == WorkspaceMode.GENERAL && name.isBlank()) {
            _messages.tryEmit("Give the workspace a name.")
            return@launch
        }
        if (mode == WorkspaceMode.LANGUAGE && source == target) {
            _messages.tryEmit("Source and target languages must differ.")
            return@launch
        }
        val created = repository.createWorkspace(mode, source.code, target.code, name)
        if (created.id < 0) {
            _messages.tryEmit("Couldn't create the workspace.")
            return@launch
        }
        // Switch to it right away; the app-wide mode follows the active workspace.
        repository.setActive(created.id)
        if (created.existed) _messages.tryEmit("That workspace already exists — switched to it.")
    }

    /** Workspace settings: rename and/or switch between Language and General mode. */
    fun updateWorkspace(
        pair: LanguagePairEntity,
        name: String,
        mode: WorkspaceMode,
        source: Language?,
        target: Language?
    ) = viewModelScope.launch(dataSession) {
        repository.updateWorkspace(pair.id, name, mode, source?.code, target?.code)?.let { _messages.tryEmit(it) }
    }

    fun deletePair(pair: LanguagePairEntity) = viewModelScope.launch(dataSession) {
        repository.deletePair(pair)?.let { _messages.tryEmit(it) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { WorkspaceViewModel(appContainer.languagePairRepository) }
        }
    }
}
