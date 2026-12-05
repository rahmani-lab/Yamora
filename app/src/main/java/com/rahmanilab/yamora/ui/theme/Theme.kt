package com.rahmanilab.yamora.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode

/** Semantic review-rating colours for the current brightness. */
val LocalSrsColors = compositionLocalOf { SrsColors.Light }

/** `MaterialTheme.srsColors.good` etc. */
val MaterialTheme.srsColors: SrsColors
    @Composable @ReadOnlyComposable get() = LocalSrsColors.current

/** Whether the current theme is dark (forced by the surface mode, or following the Theme setting). */
fun resolveDark(themeMode: ThemeMode, surfaceMode: SurfaceMode, systemDark: Boolean): Boolean =
    surfaceMode.forcedDark ?: when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

/**
 * The app theme: a brand [palette] on a [surfaceMode], light or dark depending on the surface mode
 * and the Theme setting. Also keeps the status/navigation bar icon colours readable.
 */
@Composable
fun YamoraTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    palette: BrandPalette = BrandPalette.INDIGO_SLATE,
    surfaceMode: SurfaceMode = SurfaceMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = resolveDark(themeMode, surfaceMode, systemDark)
    val scheme = remember(palette, surfaceMode, dark) {
        buildColorScheme(palette, surfaceColors(surfaceMode, systemDark = dark))
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    val yamora = remember(scheme, dark, palette, surfaceMode) {
        yamoraColors(scheme, dark, accentTextFor(palette, surfaceMode, scheme.primary))
    }

    CompositionLocalProvider(
        LocalSrsColors provides if (dark) SrsColors.Dark else SrsColors.Light,
        LocalYamoraColors provides yamora
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = YamoraTypography,
            shapes = YamoraShapes,
            content = content
        )
    }
}

/** Two-stop brand gradient for hero surfaces, derived from the active palette. */
@Composable
@ReadOnlyComposable
fun brandGradientColors(): List<Color> {
    val c = MaterialTheme.colorScheme
    return listOf(c.primaryContainer, lerp(c.primaryContainer, c.secondary, 0.25f))
}
