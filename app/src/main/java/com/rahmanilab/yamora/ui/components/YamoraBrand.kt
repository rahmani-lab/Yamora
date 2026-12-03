package com.rahmanilab.yamora.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import com.rahmanilab.yamora.ui.theme.paletteColors

// Approved brand artwork (see docs/brand/README.md). The art is the outlined wordmark converted to
// VectorDrawables; nothing is drawn with text or a font.

/** How the brand art is coloured. */
enum class BrandTint {
    /** Follows the active palette and surface mode: wordmark = `primary`, tagline = `onSurfaceVariant`. */
    Theme,

    /** The approved draft brand colours (Indigo Slate), independent of the user's palette choice. */
    Fixed
}

// Geometry of the draft artwork (SVG/VectorDrawable viewports).
private const val WORDMARK_RATIO = 440f / 112f
private const val WORDMARK_CROPPED_RATIO = 312.8f / 66.8f
private const val LOCKUP_RATIO = 440f / 155f

// Fixed-mode tagline colours from the draft assets (light #475569, dark #A9AFBD).
private val FixedTaglineLight = Color(0xFF475569)
private val FixedTaglineDark = Color(0xFFA9AFBD)

/** (wordmark colour, tagline colour) for [tint] on the current surface. */
@Composable
private fun brandColors(tint: BrandTint): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (tint) {
        BrandTint.Theme -> scheme.primary to scheme.onSurfaceVariant
        BrandTint.Fixed -> {
            val dark = scheme.surface.luminance() < 0.5f
            val side = paletteColors(BrandPalette.INDIGO_SLATE).let { if (dark) it.dark else it.light }
            side.primary to (if (dark) FixedTaglineDark else FixedTaglineLight)
        }
    }
}

/**
 * The `yamora.` wordmark. The art is always drawn left-to-right (the trailing dot stays on the right
 * in Persian and Arabic too): the layout direction is forced to LTR for the artwork, while [modifier]
 * (padding, alignment) still follows the surrounding layout direction.
 *
 * @param width rendered width; the height follows the artwork's aspect ratio.
 * @param cropped use the tightly cropped artwork (ink bounds only, no side padding) so the wordmark
 * lines up with the start edge of compact slots such as a top app bar; the full artwork is for cards
 * and hero use. Minimum width: 72 dp (64 dp cropped).
 * @param contentDescription spoken description; pass `null` when the wordmark is purely decorative
 * (for example next to a text label that already says "Yamora").
 */
@Composable
fun YamoraWordmark(
    modifier: Modifier = Modifier,
    width: Dp = 160.dp,
    tint: BrandTint = BrandTint.Theme,
    contentDescription: String? = stringResource(R.string.app_name),
    cropped: Boolean = false
) {
    val (wordmarkColor, _) = brandColors(tint)
    Box(modifier = modifier.width(width).brandSemantics(contentDescription)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Image(
                painter = painterResource(if (cropped) R.drawable.yamora_wordmark_cropped else R.drawable.yamora_wordmark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(wordmarkColor),
                modifier = Modifier.fillMaxWidth().aspectRatio(if (cropped) WORDMARK_CROPPED_RATIO else WORDMARK_RATIO)
            )
        }
    }
}

/**
 * The brand lockup: `yamora.` over the English tagline "Languages and beyond.". Both lines are
 * left-to-right art in every locale, and the tagline is deliberately not translated.
 *
 * @param contentDescription spoken description; defaults to "Yamora — Languages and beyond.". Pass
 * `null` when decorative.
 */
@Composable
fun YamoraBrandLockup(
    modifier: Modifier = Modifier,
    width: Dp = 220.dp,
    tint: BrandTint = BrandTint.Theme,
    contentDescription: String? = stringResource(R.string.app_name) + " — " + stringResource(R.string.brand_tagline)
) {
    val (wordmarkColor, taglineColor) = brandColors(tint)
    Box(modifier = modifier.width(width).brandSemantics(contentDescription)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(Modifier.fillMaxWidth().aspectRatio(LOCKUP_RATIO)) {
                // Same coordinate system as the lockup artwork: the wordmark occupies the top 112/155.
                Image(
                    painter = painterResource(R.drawable.yamora_wordmark),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(wordmarkColor),
                    modifier = Modifier.fillMaxWidth().aspectRatio(WORDMARK_RATIO).align(Alignment.TopStart)
                )
                Image(
                    painter = painterResource(R.drawable.yamora_tagline),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(taglineColor),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** Decorative art is hidden from accessibility services; otherwise it is announced as one image. */
private fun Modifier.brandSemantics(description: String?): Modifier =
    if (description == null) {
        clearAndSetSemantics { }
    } else {
        semantics(mergeDescendants = true) {
            contentDescription = description
            role = Role.Image
        }
    }

// ------------------------------------------------------------------------------------------------
// Previews (Android Studio only)

@Composable
private fun BrandPreviewContent(tint: BrandTint = BrandTint.Theme) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            YamoraWordmark(width = 180.dp, tint = tint)
            YamoraBrandLockup(width = 260.dp, tint = tint)
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Composable
private fun BrandLightPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT) { BrandPreviewContent() }
}

@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BrandDarkPreview() {
    YamoraTheme(themeMode = ThemeMode.DARK) { BrandPreviewContent() }
}

/** The trailing dot must stay on the right of both lines in a right-to-left locale. */
@Preview(name = "RTL (Persian)", showBackground = true, locale = "fa")
@Composable
private fun BrandRtlPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT) { BrandPreviewContent() }
}

/** The cropped wordmark as it sits in a compact top bar (the bar mirrors in RTL, the art does not). */
@Preview(name = "Cropped wordmark, RTL", showBackground = true, locale = "fa")
@Composable
private fun BrandCroppedRtlPreview() {
    YamoraTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxWidth().padding(16.dp)) { YamoraWordmark(width = 104.dp, cropped = true) }
        }
    }
}

@Preview(name = "Fixed brand colours, dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BrandFixedDarkPreview() {
    YamoraTheme(themeMode = ThemeMode.DARK) { BrandPreviewContent(tint = BrandTint.Fixed) }
}

@Preview(name = "All palettes, light", showBackground = true)
@Composable
private fun BrandPalettesPreview() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BrandPalette.entries.forEach { palette ->
            YamoraTheme(themeMode = ThemeMode.LIGHT, palette = palette, surfaceMode = SurfaceMode.CLEAN_LIGHT) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    YamoraBrandLockup(modifier = Modifier.padding(16.dp), width = 220.dp)
                }
            }
        }
    }
}
