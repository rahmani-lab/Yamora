package com.rahmanilab.yamora.ui.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import com.rahmanilab.yamora.R
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.background
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.model.AppSettings
import com.rahmanilab.yamora.tts.PronunciationManager
import com.rahmanilab.yamora.domain.model.ReviewMode
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.components.ChipFlowRow
import com.rahmanilab.yamora.ui.components.LabelValueRow
import com.rahmanilab.yamora.ui.components.PronunciationButton
import com.rahmanilab.yamora.ui.components.RatingButtonsRow
import com.rahmanilab.yamora.ui.components.SectionHeader
import com.rahmanilab.yamora.ui.components.SlowPlayButton
import com.rahmanilab.yamora.ui.rememberAppContainer
import com.rahmanilab.yamora.util.TextUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onExit: () -> Unit,
    viewModel: ReviewViewModel = viewModel(factory = ReviewViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val container = rememberAppContainer()
    // GENERAL workspaces are plain Q&A: no pronunciation controls, phonetics or auto-play.
    val generalMode = LocalWorkspaceMode.current == WorkspaceMode.GENERAL
    val settings by container.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = AppSettings())

    fun play(word: String, code: String, slow: Boolean = false) {
        val locale = PronunciationManager.resolveTtsLocale(code, settings.ttsAccent)
        if (slow) {
            container.pronunciationManager.speakSlow(word, locale, settings.selectedVoice, settings.speechRate)
        } else {
            container.pronunciationManager.speak(word, locale, settings.selectedVoice, settings.speechRate)
        }
    }

    DisposableEffect(Unit) {
        onDispose { container.pronunciationManager.stop() }
    }

    // Auto-play the word once, when it becomes visible for the current card.
    var lastPlayedId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.current?.card?.id, state.isRevealed, state.mode, state.autoPlay, generalMode) {
        val card = state.current?.card ?: return@LaunchedEffect
        val wordVisible = when (state.mode) {
            ReviewMode.FRONT_TO_BACK -> true
            else -> state.isRevealed
        }
        if (state.autoPlay && !generalMode && wordVisible && lastPlayedId != card.id) {
            lastPlayedId = card.id
            play(card.word, card.languageCode)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val only = state.deckOnlyName
                    if (only == null) Text(stringResource(R.string.review_title))
                    else Column {
                        // M2: the session header names the deck, "this deck only" (its sub-decks are not studied).
                        Text(stringResource(R.string.review_title))
                        Text(
                            stringResource(R.string.review_deck_only_subtitle, androidx.core.text.BidiFormatter.getInstance().unicodeWrap(only)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("review-deck-only")
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.review_exit_cd))
                    }
                },
                actions = {
                    ModeMenu(current = state.mode, onSelect = viewModel::setMode)
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.finished -> SessionSummaryView(
                    summary = state.summary,
                    onDone = onExit,
                    onStudyMore = viewModel::start,
                    modifier = Modifier.align(Alignment.Center)
                )
                state.current != null -> ActiveReview(
                    state = state,
                    onReveal = viewModel::reveal,
                    onRate = viewModel::rate,
                    onTypedChange = viewModel::setTypedAnswer,
                    onCheck = viewModel::checkTypedAnswer,
                    onPlay = { play(it.card.word, it.card.languageCode) },
                    onPlaySlow = { play(it.card.word, it.card.languageCode, slow = true) }
                )
            }
        }
    }
}

@Composable
private fun ActiveReview(
    state: ReviewUiState,
    onReveal: () -> Unit,
    onRate: (com.rahmanilab.yamora.domain.model.Rating) -> Unit,
    onTypedChange: (String) -> Unit,
    onCheck: () -> Unit,
    onPlay: (CardWithDetails) -> Unit,
    onPlaySlow: (CardWithDetails) -> Unit
) {
    val card = state.current ?: return
    val total = state.reviewedCount + state.remaining
    val progress = if (total > 0) state.reviewedCount.toFloat() / total else 0f

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.review_progress, state.reviewedCount, state.remaining),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
        )

        val revealable = !state.isRevealed && state.mode != ReviewMode.TYPING
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .let { if (revealable) it.clickable(onClick = onReveal) else it }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!state.isRevealed) {
                    // Free-form cards have no example sentences, so cloze falls back to front→back.
                    val effectiveMode =
                        if (state.mode == ReviewMode.CLOZE && card.card.examples.isEmpty()) {
                            ReviewMode.FRONT_TO_BACK
                        } else {
                            state.mode
                        }
                    when (effectiveMode) {
                        ReviewMode.FRONT_TO_BACK ->
                            WordSide(card, state.showPhonetic, onPlay, onPlaySlow)
                        ReviewMode.BACK_TO_FRONT, ReviewMode.TYPING ->
                            MeaningPrompt(card)
                        ReviewMode.CLOZE ->
                            ClozePrompt(card)
                    }
                } else {
                    if (state.mode == ReviewMode.TYPING) {
                        CorrectnessBanner(state.answerCorrect == true, card.card.word, state.typedAnswer)
                    }
                    WordSide(card, showPhonetic = true, onPlay = onPlay, onPlaySlow = onPlaySlow)
                    HorizontalDivider()
                    DetailsSide(card)
                }
            }
        }

        Box(modifier = Modifier.padding(top = 12.dp)) {
            if (state.isRevealed) {
                RatingButtonsRow(intervals = state.intervals, onRate = onRate)
            } else if (state.mode == ReviewMode.TYPING) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.typedAnswer,
                        onValueChange = onTypedChange,
                        label = { Text(stringResource(R.string.review_type_word)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = onCheck,
                        enabled = state.typedAnswer.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.review_check)) }
                }
            } else {
                Button(onClick = onReveal, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.review_show_answer))
                }
            }
        }
    }
}

@Composable
private fun WordSide(
    card: CardWithDetails,
    showPhonetic: Boolean,
    onPlay: (CardWithDetails) -> Unit,
    onPlaySlow: (CardWithDetails) -> Unit
) {
    val general = LocalWorkspaceMode.current == WorkspaceMode.GENERAL
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Each text is aligned by its own script, so Persian/Arabic and Latin/CJK mix cleanly.
        Text(
            text = card.card.word,
            style = MaterialTheme.typography.headlineLarge.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        // General (Q&A) workspaces: just the question — no POS/phonetic, speaker or hints.
        if (general) return@Column
        val subtitle = buildString {
            if (card.card.partOfSpeech.isNotBlank()) append(card.card.partOfSpeech)
            if (showPhonetic && card.card.phonetic.isNotBlank()) {
                if (isNotEmpty()) append("  ·  ")
                append(card.card.phonetic)
            }
        }
        // Pronunciation bar: part of speech · phonetic, with play / slow-play on the end side.
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onPlay(card) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.reading_pronounce),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { onPlaySlow(card) }) {
                    Icon(
                        Icons.Filled.SlowMotionVideo,
                        contentDescription = stringResource(R.string.pronunciation_play_slow),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (card.card.pronunciationHint.isNotBlank()) {
            Text(
                text = card.card.pronunciationHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MeaningPrompt(card: CardWithDetails) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = card.card.meaning,
            style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        if (card.card.englishDefinition.isNotBlank()) {
            Text(
                text = card.card.englishDefinition,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ClozePrompt(card: CardWithDetails) {
    val example = card.card.examples.firstOrNull()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (example != null) {
            Text(
                text = TextUtils.clozeBlank(example.text, card.card.word),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            if (card.card.meaning.isNotBlank()) {
                Text(
                    text = card.card.meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Text(
                text = card.card.meaning,
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.review_recall_word),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetailsSide(card: CardWithDetails) {
    val c = card.card
    val content = TextDirection.Content
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        // Translation / meaning and the source-language definition, as two separate cards.
        if (c.meaning.isNotBlank()) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = c.meaning,
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = content),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
        if (c.englishDefinition.isNotBlank()) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.card_english_definition),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(c.englishDefinition, style = MaterialTheme.typography.bodyMedium.copy(textDirection = content))
                }
            }
        }

        if (c.imageUri != null) {
            AsyncImage(
                model = c.imageUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
        }

        if (c.examples.isNotEmpty()) {
            SectionHeader(stringResource(R.string.card_examples))
            c.examples.forEach { example -> ExampleCallout(example.text, example.translation) }
        }

        if (c.synonyms.isNotEmpty()) {
            LabelValueRow(stringResource(R.string.card_synonyms) + ":", c.synonyms.joinToString(", "))
        }
        if (c.antonyms.isNotEmpty()) {
            LabelValueRow(stringResource(R.string.card_antonyms) + ":", c.antonyms.joinToString(", "))
        }
        if (c.collocations.isNotEmpty()) {
            SectionHeader(stringResource(R.string.card_collocations))
            ChipFlowRow(items = c.collocations)
        }
        if (c.wordForms.isNotEmpty()) {
            SectionHeader(stringResource(R.string.card_word_forms))
            ChipFlowRow(items = c.wordForms.map { "${it.label}: ${it.form}" })
        }
        if (c.notes.isNotBlank()) {
            LabelValueRow(stringResource(R.string.review_note) + ":", c.notes)
        }
        if (c.source.isNotBlank()) {
            LabelValueRow(stringResource(R.string.review_source) + ":", c.source)
        }
        if (card.tags.isNotEmpty()) {
            ChipFlowRow(
                items = card.tags.map { it.name },
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

/** An example sentence as a callout: a coloured bar on the start side, the sentence, its translation. */
@Composable
private fun ExampleCallout(text: String, translation: String) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            if (translation.isNotBlank()) {
                Text(
                    translation,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CorrectnessBanner(correct: Boolean, answer: String, typed: String) {
    val color = if (correct) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer
    val onColor = if (correct) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer
    Surface(color = color, contentColor = onColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(if (correct) R.string.practice_correct else R.string.practice_not_quite),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (!correct) {
                Text(stringResource(R.string.review_you_typed, typed), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.practice_answer, answer), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@StringRes
private fun reviewModeLabel(mode: ReviewMode): Int = when (mode) {
    ReviewMode.FRONT_TO_BACK -> R.string.review_mode_front_to_back
    ReviewMode.BACK_TO_FRONT -> R.string.review_mode_back_to_front
    ReviewMode.TYPING -> R.string.review_type_word
    ReviewMode.CLOZE -> R.string.review_mode_cloze
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeMenu(current: ReviewMode, onSelect: (ReviewMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.review_mode_cd))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        ReviewMode.entries.forEach { mode ->
            DropdownMenuItem(
                text = { Text(stringResource(reviewModeLabel(mode))) },
                trailingIcon = {
                    if (mode == current) Icon(Icons.Filled.Check, contentDescription = null)
                },
                onClick = {
                    onSelect(mode)
                    expanded = false
                }
            )
        }
    }
}

@Composable
private fun SessionSummaryView(
    summary: SessionSummary?,
    onDone: () -> Unit,
    onStudyMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    summary ?: return
    ElevatedCard(modifier = modifier.padding(24.dp)) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.review_session_complete), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.review_summary_line, summary.reviewed, summary.accuracyPercent),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(R.string.review_summary_ratings, summary.again, summary.hard, summary.good, summary.easy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_done)) }
            androidx.compose.material3.OutlinedButton(
                onClick = onStudyMore,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.review_study_more)) }
        }
    }
}
