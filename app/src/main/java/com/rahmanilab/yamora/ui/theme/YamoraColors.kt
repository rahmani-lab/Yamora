package com.rahmanilab.yamora.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.rahmanilab.yamora.ui.theme.tokens.StatusTone
import com.rahmanilab.yamora.ui.theme.tokens.YamoraAlpha
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatusTokens

/**
 * Semantic colour roles on top of the Material [ColorScheme]: surface tiers, text roles, borders,
 * the brand accent, selection / disabled states and the palette-independent status and review-grade
 * colours. Components read these instead of hard-coded colours, so every palette × surface
 * combination stays consistent.
 */
@Immutable
data class YamoraColors(
    /** Page background (Cloud on Clean Light). */
    val canvas: Color,
    /** Crisp, elevated surface (pure white on Clean Light). */
    val surface: Color,
    /** Soft card surface (Indigo Mist on Clean Light with the Indigo Mist palette). */
    val surfaceSoft: Color,
    /** Hairline border / separator. */
    val border: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    /** The brand accent (Yamora Indigo) for actions, links and selection. */
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    /** Selected state: container and the content drawn on it. */
    val selectedContainer: Color,
    val onSelectedContainer: Color,
    val disabledContent: Color,
    val disabledContainer: Color,
    val success: StatusTone,
    val warning: StatusTone,
    val error: StatusTone,
    val info: StatusTone,
    val neutral: StatusTone,
    /** Again / Hard / Good / Easy, independent of the palette. */
    val srs: SrsColors,
    val dark: Boolean
) {
    fun status(status: YamoraStatus): StatusTone = when (status) {
        YamoraStatus.SUCCESS -> success
        YamoraStatus.WARNING -> warning
        YamoraStatus.ERROR -> error
        YamoraStatus.INFO -> info
        YamoraStatus.NEUTRAL -> neutral
    }
}

/** Derives the semantic roles from the resolved [scheme]. Pure, so it is unit-tested for every palette × surface. */
fun yamoraColors(scheme: ColorScheme, dark: Boolean): YamoraColors = YamoraColors(
    canvas = scheme.background,
    surface = scheme.surface,
    surfaceSoft = scheme.surfaceVariant,
    border = scheme.outlineVariant,
    divider = scheme.outlineVariant.copy(alpha = YamoraAlpha.DIVIDER),
    textPrimary = scheme.onSurface,
    textSecondary = scheme.onSurfaceVariant,
    textDisabled = scheme.onSurface.copy(alpha = YamoraAlpha.DISABLED_CONTENT),
    accent = scheme.primary,
    onAccent = scheme.onPrimary,
    accentContainer = scheme.primaryContainer,
    onAccentContainer = scheme.onPrimaryContainer,
    selectedContainer = scheme.primaryContainer,
    onSelectedContainer = scheme.onPrimaryContainer,
    disabledContent = scheme.onSurface.copy(alpha = YamoraAlpha.DISABLED_CONTENT),
    disabledContainer = scheme.onSurface.copy(alpha = YamoraAlpha.DISABLED_CONTAINER),
    success = YamoraStatusTokens.tone(YamoraStatus.SUCCESS, dark),
    warning = YamoraStatusTokens.tone(YamoraStatus.WARNING, dark),
    error = YamoraStatusTokens.tone(YamoraStatus.ERROR, dark),
    info = YamoraStatusTokens.tone(YamoraStatus.INFO, dark),
    neutral = YamoraStatusTokens.tone(YamoraStatus.NEUTRAL, dark),
    srs = if (dark) SrsColors.Dark else SrsColors.Light,
    dark = dark
)

val LocalYamoraColors = compositionLocalOf<YamoraColors> {
    error("YamoraColors not provided: wrap the content in YamoraTheme")
}

/** `MaterialTheme.yamora.surfaceSoft`, `MaterialTheme.yamora.success.content`, … */
val MaterialTheme.yamora: YamoraColors
    @Composable @ReadOnlyComposable get() = LocalYamoraColors.current
