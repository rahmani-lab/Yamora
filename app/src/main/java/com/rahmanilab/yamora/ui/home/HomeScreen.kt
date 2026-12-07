package com.rahmanilab.yamora.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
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
 * Home: immediate access to learning, nothing else. Top to bottom: the wordmark (its own compact row), a
 * full-width workspace switcher, the learning "hero" (Due and New side by side with a hairline divider and
 * "Start review", straight on the page; a calm "nothing to review" panel; or the welcome card in an empty
 * workspace), one grouped surface with Reading and Smart Practice (language workspaces), and an outlined
 * "Add a card". No heading, no progress: learning activity lives in Stats.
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
    val hasAdd = state.content is HomeContent.Review || state.content == HomeContent.CaughtUp
    val heroHasPadding = state.content is HomeContent.Review || state.content == HomeContent.Loading
    Scaffold(
        containerColor = colors.canvas,
        // The app shell (YamoraApp) already pads the NavHost by the status bar and the bottom navigation bar.
        // Home's Scaffold must not apply the system-bar insets a second time, which used to cost about a status
        // bar plus a navigation inset of viewport. The only inset Home still handles itself is a display cutout
        // beside the content (landscape), below.
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp)
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter
        ) {
            val gutter = if (maxWidth >= 600.dp) YamoraSpacing.xxl else YamoraSpacing.lg
            // The viewport is exactly what is left after the system bars and the bottom navigation. The content is
            // measured at its compact size first; spare height is then spread over the sections (see HomeSpacing).
            AdaptiveHomeColumn(
                modifier = Modifier.fillMaxSize(),
                rowCount = if (languageMode) 2 else 1,
                heroHasPadding = heroHasPadding,
                hasAddButton = hasAdd
            ) { spacing ->
                HomeBody(
                    state = state,
                    languageMode = languageMode,
                    spacing = spacing,
                    gutter = gutter,
                    onStartReview = onStartReview,
                    onAddCard = onAddCard,
                    onOpenWorkspace = onOpenWorkspace,
                    onOpenPractice = onOpenPractice,
                    onOpenReading = onOpenReading
                )
            }
        }
    }
}

/**
 * Lays Home out in the viewport it is given: the body is measured at the compact spacing, the difference to the
 * viewport height becomes spare height for [HomeSpacing.forSlack], and the body is then composed again with that
 * spacing inside a vertical scroll area. When the content does not fit (small screens, large fonts) the spare height
 * is zero, the spacing is the compact one and the screen scrolls naturally.
 */
@Composable
private fun AdaptiveHomeColumn(
    modifier: Modifier,
    rowCount: Int,
    heroHasPadding: Boolean,
    hasAddButton: Boolean,
    body: @Composable (HomeSpacing) -> Unit
) {
    val scroll = rememberScrollState()
    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val spacing = if (height == Constraints.Infinity) {
            HomeSpacing.Compact
        } else {
            val natural = subcompose(NaturalSlot) { body(HomeSpacing.Compact) }
                .maxOfOrNull { it.measure(Constraints(maxWidth = width)).height } ?: 0
            val slackDp = (height - natural).coerceAtLeast(0).toDp().value
            HomeSpacing.forSlack(slackDp, rowCount, heroHasPadding, hasAddButton)
        }
        val placeables = subcompose(FinalSlot) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { body(spacing) }
        }.map { it.measure(constraints) }
        layout(width, if (height == Constraints.Infinity) placeables.maxOfOrNull { it.height } ?: 0 else height) {
            placeables.forEach { it.place(0, 0) }
        }
    }
}

private object NaturalSlot
private object FinalSlot

@Composable
private fun HomeBody(
    state: HomeUiState,
    languageMode: Boolean,
    spacing: HomeSpacing,
    gutter: Dp,
    onStartReview: () -> Unit,
    onAddCard: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenReading: () -> Unit
) {
    val colors = MaterialTheme.yamora
    Column(
        modifier = Modifier
            .widthIn(max = ContentMaxWidth)
            .fillMaxWidth()
            .padding(start = gutter, end = gutter, top = spacing.top, bottom = spacing.addToBottom)
    ) {
        WordmarkRow(spacing.wordmarkRow)
        Spacer(Modifier.height(spacing.wordmarkToSwitcher))
        WorkspaceSwitcher(state.workspaceTitle, languageMode, spacing.switcherMinHeight, onOpenWorkspace)
        Spacer(Modifier.height(spacing.switcherToHero))

        when (val content = state.content) {
            HomeContent.Loading -> LoadingHero(spacing)
            HomeContent.EmptyWorkspace -> WelcomeCard(languageMode, onAddCard)
            is HomeContent.Review -> ReviewHero(content.dueCount, content.newCount, spacing, onStartReview)
            HomeContent.CaughtUp -> CaughtUpPanel()
        }

        Spacer(Modifier.height(spacing.heroToGrouped))
        // Reading and Smart Practice share one surface. Smart Practice (and the Writing coach behind it) is language-only.
        YamoraCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            ActionRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = stringResource(R.string.home_reading),
                description = stringResource(R.string.home_reading_desc),
                vPad = spacing.rowVPad,
                onClick = onOpenReading
            )
            if (languageMode) {
                HorizontalDivider(modifier = Modifier.padding(start = ActionRowTextInset), color = colors.border)
                ActionRow(
                    icon = Icons.Filled.AutoAwesome,
                    title = stringResource(R.string.home_smart_practice),
                    description = stringResource(R.string.home_practice_desc),
                    vPad = spacing.rowVPad,
                    onClick = onOpenPractice
                )
            }
        }

        // In an empty workspace the welcome card already carries "Add a card"; while loading we do not yet know, so
        // it is not shown then either (it would otherwise appear and vanish).
        if (state.content is HomeContent.Review || state.content == HomeContent.CaughtUp) {
            Spacer(Modifier.height(spacing.groupedToAdd + spacing.addAnchorGap))
            YamoraSecondaryButton(
                onClick = onAddCard,
                text = stringResource(R.string.home_add_card),
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Filled.Add
            )
        }
    }
}

private val ContentMaxWidth = 640.dp

/** The wordmark in its own compact row. The art stays left-to-right; the row itself mirrors in RTL. */
@Composable
private fun WordmarkRow(height: Dp) {
    Box(
        modifier = Modifier.fillMaxWidth().height(height),
        contentAlignment = Alignment.CenterStart
    ) {
        YamoraWordmark(modifier = Modifier.semantics { heading() }, width = 104.dp, cropped = true)
    }
}

/** Full-width switcher: the active workspace's name (or language pair) and an affordance; opens the workspace screen. */
@Composable
private fun WorkspaceSwitcher(title: String, languageMode: Boolean, minHeight: Dp, onClick: () -> Unit) {
    val colors = MaterialTheme.yamora
    val modeLabel = stringResource(if (languageMode) R.string.workspace_mode_language else R.string.workspace_mode_general)
    val workspaces = stringResource(R.string.workspace_title)
    // The mode is not shown (the name says enough) but screen readers still hear it.
    val description = if (title.isBlank()) "$workspaces, $modeLabel" else "$workspaces: $title, $modeLabel"
    // A normal language pair is one line; a long name wraps to two lines then ellipsizes, and is never cut once
    // the user has enlarged the font.
    val maxLines = if (LocalDensity.current.fontScale >= LargeTextFontScale) Int.MAX_VALUE else 2
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(YamoraRadius.control),
        color = colors.surfaceSoft,
        border = BorderStroke(YamoraSize.borderHairline, colors.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = YamoraSpacing.md, vertical = YamoraSpacing.xs + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)
        ) {
            Icon(Icons.Filled.Language, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(YamoraIconSize.compact))
            Box(modifier = Modifier.weight(1f)) {
                if (title.isBlank()) {
                    Placeholder(width = 120.dp, height = 14.dp)
                } else {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        color = colors.textPrimary,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(YamoraIconSize.compact))
        }
    }
}

private const val LargeTextFontScale = 1.3f

/**
 * The learning hero, straight on the page (no card, no nested backgrounds): Due and New side by side with a
 * hairline divider, and the one primary action beneath them.
 */
@Composable
private fun ReviewHero(dueCount: Int, newCount: Int, spacing: HomeSpacing, onStartReview: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.heroVPad),
        verticalArrangement = Arrangement.spacedBy(spacing.countsToStart)
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            CountColumn(dueCount, stringResource(R.string.home_due), spacing.prominentCounts, Modifier.weight(1f))
            CountDivider()
            CountColumn(newCount, stringResource(R.string.home_new), spacing.prominentCounts, Modifier.weight(1f))
        }
        YamoraPrimaryButton(
            onClick = onStartReview,
            text = stringResource(R.string.home_start_review),
            modifier = Modifier.fillMaxWidth().heightIn(min = spacing.startMinHeight),
            leadingIcon = Icons.Filled.PlayArrow
        )
    }
}

@Composable
private fun CountColumn(count: Int, label: String, prominent: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.yamora
    Column(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$label, $count" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Latin digits in every locale, as the app shows them today.
        Text(
            count.toString(),
            // The same numeral role as before, or the next larger existing role when the viewport has room to spare.
            style = if (prominent) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineLarge,
            color = colors.textPrimary,
            softWrap = false
        )
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
    }
}

@Composable
private fun CountDivider() {
    Box(
        Modifier
            .fillMaxHeight(0.75f)
            .width(YamoraSize.borderHairline)
            .background(MaterialTheme.yamora.border)
    )
}

/** Cards exist but none is due or new: a quiet, positive statement. No button, no zero counts. */
@Composable
private fun CaughtUpPanel() {
    val success = MaterialTheme.yamora.success
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(YamoraRadius.card),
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
    YamoraCard(modifier = Modifier.fillMaxWidth(), tone = YamoraCardTone.Elevated) {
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

/** Numbers are not known yet: neutral placeholders, announced as "Loading", never zeros. Same height as the real hero. */
@Composable
private fun LoadingHero(spacing: HomeSpacing) {
    val colors = MaterialTheme.yamora
    val loading = stringResource(R.string.home_loading)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.heroVPad)
            .semantics(mergeDescendants = true) { contentDescription = loading },
        verticalArrangement = Arrangement.spacedBy(spacing.countsToStart)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(if (spacing.prominentCounts) LoadingCountsHeight + 2.dp else LoadingCountsHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlaceholderCount(Modifier.weight(1f))
            CountDivider()
            PlaceholderCount(Modifier.weight(1f))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(spacing.startMinHeight)
                .background(colors.surfaceSoft, RoundedCornerShape(YamoraRadius.control))
        )
    }
}

/** 44 dp numeral line plus 22 dp label line, as in a real count. */
private val LoadingCountsHeight = 66.dp

@Composable
private fun PlaceholderCount(modifier: Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(YamoraSpacing.sm, Alignment.CenterVertically)
    ) {
        Placeholder(width = 48.dp, height = 30.dp)
        Placeholder(width = 36.dp, height = 14.dp)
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

/** A tappable row of the grouped surface: tonal icon, title, one line of description and a chevron (mirrored in RTL). */
@Composable
private fun ActionRow(icon: ImageVector, title: String, description: String, vPad: Dp, onClick: () -> Unit) {
    val colors = MaterialTheme.yamora
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ActionRowMinHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = YamoraSpacing.lg, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YamoraSpacing.md)
    ) {
        Box(
            modifier = Modifier
                .size(ActionIconTile)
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

private val ActionRowMinHeight = 64.dp
private val ActionIconTile = 40.dp

/** Where the row text starts: row padding + icon tile + gap. The divider between rows starts here. */
private val ActionRowTextInset = YamoraSpacing.lg + ActionIconTile + YamoraSpacing.md
