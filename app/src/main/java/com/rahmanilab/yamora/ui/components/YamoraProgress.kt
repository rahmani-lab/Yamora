package com.rahmanilab.yamora.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextDirection
import com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent
import com.rahmanilab.yamora.ui.theme.yamora

/**
 * A linear progress bar: 6 dp, rounded ends, hairline-tone track. [progress] in 0..1 draws a
 * determinate bar (screen readers get the percentage from Material's progress semantics); `null`
 * draws an indeterminate one. The optional [label] and [valueLabel] (for example "12 / 20") are real
 * text, so progress is never conveyed by the bar alone.
 */
@Composable
fun YamoraProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier,
    label: String? = null,
    valueLabel: String? = null,
    color: Color = MaterialTheme.yamora.accent
) {
    val colors = MaterialTheme.yamora
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(YamoraComponent.Progress.labelGap)) {
        if (label != null || valueLabel != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                        color = colors.textSecondary
                    )
                }
                if (valueLabel != null) {
                    Text(
                        text = valueLabel,
                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                        color = colors.textPrimary
                    )
                }
            }
        }
        val barModifier = Modifier.fillMaxWidth().height(YamoraComponent.Progress.height)
        if (progress == null) {
            LinearProgressIndicator(modifier = barModifier, color = color, trackColor = colors.border, strokeCap = StrokeCap.Round)
        } else {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = barModifier,
                color = color,
                trackColor = colors.border,
                strokeCap = StrokeCap.Round
            )
        }
    }
}
