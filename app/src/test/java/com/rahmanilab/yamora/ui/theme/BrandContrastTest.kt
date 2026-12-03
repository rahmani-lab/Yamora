package com.rahmanilab.yamora.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Brand-mark contrast guard for the 4 brand palettes x 4 resolved surface modes (16 combinations).
 *
 * `YamoraWordmark` / `YamoraBrandLockup` (BrandTint.Theme) draw the wordmark in `colorScheme.primary`
 * and the tagline in `colorScheme.onSurfaceVariant`. Both must reach the project's internal 4.5:1
 * design target against the screen `background` and against `surface` (cards, top bar).
 * See docs/brand/README.md for the full table.
 */
class BrandContrastTest {

    private val target = 4.5
    private val surfaces = listOf(
        SurfaceMode.CLEAN_LIGHT, SurfaceMode.WARM_PAPER, SurfaceMode.MATERIAL_DARK, SurfaceMode.AMOLED
    )

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble() + 0.05
        val lb = b.luminance().toDouble() + 0.05
        return if (la > lb) la / lb else lb / la
    }

    @Test
    fun themeTinted_wordmarkAndTagline_meetTargetInAll16Combinations() {
        val failures = mutableListOf<String>()
        for (palette in BrandPalette.entries) {
            for (mode in surfaces) {
                val scheme = buildColorScheme(palette, surfaceColors(mode, systemDark = false))
                for ((name, background) in listOf("background" to scheme.background, "surface" to scheme.surface)) {
                    val wordmark = ratio(scheme.primary, background)
                    val tagline = ratio(scheme.onSurfaceVariant, background)
                    if (wordmark < target) failures += "$palette/$mode wordmark on $name = %.2f".format(wordmark)
                    if (tagline < target) failures += "$palette/$mode tagline on $name = %.2f".format(tagline)
                }
            }
        }
        assertTrue("Below $target:1 -> $failures", failures.isEmpty())
    }

    @Test
    fun fixedBrandColours_meetTargetOnAllSurfaces() {
        // Draft asset colours: wordmark #3B5BDB / #748FFC, tagline #475569 / #A9AFBD (light / dark).
        val lightFixed = listOf(Color(0xFF3B5BDB), Color(0xFF475569))
        val darkFixed = listOf(Color(0xFF748FFC), Color(0xFFA9AFBD))
        for (mode in surfaces) {
            val s = surfaceColors(mode, systemDark = false)
            val colors = if (s.dark) darkFixed else lightFixed
            for (c in colors) {
                assertTrue("$mode background", ratio(c, s.background) >= target)
                assertTrue("$mode surface", ratio(c, s.surface) >= target)
            }
        }
    }
}
