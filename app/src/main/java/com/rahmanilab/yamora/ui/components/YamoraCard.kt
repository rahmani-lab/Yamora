package com.rahmanilab.yamora.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent
import com.rahmanilab.yamora.ui.theme.yamora

/** Which surface tier a [YamoraCard] uses. */
enum class YamoraCardTone {
    /** The soft card tier (Indigo Mist with the Indigo Mist palette). The default for ordinary content. */
    Soft,

    /** The crisp elevated tier (white on Clean Light): for the one card that should stand out on a soft page. */
    Elevated
}

/**
 * The foundation card: a flat tonal surface with a hairline border, no shadow. Stateless and free of
 * business logic. Pass [onClick] to make it interactive (ripple, focus and click semantics come from
 * Material's `Surface`); pass [selected] to make it a selectable item (accent border plus the
 * `selected` accessibility state, so selection is never colour-only).
 */
@Composable
fun YamoraCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    tone: YamoraCardTone = YamoraCardTone.Soft,
    selected: Boolean? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(YamoraComponent.Card.padding),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.yamora
    val container = if (tone == YamoraCardTone.Soft) colors.surfaceSoft else colors.surface
    val isSelected = selected == true
    val border = BorderStroke(
        width = if (isSelected) YamoraComponent.Card.borderWidthSelected else YamoraComponent.Card.borderWidth,
        color = if (isSelected) colors.accent else colors.border
    )
    val shape = RoundedCornerShape(YamoraComponent.Card.radius)
    val contentColor = if (enabled) colors.textPrimary else colors.textDisabled
    val semanticsModifier = if (selected != null) modifier.semantics { this.selected = selected } else modifier
    val body: @Composable () -> Unit = {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = semanticsModifier,
            enabled = enabled,
            shape = shape,
            color = container,
            contentColor = contentColor,
            border = border,
            content = body
        )
    } else {
        Surface(
            modifier = semanticsModifier,
            shape = shape,
            color = container,
            contentColor = contentColor,
            border = border,
            content = body
        )
    }
}
