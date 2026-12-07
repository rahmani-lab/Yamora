package com.rahmanilab.yamora.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.ui.components.YamoraCard
import com.rahmanilab.yamora.ui.components.YamoraFeedbackBanner
import com.rahmanilab.yamora.ui.components.YamoraSectionHeader
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora

/**
 * Settings › Data › Recovery backups (B2.0.2b). Lists every recovery backup with its date, operation, size and content
 * summary; each can be restored, saved elsewhere or deleted. States plainly that the backups live only on this device
 * and what they contain.
 */
@Composable
fun RecoveryBackupsScreen(
    onBack: () -> Unit,
    viewModel: RecoveryBackupsViewModel = viewModel(factory = RecoveryBackupsViewModel.Factory)
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val operation by viewModel.operations.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.action_undo)

    LaunchedEffect(viewModel) { viewModel.operations.messages.collect { snackbar.showSnackbar(it.resolve(context)) } }
    LaunchedEffect(viewModel) {
        viewModel.operations.undoOffers.collect { offer ->
            val choice = snackbar.showSnackbar(offer.message, actionLabel = undoLabel, duration = SnackbarDuration.Long)
            if (choice == SnackbarResult.ActionPerformed) viewModel.requestUndo(offer.backup, offer.finishedAt)
        }
    }

    // The backup being copied, by file name: it survives the activity being recreated while the system picker is open.
    var copying by rememberSaveable { mutableStateOf<String?>(null) }
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val fileName = copying
        copying = null
        if (uri != null && fileName != null) viewModel.saveCopy(context.contentResolver, uri, fileName)
    }

    RecoveryBackupsContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onRestore = viewModel::requestRestore,
        onSaveCopy = { backup -> copying = backup.fileName; saveCopy.launch(backup.fileName) },
        onDelete = viewModel::requestDelete
    )

    DataOperationDialogs(
        state = operation,
        onSafetyChange = viewModel::setSafetyBackup,
        onMerge = {},
        onReplace = {},
        onConfirmRecovery = viewModel::confirmRestore,
        onConfirmDelete = viewModel::confirmDelete,
        onCancelRunning = viewModel.operations::cancel,
        onDismiss = viewModel.operations::dismiss
    )
}

/** The screen itself, without its ViewModel (also rendered by the screenshot test). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecoveryBackupsContent(
    state: RecoveryBackupsViewModel.State,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRestore: (RecoveryBackup) -> Unit,
    onSaveCopy: (RecoveryBackup) -> Unit,
    onDelete: (RecoveryBackup) -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recovery_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.storage?.let { storage ->
                item {
                    YamoraSectionHeader(
                        title = stringResource(R.string.recovery_count, storage.count),
                        subtitle = stringResource(R.string.recovery_storage_used, formatSize(context, storage.totalBytes))
                    )
                }
                if (storage.excessive) {
                    item {
                        YamoraFeedbackBanner(
                            message = stringResource(R.string.recovery_storage_warning, formatSize(context, storage.totalBytes)),
                            status = YamoraStatus.WARNING
                        )
                    }
                }
            }
            item { YamoraFeedbackBanner(message = stringResource(R.string.recovery_device_only), status = YamoraStatus.INFO) }
            item {
                YamoraCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.recovery_coverage_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.recovery_coverage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.yamora.textSecondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (!state.loading && state.backups.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.recovery_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.yamora.textSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            items(state.backups, key = { it.fileName }) { backup ->
                YamoraCard(modifier = Modifier.fillMaxWidth()) {
                    Text(operationLabel(backup.operation), style = MaterialTheme.typography.titleSmall)
                    Text(
                        formatBackupTime(context, backup.createdAt) + " · " + formatSize(context, backup.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.yamora.textSecondary
                    )
                    Text(contentsLabel(backup.summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onRestore(backup) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.recovery_action_restore))
                        }
                        TextButton(
                            onClick = { onSaveCopy(backup) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.recovery_action_save_copy)) }
                        TextButton(onClick = { onDelete(backup) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.recovery_action_delete))
                        }
                    }
                }
            }
        }
    }
}
