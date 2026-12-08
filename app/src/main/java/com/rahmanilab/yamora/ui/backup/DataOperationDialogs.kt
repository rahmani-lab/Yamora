package com.rahmanilab.yamora.ui.backup

import android.content.Context
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.ui.components.YamoraFeedbackBanner
import com.rahmanilab.yamora.ui.components.YamoraProgressIndicator
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora
import java.util.Date

/** Date and time of a recovery backup in the user's locale and 12/24-hour setting. */
fun formatBackupTime(context: Context, millis: Long): String =
    DateFormat.getMediumDateFormat(context).format(Date(millis)) + ", " + DateFormat.getTimeFormat(context).format(Date(millis))

fun formatSize(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

@Composable
fun operationLabel(operation: RecoveryOperation): String = stringResource(
    when (operation) {
        RecoveryOperation.RESTORE -> R.string.recovery_op_before_restore
        RecoveryOperation.MERGE -> R.string.recovery_op_before_merge
        RecoveryOperation.RECOVERY -> R.string.recovery_op_before_recovery
    }
)

@Composable
fun contentsLabel(summary: RecoveryBackupSummary?): String =
    if (summary == null) stringResource(R.string.recovery_contents_unknown)
    else stringResource(R.string.recovery_contents, summary.cards, summary.decks, summary.reviewLogs)

/** The "back up current data first" option, with an explicit warning when it is switched off. */
@Composable
private fun SafetyBackupOption(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        if (!checked) {
            YamoraFeedbackBanner(message = stringResource(R.string.safety_off_warning), status = YamoraStatus.WARNING)
        }
    }
}

/** Shows whatever [state] asks for; the screen wires the actions. */
@Composable
fun DataOperationDialogs(
    state: DataOperationUi,
    onSafetyChange: (Boolean) -> Unit,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onConfirmRecovery: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelRunning: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    when (state) {
        DataOperationUi.None -> Unit

        is DataOperationUi.ConfirmFile -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(if (state.isEmpty) R.string.settings_restore_empty_title else R.string.settings_restore_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (state.isEmpty) stringResource(R.string.settings_restore_empty_message)
                        else stringResource(R.string.restore_contains, state.summary.cards, state.summary.decks, state.summary.reviewLogs)
                    )
                    if (!state.isEmpty) Text(stringResource(R.string.settings_restore_choice_message), style = MaterialTheme.typography.bodySmall)
                    SafetyBackupOption(state.safetyBackup, stringResource(R.string.safety_option), onSafetyChange)
                }
            },
            // Merge is the safe, non-destructive default; replacing is the deliberate second option.
            confirmButton = {
                if (state.isEmpty) TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                else TextButton(onClick = onMerge) { Text(stringResource(R.string.settings_restore_merge)) }
            },
            dismissButton = {
                TextButton(onClick = onReplace) {
                    Text(stringResource(if (state.isEmpty) R.string.settings_restore_empty_confirm else R.string.settings_restore_replace))
                }
            }
        )

        is DataOperationUi.ConfirmRecovery -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(if (state.undo) R.string.recovery_undo_title else R.string.recovery_restore_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val time = formatBackupTime(context, state.backup.createdAt)
                    Text(stringResource(if (state.undo) R.string.recovery_undo_message else R.string.recovery_restore_message, time))
                    Text(contentsLabel(state.backup.summary), style = MaterialTheme.typography.bodySmall)
                    // Everything changed since then is replaced, not only reviews; the review count is extra information.
                    YamoraFeedbackBanner(message = stringResource(R.string.recovery_replaces_all), status = YamoraStatus.WARNING)
                    if (state.reviewsSince > 0) {
                        Text(
                            stringResource(R.string.recovery_reviews_since, state.reviewsSince),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.yamora.textSecondary
                        )
                    }
                    SafetyBackupOption(state.safetyBackup, stringResource(R.string.safety_option), onSafetyChange)
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
            dismissButton = {
                TextButton(onClick = onConfirmRecovery) {
                    Text(stringResource(if (state.undo) R.string.action_undo else R.string.recovery_action_restore))
                }
            }
        )

        is DataOperationUi.ConfirmDelete -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.recovery_delete_title)) },
            text = {
                Text(
                    stringResource(R.string.recovery_delete_message, formatBackupTime(context, state.backup.createdAt), formatSize(context, state.backup.sizeBytes))
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
            dismissButton = { TextButton(onClick = onConfirmDelete) { Text(stringResource(R.string.recovery_action_delete)) } }
        )

        is DataOperationUi.Running -> AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = null,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    YamoraProgressIndicator(progress = null)
                    Text(phaseText(state.phase), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    if (!state.cancellable) {
                        Text(stringResource(R.string.progress_no_cancel), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            },
            confirmButton = {
                if (state.cancellable) TextButton(onClick = onCancelRunning) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun phaseText(phase: Phase): String = stringResource(
    when (phase) {
        Phase.CHECKING -> R.string.progress_checking
        Phase.SAVING_RECOVERY_BACKUP -> R.string.progress_saving
        Phase.REPLACING -> R.string.progress_replacing
        Phase.MERGING -> R.string.progress_merging
        Phase.FINISHING -> R.string.progress_finishing
    }
)
