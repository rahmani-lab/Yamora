package com.rahmanilab.yamora.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode

/** The four concrete surface modes (SYSTEM resolves to Clean Light or Material Dark). */
val ConcreteSurfaces = listOf(SurfaceMode.CLEAN_LIGHT, SurfaceMode.WARM_PAPER, SurfaceMode.MATERIAL_DARK, SurfaceMode.AMOLED)

/** All 20 palette × concrete-surface combinations (5 palettes × 4 surfaces). */
fun allCombinations(): List<Pair<BrandPalette, SurfaceMode>> =
    BrandPalette.entries.flatMap { palette -> ConcreteSurfaces.map { palette to it } }

/** WCAG 2.x contrast ratio. */
fun contrast(a: Color, b: Color): Double {
    val la = a.luminance().toDouble() + 0.05
    val lb = b.luminance().toDouble() + 0.05
    return if (la > lb) la / lb else lb / la
}

/** Composites a possibly translucent colour over an opaque background before measuring. */
fun over(foreground: Color, background: Color): Color {
    val a = foreground.alpha
    return Color(
        red = foreground.red * a + background.red * (1 - a),
        green = foreground.green * a + background.green * (1 - a),
        blue = foreground.blue * a + background.blue * (1 - a)
    )
}

fun schemeFor(palette: BrandPalette, mode: SurfaceMode) =
    buildColorScheme(palette, surfaceColors(mode, systemDark = false))

fun yamoraFor(palette: BrandPalette, mode: SurfaceMode): YamoraColors {
    val scheme = schemeFor(palette, mode)
    return yamoraColors(scheme, dark = surfaceColors(mode, systemDark = false).dark, accentText = accentTextFor(palette, mode, scheme.primary))
}
