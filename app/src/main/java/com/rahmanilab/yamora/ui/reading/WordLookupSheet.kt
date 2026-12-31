package com.rahmanilab.yamora.ui.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.domain.model.WorkspaceMode

/**
 * The word-lookup bottom sheet: definition, phonetic, editable part of speech with re-lookup, a
 * cross-workspace deck picker, a duplicate warning and "Save to Deck". Shared by the Reader and the
 * system-wide text-selection activity. Shows nothing while [WordLookupUiState.lookup] is null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordLookupSheet(state: WordLookupUiState, viewModel: WordLookupViewModel) {
    val lookup = state.lookup ?: return
    ModalBottomSheet(
        onDismissRequest = viewModel::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(lookup.word, style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content))
                    if (lookup.phonetic.isNotBlank()) {
                        Text(
                            lookup.phonetic,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { viewModel.speak(lookup.word) }) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.reading_pronounce))
                }
            }

            if (lookup.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.reading_looking_up), style = MaterialTheme.typography.bodySmall)
            }
            if (lookup.fromCache && !lookup.loading) {
                Text(
                    stringResource(R.string.lookup_from_cache),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            lookup.error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            // Editable so the learner can pick another sense ("firm" noun vs adjective) and re-look-up.
            OutlinedTextField(
                value = lookup.partOfSpeech,
                onValueChange = viewModel::setPartOfSpeech,
                label = { Text(stringResource(R.string.reading_part_of_speech)) },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = viewModel::lookUpAgain, enabled = !lookup.loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.reading_lookup_again))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // Both sides in one view: the studied language's own definition (dictionary / AI, or an
            // on-device English gloss) and the native-language meaning (AI and/or offline).
            val definition = lookup.definition.ifBlank { lookup.offlineEnglish }
            if (definition.isNotBlank()) {
                LabeledLine(
                    label = stringResource(
                        if (lookup.definition.isNotBlank()) R.string.lookup_label_definition
                        else R.string.lookup_label_english
                    ),
                    text = definition
                )
            }
            if (lookup.meaning.isNotBlank()) {
                LabeledLine(
                    label = stringResource(R.string.lookup_label_meaning, lookup.offlineLanguage),
                    text = lookup.meaning,
                    emphasized = true
                )
            }
            OfflineTranslationBlock(lookup, onDownload = viewModel::downloadOfflineModels)

            if (lookup.sentence.isNotBlank()) {
                Text(
                    "“${lookup.sentence}”",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!state.hasDecks) {
                Text(
                    stringResource(R.string.reading_no_decks),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                GroupedDeckPicker(state, viewModel::selectDeck)
            }
            if (lookup.duplicate) {
                Text(
                    stringResource(R.string.reading_duplicate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = viewModel::saveToDeck,
                enabled = lookup.canSave && state.hasDecks,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.reading_save_to_deck)) }
        }
    }
}

/**
 * One scannable block (definition / meaning / translation): a small label over the text, in a tonal
 * card. The text follows its own script's direction, so RTL and LTR lines can share one sheet.
 */
@Composable
private fun LabeledLine(label: String, text: String, emphasized: Boolean = false) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                else MaterialTheme.colorScheme.primary
            )
            Text(
                text,
                style = (if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                    .copy(textDirection = TextDirection.Content),
                color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** The always-on, key-free ML Kit translation: result, or a one-time download prompt / progress. */
@Composable
private fun OfflineTranslationBlock(lookup: WordLookup, onDownload: () -> Unit) {
    when (lookup.offlineStatus) {
        OfflineStatus.READY -> if (lookup.offlineText.isNotBlank() &&
            !lookup.offlineText.equals(lookup.meaning, ignoreCase = true)
        ) {
            LabeledLine(
                label = stringResource(R.string.lookup_offline_title) + " · " + lookup.offlineLanguage,
                text = lookup.offlineText,
                emphasized = true
            )
        }
        OfflineStatus.NEEDS_DOWNLOAD -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.lookup_offline_needs_download, lookup.offlineLanguage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onDownload) { Text(stringResource(R.string.lookup_offline_download)) }
        }
        OfflineStatus.DOWNLOADING -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.lookup_offline_downloading), style = MaterialTheme.typography.bodySmall)
        }
        OfflineStatus.FAILED -> Text(
            stringResource(R.string.lookup_offline_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        else -> Unit
    }
}

/** Deck dropdown listing every workspace's decks under a workspace heading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupedDeckPicker(state: WordLookupUiState, onSelect: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = state.selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.reading_deck)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.groups.forEach { group ->
                // Workspace heading (not selectable).
                DropdownMenuItem(
                    text = {
                        val general = if (group.mode == WorkspaceMode.GENERAL) {
                            " · " + stringResource(R.string.workspace_mode_general)
                        } else {
                            ""
                        }
                        Text(
                            group.title + general,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = {},
                    enabled = false
                )
                group.decks.forEach { deck ->
                    DropdownMenuItem(
                        text = { Text(deck.label, modifier = Modifier.padding(start = 12.dp)) },
                        onClick = {
                            onSelect(deck.id)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
