package com.rahmanilab.yamora.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.ui.components.EmptyState
import com.rahmanilab.yamora.ui.components.YamoraCard
import com.rahmanilab.yamora.ui.components.YamoraFeedbackBanner
import com.rahmanilab.yamora.ui.components.YamoraSecondaryButton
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
            val choice = snackbar.showSnackbar(offer.message.resolve(context), actionLabel = undoLabel, duration = SnackbarDuration.Long)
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryBackupsContent(
    state: RecoveryBackupsViewModel.State,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRestore: (RecoveryBackup) -> Unit,
    onSaveCopy: (RecoveryBackup) -> Unit,
    onDelete: (RecoveryBackup) -> Unit
) {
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
            modifier = Modifier.fillMaxSize().padding(padding).testTag("recovery-list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.storage?.let { storage -> item(key = "storage") { StorageSummary(storage) } }
            item(key = "device-only") {
                YamoraFeedbackBanner(message = stringResource(R.string.recovery_device_only), status = YamoraStatus.INFO)
            }
            item(key = "coverage") { CoverageDetails() }
            if (!state.loading && state.backups.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Filled.History,
                        title = stringResource(R.string.recovery_empty_title),
                        message = stringResource(R.string.recovery_empty),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            items(state.backups, key = { it.fileName }) { backup ->
                BackupCard(backup, onRestore = { onRestore(backup) }, onSaveCopy = { onSaveCopy(backup) }, onDelete = { onDelete(backup) })
            }
        }
    }
}

/** How many backups, how much space they use and how much is left; a warning when they use a lot. */
@Composable
private fun StorageSummary(storage: RecoveryBackupRepository.Storage) {
    val context = LocalContext.current
    YamoraCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(
                Icons.Filled.Storage,
                contentDescription = null,
                tint = MaterialTheme.yamora.accent,
                modifier = Modifier.size(28.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.recovery_count, storage.count), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.recovery_storage_used, formatSize(context, storage.totalBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.yamora.textSecondary
                )
                Text(
                    stringResource(R.string.recovery_storage_free, formatSize(context, storage.freeBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.yamora.textSecondary
                )
            }
        }
        if (storage.excessive) {
            YamoraFeedbackBanner(
                message = stringResource(R.string.recovery_storage_warning, formatSize(context, storage.totalBytes)),
                status = YamoraStatus.WARNING,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

/** What a recovery backup contains: one short line, the full list on demand. */
@Composable
private fun CoverageDetails() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val toggleLabel = stringResource(if (expanded) R.string.recovery_hide_details else R.string.recovery_show_details)
    YamoraCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClickLabel = toggleLabel, role = Role.Button) { expanded = !expanded }
                .testTag("recovery-coverage"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.recovery_coverage_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.recovery_coverage_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.yamora.textSecondary
                )
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.yamora.textSecondary
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                stringResource(R.string.recovery_coverage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.yamora.textSecondary,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** One recovery backup: what it was made before, when, its size and contents; Restore, Save a copy… and, in the menu, Delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupCard(backup: RecoveryBackup, onRestore: () -> Unit, onSaveCopy: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val time = formatBackupTime(context, backup.createdAt)
    var menu by remember { mutableStateOf(false) }
    YamoraCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                operationIcon(backup.operation),
                contentDescription = null,
                tint = MaterialTheme.yamora.accent,
                modifier = Modifier.padding(top = 2.dp).size(24.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(operationLabel(backup.operation), style = MaterialTheme.typography.titleSmall)
                Text(time, style = MaterialTheme.typography.bodyMedium)
                Text(
                    formatSize(context, backup.sizeBytes) + " · " + contentsLabel(backup.summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.yamora.textSecondary
                )
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("recovery-more-" + backup.fileName)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.recovery_more_options, time))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.recovery_action_delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = { menu = false; onDelete() }
                    )
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YamoraSecondaryButton(onClick = onRestore, text = stringResource(R.string.recovery_action_restore), leadingIcon = Icons.Filled.SettingsBackupRestore)
            TextButton(onClick = onSaveCopy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recovery_action_save_copy))
            }
        }
    }
}

private fun operationIcon(operation: RecoveryOperation): ImageVector = when (operation) {
    RecoveryOperation.RESTORE -> Icons.Filled.SettingsBackupRestore
    RecoveryOperation.MERGE -> Icons.Filled.MergeType
    RecoveryOperation.IMPORT -> Icons.Filled.Description
    RecoveryOperation.RECOVERY -> Icons.Filled.History
    RecoveryOperation.REORGANIZE -> Icons.Filled.AccountTree
}
