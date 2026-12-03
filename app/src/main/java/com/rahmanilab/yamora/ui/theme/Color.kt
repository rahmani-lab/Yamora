package com.rahmanilab.yamora.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.ui.theme.tokens.MistTone
import com.rahmanilab.yamora.ui.theme.tokens.SurfaceKind
import com.rahmanilab.yamora.ui.theme.tokens.YamoraMist

/** The four colours a brand palette defines for one brightness. */
@Immutable
data class PaletteSide(
    val primary: Color,
    val secondary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    /** Optional explicit secondary container; when null it is derived by tinting the surface. */
    val secondaryContainer: Color? = null,
    val onSecondaryContainer: Color? = null
)

@Immutable
data class PaletteColors(val light: PaletteSide, val dark: PaletteSide)

/** Background / surface / surface-variant triple of a surface mode. */
@Immutable
data class SurfaceColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val dark: Boolean,
    /** Which of the four concrete surface modes this is (SYSTEM resolves to one of them). */
    val kind: SurfaceKind
)

/** Brand palettes. The first (Indigo Slate) is the default. */
fun paletteColors(palette: BrandPalette): PaletteColors = when (palette) {
    // Indigo Modern's primary and containers with a neutral cool slate-gray secondary.
    BrandPalette.INDIGO_SLATE -> PaletteColors(
        light = PaletteSide(
            primary = Color(0xFF3B5BDB), secondary = Color(0xFF475569),
            primaryContainer = Color(0xFFE7ECFF), onPrimaryContainer = Color(0xFF162B87),
            secondaryContainer = Color(0xFFE2E8F0), onSecondaryContainer = Color(0xFF1E293B)
        ),
        dark = PaletteSide(
            primary = Color(0xFF748FFC), secondary = Color(0xFF94A3B8),
            primaryContainer = Color(0xFF25346B), onPrimaryContainer = Color(0xFFE7ECFF),
            secondaryContainer = Color(0xFF334155), onSecondaryContainer = Color(0xFFF1F5F9)
        )
    )
    BrandPalette.INDIGO -> PaletteColors(
        light = PaletteSide(Color(0xFF3B5BDB), Color(0xFF0CA678), Color(0xFFE7ECFF), Color(0xFF162B87)),
        dark = PaletteSide(Color(0xFF748FFC), Color(0xFF38D9A9), Color(0xFF25346B), Color(0xFFE7ECFF))
    )
    BrandPalette.TEAL -> PaletteColors(
        light = PaletteSide(Color(0xFF0F766E), Color(0xFFD97706), Color(0xFFCCFBF1), Color(0xFF083D39)),
        dark = PaletteSide(Color(0xFF2DD4BF), Color(0xFFFBBF24), Color(0xFF134E4A), Color(0xFFCCFBF1))
    )
    BrandPalette.TERRACOTTA -> PaletteColors(
        light = PaletteSide(Color(0xFFC2410C), Color(0xFF334155), Color(0xFFFFEDD5), Color(0xFF6C2205)),
        dark = PaletteSide(Color(0xFFFB923C), Color(0xFF94A3B8), Color(0xFF5A220B), Color(0xFFFFEDD5))
    )
    // Indigo Mist (opt-in): Yamora Indigo accent; a cool mist-blue secondary and soft containers.
    // Its surface, text and border refinements live in YamoraMist (see neutralTone).
    BrandPalette.INDIGO_MIST -> PaletteColors(
        light = PaletteSide(
            primary = Color(0xFF3B5BDB), secondary = Color(0xFF4F6190),
            primaryContainer = Color(0xFFE0E8FA), onPrimaryContainer = Color(0xFF162B87),
            secondaryContainer = Color(0xFFEBF0F6), onSecondaryContainer = Color(0xFF1E293B)
        ),
        dark = PaletteSide(
            primary = Color(0xFF748FFC), secondary = Color(0xFFA5B4D6),
            primaryContainer = Color(0xFF2A3A75), onPrimaryContainer = Color(0xFFE0E8FF),
            secondaryContainer = Color(0xFF2B3447), onSecondaryContainer = Color(0xFFE2E8F0)
        )
    )
}

/** Palette-specific neutral tones for [kind]; null keeps the surface mode's own tones (the four original palettes). */
fun neutralTone(palette: BrandPalette, kind: SurfaceKind): MistTone? =
    if (palette == BrandPalette.INDIGO_MIST) YamoraMist.tone(kind) else null

private val CleanLight = SurfaceColors(Color(0xFFF8F9FC), Color(0xFFFFFFFF), Color(0xFFEFF2F7), dark = false, kind = SurfaceKind.CLEAN_LIGHT)
private val WarmPaper = SurfaceColors(Color(0xFFF7F4EC), Color(0xFFFFFDF8), Color(0xFFEDE7D8), dark = false, kind = SurfaceKind.WARM_PAPER)
private val MaterialDark = SurfaceColors(Color(0xFF111318), Color(0xFF1B1E26), Color(0xFF252A36), dark = true, kind = SurfaceKind.MATERIAL_DARK)
private val Amoled = SurfaceColors(Color(0xFF000000), Color(0xFF0E1015), Color(0xFF181B22), dark = true, kind = SurfaceKind.AMOLED)

/**
 * Resolves the surface colours. [SurfaceMode.SYSTEM] follows [systemDark] (Clean Light or Material
 * Dark); the other modes force their own brightness.
 */
fun surfaceColors(mode: SurfaceMode, systemDark: Boolean): SurfaceColors = when (mode) {
    SurfaceMode.SYSTEM -> if (systemDark) MaterialDark else CleanLight
    SurfaceMode.CLEAN_LIGHT -> CleanLight
    SurfaceMode.WARM_PAPER -> WarmPaper
    SurfaceMode.MATERIAL_DARK -> MaterialDark
    SurfaceMode.AMOLED -> Amoled
}

private val InkOnLight = Color(0xFF0B0F1A)

/** White or near-black, whichever reads better on [background] (WCAG contrast ratio). */
fun onColorFor(background: Color): Color {
    fun ratio(a: Color, b: Color): Float {
        val l1 = a.luminance() + 0.05f
        val l2 = b.luminance() + 0.05f
        return if (l1 > l2) l1 / l2 else l2 / l1
    }
    return if (ratio(background, Color.White) >= ratio(background, InkOnLight)) Color.White else InkOnLight
}

/** Builds the full Material 3 colour scheme from a brand palette and a surface mode. */
fun buildColorScheme(palette: BrandPalette, surface: SurfaceColors): ColorScheme {
    val side = paletteColors(palette).let { if (surface.dark) it.dark else it.light }
    // Crisp ink on light surfaces so bold titles pop; metadata keeps the softer onSurfaceVariant.
    // Indigo Mist refines these neutrals per surface mode; the other palettes keep the defaults.
    val tone = neutralTone(palette, surface.kind)
    val onSurface = tone?.onSurface ?: if (surface.dark) Color(0xFFE6E8EE) else Color(0xFF0F172A)
    val onSurfaceVariant = tone?.onSurfaceVariant ?: if (surface.dark) Color(0xFFA9AFBD) else Color(0xFF5A6272)
    val outline = tone?.outline ?: if (surface.dark) Color(0xFF8A91A3) else Color(0xFF7C8497)
    val outlineVariant = tone?.outlineVariant ?: if (surface.dark) Color(0xFF363C4B) else Color(0xFFD5DAE4)
    val s = surface
    val variant = tone?.surfaceVariant ?: s.surfaceVariant

    // Tonal surface containers: steps between the surface and its variant (flat, no heavy shadows).
    val low = lerp(s.surface, variant, 0.35f)
    val mid = lerp(s.surface, variant, 0.55f)
    val high = lerp(s.surface, variant, 0.80f)
    val highest = variant

    val secondaryContainer = side.secondaryContainer
        ?: side.secondary.copy(alpha = if (s.dark) 0.24f else 0.16f).compositeOver(s.surface)
    val onSecondaryContainer = side.onSecondaryContainer ?: onColorFor(secondaryContainer)
    val errorColor = if (s.dark) Color(0xFFFF8A80) else Color(0xFFBA1A1A)
    val errorContainer = if (s.dark) Color(0xFF5C1A17) else Color(0xFFFFDAD6)

    val base = if (s.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = side.primary,
        onPrimary = onColorFor(side.primary),
        primaryContainer = side.primaryContainer,
        onPrimaryContainer = side.onPrimaryContainer,
        inversePrimary = if (s.dark) paletteColors(palette).light.primary else paletteColors(palette).dark.primary,
        secondary = side.secondary,
        onSecondary = onColorFor(side.secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = side.secondary,
        onTertiary = onColorFor(side.secondary),
        tertiaryContainer = secondaryContainer,
        onTertiaryContainer = onSecondaryContainer,
        background = s.background,
        onBackground = onSurface,
        surface = s.surface,
        onSurface = onSurface,
        surfaceVariant = variant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = side.primary,
        surfaceDim = if (s.dark) s.background else lerp(s.background, variant, 0.6f),
        surfaceBright = if (s.dark) highest else s.surface,
        surfaceContainerLowest = s.surface,
        surfaceContainerLow = low,
        surfaceContainer = mid,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
        outline = outline,
        outlineVariant = outlineVariant,
        error = errorColor,
        onError = onColorFor(errorColor),
        errorContainer = errorContainer,
        onErrorContainer = onColorFor(errorContainer)
    )
}

/**
 * The four review-rating colours. They sit outside the brand palettes on purpose so Again / Hard /
 * Good / Easy read the same whichever palette is chosen.
 */
@Immutable
data class SrsColors(val again: Color, val hard: Color, val good: Color, val easy: Color) {
    companion object {
        val Light = SrsColors(Color(0xFFE03131), Color(0xFFE67700), Color(0xFF2F9E44), Color(0xFF1971C2))
        val Dark = SrsColors(Color(0xFFFF6B6B), Color(0xFFFFA94D), Color(0xFF69DB7C), Color(0xFF4DABF7))
    }
}
