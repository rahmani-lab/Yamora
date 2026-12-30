package com.rahmanilab.yamora.ui.editcard

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.InputChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import coil.compose.AsyncImage
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.repository.toDeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder
import com.rahmanilab.yamora.data.preferences.model.AppSettings
import com.rahmanilab.yamora.data.preferences.model.TtsAccent
import com.rahmanilab.yamora.domain.model.CardType
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.tts.PronunciationManager
import com.rahmanilab.yamora.ui.components.PronunciationButton
import com.rahmanilab.yamora.ui.components.SectionHeader
import com.rahmanilab.yamora.ui.components.TokenEditor
import com.rahmanilab.yamora.ui.rememberAppContainer

private val partsOfSpeech = listOf(
    "noun", "verb", "adjective", "adverb", "phrase", "idiom", "phrasal verb", "preposition"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditCardScreen(
    onDone: () -> Unit,
    viewModel: EditCardViewModel = viewModel(factory = EditCardViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val form = state.form

    val container = rememberAppContainer()
    val settings by container.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = AppSettings())
    val context = LocalContext.current

    LaunchedEffect(state.saved) {
        if (state.saved) onDone()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it.resolve(context)) }
    }

    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.setImageUri(uri.toString())
        }
    }

    fun playWord() {
        val locale = PronunciationManager.resolveTtsLocale(form.languageCode, settings.ttsAccent)
        container.pronunciationManager.speak(form.word, locale, settings.selectedVoice, settings.speechRate)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isEditing) R.string.card_edit_title else R.string.card_add_title)) },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.save() }, enabled = state.canSave) {
                        Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_save))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DeckSelector(
                decks = state.decks,
                selectedId = form.deckId,
                onSelect = viewModel::setDeck
            )

            // Vocabulary vs. free-form (grammar rules, sentences…). Free-form hides the
            // vocabulary-only fields and turns word/meaning into plain Front/Back text.
            val freeForm = form.cardType == CardType.FREEFORM
            // General (non-language) workspaces are Front/Back only, so there is nothing to choose.
            if (!state.generalMode) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CardType.entries.forEachIndexed { index, type ->
                        SegmentedButton(
                            selected = form.cardType == type,
                            onClick = { viewModel.setCardType(type) },
                            shape = SegmentedButtonDefaults.itemShape(index, CardType.entries.size)
                        ) { Text(stringResource(if (type == CardType.FREEFORM) R.string.card_type_freeform else R.string.card_type_vocabulary)) }
                    }
                }
            }

            OutlinedTextField(
                value = form.word,
                onValueChange = viewModel::setWord,
                label = { Text(stringResource(if (freeForm) R.string.card_front_required else R.string.card_word_required)) },
                singleLine = !freeForm,
                minLines = if (freeForm) 3 else 1,
                trailingIcon = if (freeForm) null else {
                    {
                        Row {
                            IconButton(
                                onClick = { viewModel.autoFill() },
                                enabled = form.word.isNotBlank() && !state.autoFilling
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = stringResource(R.string.card_autofill_cd))
                            }
                            PronunciationButton(onClick = { playWord() }, enabled = form.word.isNotBlank())
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (state.duplicateWarning && !freeForm) {
                DuplicateWarning()
            }

            if (!freeForm) {
                OutlinedTextField(
                    value = form.partOfSpeech,
                    onValueChange = viewModel::setPartOfSpeech,
                    label = { Text(stringResource(R.string.reading_part_of_speech)) },
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.card_pos_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    partsOfSpeech.forEach { pos ->
                        AssistChip(onClick = { viewModel.setPartOfSpeech(pos) }, label = { Text(pos) })
                    }
                }

                OutlinedTextField(
                    value = form.phonetic,
                    onValueChange = viewModel::setPhonetic,
                    label = { Text(stringResource(R.string.card_phonetic_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = form.pronunciationHint,
                    onValueChange = viewModel::setPronunciationHint,
                    label = { Text(stringResource(R.string.card_pron_hint_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!state.generalMode) {
                AccentSelector(selected = form.languageCode, onSelect = viewModel::setLanguageCode)
            }

            SectionHeader(stringResource(if (freeForm) R.string.card_back else R.string.card_meaning))
            OutlinedTextField(
                value = form.meaning,
                onValueChange = viewModel::setMeaning,
                label = { Text(stringResource(if (freeForm) R.string.card_back_required else R.string.card_meaning_required)) },
                minLines = if (freeForm) 3 else 1,
                modifier = Modifier.fillMaxWidth()
            )
            if (!freeForm) {
                OutlinedTextField(
                    value = form.englishDefinition,
                    onValueChange = viewModel::setEnglishDefinition,
                    label = { Text(stringResource(R.string.card_english_definition)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!freeForm) {
                SectionHeader(stringResource(R.string.card_examples))
                form.examples.forEachIndexed { index, example ->
                    ExampleEditor(
                        sentence = example.text,
                        translation = example.translation,
                        onSentenceChange = { viewModel.setExampleText(index, it) },
                        onTranslationChange = { viewModel.setExampleTranslation(index, it) },
                        onRemove = { viewModel.removeExample(index) }
                    )
                }
                OutlinedButton(onClick = viewModel::addExample, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  " + stringResource(R.string.card_add_example))
                }

                SectionHeader(stringResource(R.string.card_related_words))
                TokenEditor(
                    label = stringResource(R.string.card_synonyms),
                    tokens = form.synonyms,
                    onAdd = viewModel::addSynonym,
                    onRemove = viewModel::removeSynonym
                )
                TokenEditor(
                    label = stringResource(R.string.card_antonyms),
                    tokens = form.antonyms,
                    onAdd = viewModel::addAntonym,
                    onRemove = viewModel::removeAntonym
                )
                TokenEditor(
                    label = stringResource(R.string.card_collocations),
                    tokens = form.collocations,
                    onAdd = viewModel::addCollocation,
                    onRemove = viewModel::removeCollocation
                )

                SectionHeader(stringResource(R.string.card_word_forms))
                form.wordForms.forEachIndexed { index, wf ->
                    WordFormEditor(
                        label = wf.label,
                        value = wf.form,
                        onLabelChange = { viewModel.setWordFormLabel(index, it) },
                        onValueChange = { viewModel.setWordFormValue(index, it) },
                        onRemove = { viewModel.removeWordForm(index) }
                    )
                }
                OutlinedButton(onClick = viewModel::addWordForm, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  " + stringResource(R.string.card_add_word_form))
                }
            }

            SectionHeader(stringResource(R.string.card_linked_cards))
            Text(
                stringResource(R.string.card_linked_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinkedCardsEditor(
                linked = state.linkedCards,
                candidates = state.linkCandidates,
                onLink = viewModel::linkCard,
                onUnlink = viewModel::unlinkCard
            )

            SectionHeader(stringResource(R.string.card_tags))
            TokenEditor(
                label = stringResource(R.string.card_tags),
                tokens = form.tags,
                onAdd = viewModel::addTag,
                onRemove = viewModel::removeTag,
                suggestions = state.tagSuggestions
            )

            SectionHeader(stringResource(R.string.card_notes_source))
            OutlinedTextField(
                value = form.notes,
                onValueChange = viewModel::setNotes,
                label = { Text(stringResource(R.string.card_personal_note)) },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = form.source,
                onValueChange = viewModel::setSource,
                label = { Text(stringResource(R.string.card_source_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            SectionHeader(stringResource(R.string.card_image))
            ImagePickerField(
                imageUri = form.imageUri,
                onPick = {
                    pickMedia.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onClear = { viewModel.setImageUri(null) }
            )

            Button(
                onClick = { viewModel.save() },
                enabled = state.canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Icon(Icons.Filled.Check, contentDescription = null)
                Text("  " + stringResource(R.string.card_save))
            }
        }
    }
}

/** The card editor's deck field (internal for its tests, B2.5-UX-01). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckSelector(
    decks: List<com.rahmanilab.yamora.data.local.entity.DeckEntity>,
    selectedId: Long,
    onSelect: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    // Hierarchy order (by name), each deck with its whole path, so decks at any depth — and identically named ones in
    // different places — can be told apart (B2.5a).
    val options = remember(decks) {
        val forest = DeckForest.build(decks.map { it.toDeckRecord() }, SiblingOrder.BY_NAME)
        forest.preOrder().map { id -> id to forest.pathNamesOf(id).joinToString(" › ") }
    }
    val selectedName = options.firstOrNull { it.first == selectedId }?.second ?: stringResource(R.string.card_select_deck)

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.reading_deck)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, label) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccentSelector(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.card_accent), style = MaterialTheme.typography.bodyMedium)
        TtsAccent.entries.forEach { accent ->
            FilterChip(
                selected = selected == accent.languageTag,
                onClick = { onSelect(accent.languageTag) },
                label = { Text(if (accent == TtsAccent.US) "US" else "UK") }
            )
        }
    }
}

@Composable
private fun ExampleEditor(
    sentence: String,
    translation: String,
    onSentenceChange: (String) -> Unit,
    onTranslationChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.card_example),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.card_remove_example), modifier = Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = sentence,
                onValueChange = onSentenceChange,
                label = { Text(stringResource(R.string.card_sentence)) },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = translation,
                onValueChange = onTranslationChange,
                label = { Text(stringResource(R.string.card_translation)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WordFormEditor(
    label: String,
    value: String,
    onLabelChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = label,
                onValueChange = onLabelChange,
                label = { Text(stringResource(R.string.card_form)) },
                placeholder = { Text(stringResource(R.string.card_form_placeholder)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(stringResource(R.string.card_word)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.card_remove_word_form), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ImagePickerField(
    imageUri: String?,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    if (imageUri != null) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = imageUri,
                contentDescription = stringResource(R.string.card_image_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            IconButton(
                onClick = onClear,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.card_remove_image), modifier = Modifier.padding(4.dp))
                }
            }
        }
    } else {
        OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Image, contentDescription = null)
            Text("  " + stringResource(R.string.card_add_image))
        }
    }
}

/**
 * The concept-cluster editor: chips for the cards already linked (tap ✕ to unlink) plus a
 * searchable picker to add another. Linked cards surface together during review so easily confused
 * words can be contrasted side by side.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LinkedCardsEditor(
    linked: List<CardEntity>,
    candidates: List<CardEntity>,
    onLink: (Long) -> Unit,
    onUnlink: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val linkedIds = linked.map { it.id }.toSet()
    val matches = remember(query, candidates, linkedIds) {
        candidates.asSequence()
            .filter { it.id !in linkedIds }
            .filter { query.isBlank() || it.word.contains(query, ignoreCase = true) }
            .take(20)
            .toList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (linked.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                linked.forEach { card ->
                    InputChip(
                        selected = false,
                        onClick = { onUnlink(card.id) },
                        label = { Text(card.word) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.card_unlink, card.word),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; expanded = true },
                label = { Text(stringResource(R.string.card_link_card)) },
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (matches.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.card_no_cards_to_link)) },
                        onClick = { expanded = false }
                    )
                } else {
                    matches.forEach { card ->
                        DropdownMenuItem(
                            text = { Text(card.word) },
                            onClick = {
                                onLink(card.id)
                                query = ""
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateWarning() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.card_duplicate_warning),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
