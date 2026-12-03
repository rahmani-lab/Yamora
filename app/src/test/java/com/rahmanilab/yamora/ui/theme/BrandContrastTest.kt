package com.rahmanilab.yamora.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Brand-mark contrast guard for all 20 palette × surface combinations (5 palettes × 4 concrete
 * surface modes, Indigo Mist included).
 *
 * `YamoraWordmark` / `YamoraBrandLockup` (BrandTint.Theme) draw the wordmark in `colorScheme.primary`
 * and the tagline in `colorScheme.onSurfaceVariant`. Both must reach the project's internal 4.5:1
 * design target against the screen `background` and against `surface` (cards, top bar). The soft card
 * tier (`surfaceVariant`) is covered by `ThemeContrastTest`. See docs/brand/README.md.
 */
class BrandContrastTest {

    private val target = 4.5

    @Test
    fun matrixHasTwentyCombinations() {
        assertEquals(20, allCombinations().size)
    }

    @Test
    fun themeTinted_wordmarkAndTagline_meetTargetInAll20Combinations() {
        val failures = mutableListOf<String>()
        for ((palette, mode) in allCombinations()) {
            val scheme = schemeFor(palette, mode)
            for ((name, background) in listOf("background" to scheme.background, "surface" to scheme.surface)) {
                val wordmark = contrast(scheme.primary, background)
                val tagline = contrast(scheme.onSurfaceVariant, background)
                if (wordmark < target) failures += "$palette/$mode wordmark on $name = %.2f".format(wordmark)
                if (tagline < target) failures += "$palette/$mode tagline on $name = %.2f".format(tagline)
            }
        }
        assertTrue("Below $target:1 -> $failures", failures.isEmpty())
    }

    @Test
    fun fixedBrandColours_meetTargetOnAllSurfaces() {
        // Brand asset colours: wordmark #3B5BDB / #748FFC, tagline #475569 / #A9AFBD (light / dark).
        val lightFixed = listOf(Color(0xFF3B5BDB), Color(0xFF475569))
        val darkFixed = listOf(Color(0xFF748FFC), Color(0xFFA9AFBD))
        for (mode in ConcreteSurfaces) {
            val s = surfaceColors(mode, systemDark = false)
            val colors = if (s.dark) darkFixed else lightFixed
            for (c in colors) {
                assertTrue("$mode background", contrast(c, s.background) >= target)
                assertTrue("$mode surface", contrast(c, s.surface) >= target)
            }
        }
    }
}
