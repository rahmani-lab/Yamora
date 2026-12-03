package com.rahmanilab.yamora.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDirection
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora

/** Icon that accompanies a status, so meaning never depends on colour alone. Neutral has none in chips. */
private fun YamoraStatus.icon(): ImageVector? = when (this) {
    YamoraStatus.SUCCESS -> Icons.Filled.CheckCircle
    YamoraStatus.WARNING -> Icons.Filled.Warning
    YamoraStatus.ERROR -> Icons.Filled.Error
    YamoraStatus.INFO, YamoraStatus.NEUTRAL -> Icons.Filled.Info
}

/** Localized spoken label of a status ("Success", "Warning", …); neutral announces nothing extra. */
@Composable
private fun YamoraStatus.label(): String? = when (this) {
    YamoraStatus.SUCCESS -> stringResource(R.string.yamora_status_success)
    YamoraStatus.WARNING -> stringResource(R.string.yamora_status_warning)
    YamoraStatus.ERROR -> stringResource(R.string.yamora_status_error)
    YamoraStatus.INFO -> stringResource(R.string.yamora_status_info)
    YamoraStatus.NEUTRAL -> null
}

/**
 * A compact, non-interactive status label: container + on-container colours from the palette-independent
 * semantic tokens, an icon (except for neutral) and the text. Screen readers hear the text and the
 * localized status ("Warning").
 */
@Composable
fun YamoraStatusChip(
    text: String,
    status: YamoraStatus,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true
) {
    val tone = MaterialTheme.yamora.status(status)
    val statusLabel = status.label()
    val icon = if (showIcon && status != YamoraStatus.NEUTRAL) status.icon() else null
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { if (statusLabel != null) stateDescription = statusLabel },
        shape = RoundedCornerShape(YamoraComponent.Chip.radius),
        color = tone.container,
        contentColor = tone.onContainer
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = YamoraComponent.Chip.minHeight)
                .padding(horizontal = YamoraComponent.Chip.horizontalPadding, vertical = YamoraComponent.Chip.verticalPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(YamoraComponent.Chip.iconSize))
                Spacer(Modifier.width(YamoraComponent.Chip.iconGap))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                color = tone.onContainer
            )
        }
    }
}

/**
 * An inline notice for success, warning, error, info or neutral messages: tinted container with a
 * hairline border, a status icon, an optional bold title, the message and an optional action slot.
 * It is a polite live region, so screen readers announce it when it appears.
 */
@Composable
fun YamoraFeedbackBanner(
    message: String,
    status: YamoraStatus,
    modifier: Modifier = Modifier,
    title: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    val tone = MaterialTheme.yamora.status(status)
    val statusLabel = status.label()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                if (statusLabel != null) stateDescription = statusLabel
            },
        shape = RoundedCornerShape(YamoraComponent.Banner.radius),
        color = tone.container,
        contentColor = tone.onContainer,
        border = BorderStroke(YamoraComponent.Banner.borderWidth, tone.content.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(YamoraComponent.Banner.padding),
            horizontalArrangement = Arrangement.spacedBy(YamoraComponent.Banner.gap),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = status.icon() ?: Icons.Filled.Info,
                contentDescription = null,
                tint = tone.content,
                modifier = Modifier.size(YamoraComponent.Banner.iconSize)
            )
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                        color = tone.onContainer
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = tone.onContainer
                )
            }
            action?.invoke()
        }
    }
}
