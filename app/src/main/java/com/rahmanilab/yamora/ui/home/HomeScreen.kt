package com.rahmanilab.yamora.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Task
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.rahmanilab.yamora.ui.components.YamoraBrandLockup
import com.rahmanilab.yamora.ui.components.YamoraWordmark
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.theme.brandGradientColors

/**
 * The dashboard: daily progress and streak, the Review card, and shortcuts (Reading, and Smart
 * Practice in language workspaces). It is identical in structure for an empty workspace — a welcome
 * card is simply added on top — so a new workspace never looks "different".
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val languageMode = LocalWorkspaceMode.current == WorkspaceMode.LANGUAGE

    Scaffold(
        topBar = {
            TopAppBar(
                // Brand wordmark (cropped art). The art stays left-to-right; the title slot itself mirrors in RTL.
                title = { YamoraWordmark(modifier = Modifier.semantics { heading() }, width = 104.dp, cropped = true) },
                actions = {
                    IconButton(onClick = onOpenWorkspace) {
                        Icon(Icons.Filled.Language, contentDescription = stringResource(R.string.workspace_title))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.workspaceTitle.isNotBlank()) {
                Text(
                    state.workspaceTitle + " · " + stringResource(
                        if (languageMode) R.string.workspace_mode_language else R.string.workspace_mode_general
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!state.loading && !state.hasCards) {
                WelcomeCard(languageMode, onAddCard)
            }

            ProgressCard(
                reviewsToday = state.reviewsToday,
                streak = state.streak,
                dueCount = state.dueCount
            )

            ReviewCard(
                dueCount = state.dueCount,
                newCount = state.newCount,
                onStartReview = onStartReview
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionCard(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = stringResource(R.string.home_reading),
                    onClick = onOpenReading,
                    modifier = Modifier.weight(1f)
                )
                // Vocabulary Smart Practice (and the Writing coach behind it) is language-only.
                if (languageMode) {
                    ActionCard(
                        icon = Icons.Filled.AutoAwesome,
                        title = stringResource(R.string.home_smart_practice),
                        onClick = onOpenPractice,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            FilledTonalButton(onClick = onAddCard, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.home_add_card), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun WelcomeCard(languageMode: Boolean, onAddCard: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            YamoraBrandLockup(
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp),
                width = 200.dp
            )
            Text(
                stringResource(R.string.home_welcome_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                // General (non-language) workspaces are not about vocabulary.
                stringResource(if (languageMode) R.string.home_welcome_message else R.string.home_welcome_message_general),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onAddCard, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.home_add_card))
            }
        }
    }
}

/** Reviews done today, the day streak, and how far through today's due cards you are. */
@Composable
private fun ProgressCard(reviewsToday: Int, streak: Int, dueCount: Int) {
    val goal = reviewsToday + dueCount
    val fraction = if (goal > 0) reviewsToday.toFloat() / goal else 0f
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.home_daily_progress),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(Icons.Filled.Task, reviewsToday.toString(), stringResource(R.string.home_reviews_today), Modifier.weight(1f))
                Metric(Icons.Filled.LocalFireDepartment, streak.toString(), stringResource(R.string.home_day_streak), Modifier.weight(1f))
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@Composable
private fun Metric(icon: ImageVector, value: String, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBadge(icon)
        Column {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun IconBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
    }
}

/** The primary action: a palette-tinted card with today's due/new counts and the Start button. */
@Composable
private fun ReviewCard(dueCount: Int, newCount: Int, onStartReview: () -> Unit) {
    val total = dueCount + newCount
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(brandGradientColors()))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(if (total > 0) R.string.home_review_ready else R.string.home_caught_up),
            style = MaterialTheme.typography.titleLarge,
            color = content
        )
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Count(dueCount, stringResource(R.string.home_due), content)
            Count(newCount, stringResource(R.string.home_new), content)
        }
        Button(onClick = onStartReview, enabled = total > 0, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text(stringResource(R.string.home_start_review), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun Count(count: Int, label: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), style = MaterialTheme.typography.headlineMedium, color = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.8f))
    }
}

/** A tappable shortcut card: tonal icon over a title. */
@Composable
private fun ActionCard(icon: ImageVector, title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ElevatedCard(onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconBadge(icon)
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
    }
}
