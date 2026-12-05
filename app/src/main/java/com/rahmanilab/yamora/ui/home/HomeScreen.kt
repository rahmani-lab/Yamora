package com.rahmanilab.yamora.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.components.YamoraBrandLockup
import com.rahmanilab.yamora.ui.components.YamoraCard
import com.rahmanilab.yamora.ui.components.YamoraCardTone
import com.rahmanilab.yamora.ui.components.YamoraPrimaryButton
import com.rahmanilab.yamora.ui.components.YamoraSecondaryButton
import com.rahmanilab.yamora.ui.components.YamoraWordmark
import com.rahmanilab.yamora.ui.theme.tokens.YamoraIconSize
import com.rahmanilab.yamora.ui.theme.tokens.YamoraRadius
import com.rahmanilab.yamora.ui.theme.tokens.YamoraSize
import com.rahmanilab.yamora.ui.theme.tokens.YamoraSpacing
import com.rahmanilab.yamora.ui.theme.yamora

/**
 * Home: immediate access to learning, nothing else. Top to bottom: the wordmark, the workspace
 * switcher, a contextual heading, the primary learning card (Due and New with "Start review", a calm
 * "nothing to review" panel, or the welcome card in an empty workspace), Reading, Smart Practice
 * (language workspaces) and a secondary "Add a card". Learning activity and progress live in Stats.
 */
@Composable
fun HomeScreen(
    onStartReview: () -> Unit,
    onAddCard: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenReading: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreenContent(
        state = state,
        languageMode = LocalWorkspaceMode.current == WorkspaceMode.LANGUAGE,
        onStartReview = onStartReview,
        onAddCard = onAddCard,
        onOpenWorkspace = onOpenWorkspace,
        onOpenPractice = onOpenPractice,
        onOpenReading = onOpenReading
    )
}

/** Stateless Home, driven only by [state]; this is what the previews and the screen share. */
@Composable
internal fun HomeScreenContent(
    state: HomeUiState,
    languageMode: Boolean,
    onStartReview: () -> Unit,
    onAddCard: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenReading: () -> Unit
) {
    val colors = MaterialTheme.yamora
    Scaffold(containerColor = colors.canvas) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val gutter = if (maxWidth >= 600.dp) YamoraSpacing.xxl else YamoraSpacing.lg
            Column(
                modifier = Modifier
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = gutter, end = gutter, top = YamoraSpacing.xs, bottom = YamoraSpacing.md),
                verticalArrangement = Arrangement.spacedBy(YamoraSpacing.md)
            ) {
                HomeHeader(state.workspaceTitle, languageMode, onOpenWorkspace)

                ContextHeading(state.content)

                when (val content = state.content) {
                    HomeContent.Loading -> LoadingCard()
                    HomeContent.EmptyWorkspace -> WelcomeCard(languageMode, onAddCard)
                    is HomeContent.Review -> ReviewCard(content.dueCount, content.newCount, onStartReview)
                    HomeContent.CaughtUp -> CaughtUpPanel()
                }

                ActionRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = stringResource(R.string.home_reading),
                    description = stringResource(R.string.home_reading_desc),
                    onClick = onOpenReading
                )
                // Vocabulary Smart Practice (and the Writing coach behind it) is language-only.
                if (languageMode) {
                    ActionRow(
                        icon = Icons.Filled.AutoAwesome,
                        title = stringResource(R.string.home_smart_practice),
                        description = stringResource(R.string.home_practice_desc),
                        onClick = onOpenPractice
                    )
                }

                // In an empty workspace the welcome card already carries "Add a card"; while loading we do not
                // yet know, so it is not shown then either (it would otherwise appear and vanish).
                if (state.content is HomeContent.Review || state.content == HomeContent.CaughtUp) {
                    YamoraSecondaryButton(
                        onClick = onAddCard,
                        text = stringResource(R.string.home_add_card),
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = Icons.Filled.Add
                    )
                }
            }
        }
    }
}

private val ContentMaxWidth = 640.dp

/**
 * The header: the wordmark and, on the same row, the compact workspace chip. At large font scales the chip
 * moves under the wordmark and takes the full width, so long workspace names have room.
 */
@Composable
private fun HomeHeader(title: String, languageMode: Boolean, onOpenWorkspace: () -> Unit) {
    val largeText = LocalDensity.current.fontScale >= StackHeaderFontScale
    // Brand wordmark (cropped art). The art stays left-to-right; the slot itself mirrors in RTL.
    val wordmark: @Composable () -> Unit = { YamoraWordmark(modifier = Modifier.semantics { heading() }, width = 104.dp, cropped = true) }
    if (largeText) {
        Column(verticalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)) {
            Box(Modifier.heightIn(min = YamoraSize.minTouchTarget), contentAlignment = Alignment.CenterStart) { wordmark() }
            WorkspaceChip(title, languageMode, onOpenWorkspace, expandedText = true)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)
        ) {
            wordmark()
            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                WorkspaceChip(title, languageMode, onOpenWorkspace, expandedText = false)
            }
        }
    }
}

private const val StackHeaderFontScale = 1.3f

/** Compact tappable chip: the active workspace and its mode; opens the workspace screen. About 48 dp tall. */
@Composable
private fun WorkspaceChip(title: String, languageMode: Boolean, onClick: () -> Unit, expandedText: Boolean) {
    val colors = MaterialTheme.yamora
    val modeLabel = stringResource(if (languageMode) R.string.workspace_mode_language else R.string.workspace_mode_general)
    val workspaces = stringResource(R.string.workspace_title)
    val description = if (title.isBlank()) "$workspaces, $modeLabel" else "$workspaces: $title, $modeLabel"
    Surface(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = YamoraSize.minTouchTarget)
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(YamoraRadius.control),
        color = colors.surfaceSoft,
        border = BorderStroke(YamoraSize.borderHairline, colors.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = YamoraSpacing.md, vertical = YamoraSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.sm)
        ) {
            Icon(Icons.Filled.Language, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(YamoraIconSize.compact))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                if (title.isBlank()) {
                    Placeholder(width = 96.dp, height = 14.dp)
                } else {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        color = colors.textPrimary,
                        // Long names wrap to two lines then ellipsize; with large text nothing is cut.
                        maxLines = if (expandedText) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(modeLabel, style = MaterialTheme.typography.labelMedium, color = colors.accentText)
            }
            Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(YamoraIconSize.compact))
        }
    }
}

/** One calm heading chosen from the state alone, using the existing strings. */
@Composable
private fun ContextHeading(content: HomeContent) {
    if (content == HomeContent.Loading) {
        Placeholder(width = 220.dp, height = 28.dp)
        return
    }
    val text = when (content) {
        HomeContent.EmptyWorkspace -> R.string.home_welcome_title
        is HomeContent.Review -> R.string.home_review_ready
        else -> R.string.home_caught_up
    }
    Text(
        stringResource(text),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.yamora.textPrimary,
        modifier = Modifier.semantics { heading() }
    )
}

/** The primary learning card: Due and New, and the one action that starts the review. */
@Composable
private fun ReviewCard(dueCount: Int, newCount: Int, onStartReview: () -> Unit) {
    YamoraCard(
        modifier = Modifier.fillMaxWidth(),
        tone = YamoraCardTone.Elevated
    ) {
        CountTiles(
            first = { modifier -> CountTile(dueCount, stringResource(R.string.home_due), modifier) },
            second = { modifier -> CountTile(newCount, stringResource(R.string.home_new), modifier) }
        )
        YamoraPrimaryButton(
            onClick = onStartReview,
            text = stringResource(R.string.home_start_review),
            modifier = Modifier.fillMaxWidth().padding(top = YamoraSpacing.md),
            leadingIcon = Icons.Filled.PlayArrow
        )
    }
}

/** Two tiles side by side; stacked once the system font scale is large enough that numbers would not fit. */
@Composable
private fun CountTiles(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale >= StackTilesFontScale) {
        Column(verticalArrangement = Arrangement.spacedBy(YamoraSpacing.md)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

private const val StackTilesFontScale = 1.6f

@Composable
private fun CountTile(count: Int, label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.yamora
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$label, $count" },
        shape = RoundedCornerShape(YamoraRadius.control),
        color = colors.surfaceSoft
    ) {
        Column(modifier = Modifier.padding(horizontal = YamoraSpacing.lg, vertical = YamoraSpacing.xs + 2.dp)) {
            // Latin digits in every locale, as the app shows them today.
            Text(count.toString(), style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary)
            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        }
    }
}

/** Cards exist but none is due or new: a quiet, positive statement. No button, no zero counts. */
@Composable
private fun CaughtUpPanel() {
    val success = MaterialTheme.yamora.success
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(YamoraRadius.panel),
        color = success.container
    ) {
        Row(
            modifier = Modifier.padding(YamoraSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = success.content, modifier = Modifier.size(YamoraIconSize.prominent))
            Text(
                stringResource(R.string.home_nothing_to_review),
                style = MaterialTheme.typography.titleMedium,
                color = success.onContainer
            )
        }
    }
}

/** Empty workspace: the brand lockup, one sentence and the one "Add a card". */
@Composable
private fun WelcomeCard(languageMode: Boolean, onAddCard: () -> Unit) {
    YamoraCard(
        modifier = Modifier.fillMaxWidth(),
        tone = YamoraCardTone.Elevated
    ) {
        YamoraBrandLockup(
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = YamoraSpacing.sm),
            width = 160.dp
        )
        Text(
            // General (non-language) workspaces are not about vocabulary.
            stringResource(if (languageMode) R.string.home_welcome_message else R.string.home_welcome_message_general),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.yamora.textSecondary,
            textAlign = TextAlign.Start
        )
        YamoraPrimaryButton(
            onClick = onAddCard,
            text = stringResource(R.string.home_add_card),
            modifier = Modifier.fillMaxWidth().padding(top = YamoraSpacing.md),
            leadingIcon = Icons.Filled.Add
        )
    }
}

/** Numbers are not known yet: neutral placeholders, announced as "Loading", never zeros. */
@Composable
private fun LoadingCard() {
    val colors = MaterialTheme.yamora
    val loading = stringResource(R.string.home_loading)
    YamoraCard(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = loading },
        tone = YamoraCardTone.Elevated
    ) {
        CountTiles(
            first = { modifier -> PlaceholderTile(modifier) },
            second = { modifier -> PlaceholderTile(modifier) }
        )
        Box(
            modifier = Modifier
                .padding(top = YamoraSpacing.md)
                .fillMaxWidth()
                .height(YamoraSize.buttonHeight)
                .background(colors.surfaceSoft, RoundedCornerShape(YamoraRadius.control))
        )
    }
}

@Composable
private fun PlaceholderTile(modifier: Modifier) {
    // Same height as a real tile (44 dp numeral line + 22 dp label line + 12 dp padding) so the card does not jump.
    Surface(modifier = modifier.height(78.dp), shape = RoundedCornerShape(YamoraRadius.control), color = MaterialTheme.yamora.surfaceSoft) {
        Column(
            modifier = Modifier.padding(horizontal = YamoraSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(YamoraSpacing.sm, Alignment.CenterVertically)
        ) {
            Placeholder(width = 56.dp, height = 30.dp)
            Placeholder(width = 40.dp, height = 14.dp)
        }
    }
}

@Composable
private fun Placeholder(width: Dp, height: Dp) {
    Box(
        Modifier
            .size(width = width, height = height)
            .background(MaterialTheme.yamora.border, RoundedCornerShape(YamoraRadius.small))
    )
}

/** A full-width tappable row: tonal icon, title, one line of description and a chevron (mirrored in RTL). */
@Composable
private fun ActionRow(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    val colors = MaterialTheme.yamora
    YamoraCard(
        modifier = Modifier.fillMaxWidth().heightIn(min = ActionRowMinHeight),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = YamoraSpacing.lg, vertical = YamoraSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)) {
            Box(
                modifier = Modifier
                    .size(YamoraSize.minTouchTarget - YamoraSpacing.sm)
                    .background(colors.accentContainer, RoundedCornerShape(YamoraRadius.control)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = colors.onAccentContainer, modifier = Modifier.size(YamoraIconSize.standard))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
        }
    }
}

private val ActionRowMinHeight = 72.dp
