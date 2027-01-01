package com.rahmanilab.yamora.ui.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.backup.CompletedTransferStore
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.completedTransferOf
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The Recovery backups screen (B2.0.2b): list, storage, restore, Save a copy…, delete, Undo. */
class RecoveryBackupsViewModel(
    private val repository: RecoveryBackupRepository,
    /** B2.6: a restore from here becomes the last operation's summary on Backup & Restore. */
    private val completed: CompletedTransferStore? = null
) : ViewModel() {

    data class State(
        val loading: Boolean = true,
        val backups: List<RecoveryBackup> = emptyList(),
        val storage: RecoveryBackupRepository.Storage? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val operations = DataOperationRunner(viewModelScope) { result ->
        val record = completedTransferOf(result, System.currentTimeMillis())
        if (record != null && completed != null) viewModelScope.launch(Dispatchers.IO) { runCatching { completed.record(record) } }
    }

    init {
        viewModelScope.launch {
            repository.cleanUpIncomplete()
            refresh()
        }
        // A restore (here or elsewhere) changes the list (a new "before …" backup); reload when the data is replaced.
        viewModelScope.launch { DatasetGeneration.value.collect { refresh() } }
        viewModelScope.launch { operations.undoOffers.collect { refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = State(loading = false, backups = repository.list(), storage = repository.storage())
        }
    }

    fun requestRestore(backup: RecoveryBackup) = operations.show(DataOperationUi.ConfirmRecovery(backup, undo = false, reviewsSince = 0))

    /** Undo after a restore or merge: restore the backup made just before it, warning about reviews made since. */
    fun requestUndo(backup: RecoveryBackup, finishedAt: Long) {
        viewModelScope.launch {
            operations.show(DataOperationUi.ConfirmRecovery(backup, undo = true, reviewsSince = repository.reviewsSince(finishedAt)))
        }
    }

    fun requestDelete(backup: RecoveryBackup) = operations.show(DataOperationUi.ConfirmDelete(backup))

    fun setSafetyBackup(on: Boolean) = operations.update { (it as? DataOperationUi.ConfirmRecovery)?.copy(safetyBackup = on) ?: it }

    fun confirmRestore() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmRecovery ?: return
        val safety = if (confirm.safetyBackup) SafetyBackup.CREATE else SafetyBackup.SKIP
        operations.run { progress -> repository.restore(confirm.backup, safety, progress) }
    }

    fun confirmDelete() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmDelete ?: return
        operations.dismiss()
        viewModelScope.launch {
            val deleted = try {
                repository.delete(confirm.backup)
            } catch (e: DataOperationBusyException) {
                operations.message(UiText.of(R.string.data_operation_busy))
                return@launch
            }
            operations.message(UiText.of(if (deleted) R.string.recovery_deleted else R.string.recovery_delete_failed))
            refresh()
        }
    }

    /** Save a copy… : stream the backup named [fileName] to the location the user chose through the system file picker. */
    fun saveCopy(resolver: ContentResolver, uri: Uri, fileName: String) {
        viewModelScope.launch {
            val ok = try {
                val backup = repository.list().firstOrNull { it.fileName == fileName } ?: throw java.io.FileNotFoundException(fileName)
                val out = resolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("no output stream")
                repository.saveCopy(backup, out)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: DataOperationBusyException) {
                operations.message(UiText.of(R.string.data_operation_busy))
                return@launch
            } catch (e: Exception) {
                false
            }
            operations.message(UiText.of(if (ok) R.string.recovery_copy_saved else R.string.recovery_copy_failed))
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { RecoveryBackupsViewModel(appContainer.recoveryBackupRepository, appContainer.completedTransferStore) }
        }
    }
}
