package com.rahmanilab.yamora.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent
import com.rahmanilab.yamora.ui.theme.yamora

private val ButtonShape = RoundedCornerShape(YamoraComponent.Button.radius)
private val ButtonPadding = PaddingValues(
    horizontal = YamoraComponent.Button.horizontalPadding,
    vertical = YamoraComponent.Button.verticalPadding
)

@Composable
private fun ButtonContent(text: String, leadingIcon: ImageVector?, loading: Boolean) {
    if (loading) {
        CircularProgressIndicator(
            modifier = Modifier.size(YamoraComponent.Button.iconSize),
            strokeWidth = 2.dp,
            color = LocalContentColor.current
        )
        Spacer(Modifier.width(YamoraComponent.Button.iconGap))
    } else if (leadingIcon != null) {
        Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(YamoraComponent.Button.iconSize))
        Spacer(Modifier.width(YamoraComponent.Button.iconGap))
    }
    Text(text = text, style = MaterialTheme.typography.labelLarge)
}

/**
 * The primary action: filled with the brand accent, flat, at least 48 dp tall, 12 dp corners (not a
 * pill). While [loading] the label stays, a small spinner appears, taps are ignored and screen
 * readers hear "Loading".
 */
@Composable
fun YamoraPrimaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val colors = MaterialTheme.yamora
    val loadingLabel = stringResource(R.string.yamora_state_loading)
    Button(
        onClick = { if (!loading) onClick() },
        modifier = modifier
            .heightIn(min = YamoraComponent.Button.minHeight)
            .semantics { if (loading) stateDescription = loadingLabel },
        enabled = enabled,
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.disabledContainer,
            disabledContentColor = colors.disabledContent
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = ButtonPadding
    ) { ButtonContent(text, leadingIcon, loading) }
}

/**
 * The secondary action: transparent with a hairline outline and accent label. Same size, shape and
 * states as [YamoraPrimaryButton], so the two read as a clear primary / secondary pair.
 */
@Composable
fun YamoraSecondaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val colors = MaterialTheme.yamora
    val scheme = MaterialTheme.colorScheme
    val loadingLabel = stringResource(R.string.yamora_state_loading)
    OutlinedButton(
        onClick = { if (!loading) onClick() },
        modifier = modifier
            .heightIn(min = YamoraComponent.Button.minHeight)
            .semantics { if (loading) stateDescription = loadingLabel },
        enabled = enabled,
        shape = ButtonShape,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = colors.accent,
            disabledContentColor = colors.disabledContent
        ),
        border = BorderStroke(
            width = YamoraComponent.Button.borderWidth,
            color = if (enabled) scheme.outline else colors.disabledContainer
        ),
        contentPadding = ButtonPadding
    ) { ButtonContent(text, leadingIcon, loading) }
}
