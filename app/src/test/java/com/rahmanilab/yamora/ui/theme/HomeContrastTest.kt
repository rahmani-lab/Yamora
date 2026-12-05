package com.rahmanilab.yamora.ui.theme

import androidx.compose.ui.graphics.Color
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exact colour pairings the redesigned Home uses, asserted in all 20 palette × surface combinations
 * (text 4.5:1, icons and large numerals 3:1). Home draws on three tiers: the canvas (heading, chip beside it),
 * the elevated card (primary card, welcome card) with soft tiles inside it, and soft cards (Reading and Smart
 * Practice rows, workspace chip).
 */
class HomeContrastTest {

    private class Failures {
        val list = mutableListOf<String>()
        fun check(what: String, fg: Color, bg: Color, min: Double) {
            val r = contrast(over(fg, bg), bg)
            if (r < min) list += "$what = %.3f (< %.1f)".format(r, min)
        }
    }

    @Test
    fun accentText_isTheAccent_exceptTealAndTerracottaOnWarmPaper() {
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            val adjusted = mode.name == "WARM_PAPER" && (palette == BrandPalette.TEAL || palette == BrandPalette.TERRACOTTA)
            if (adjusted) {
                assertTrue("$palette/$mode accentText should differ from accent", c.accentText != c.accent)
            } else {
                assertEquals("$palette/$mode accentText should equal accent", c.accent, c.accentText)
            }
        }
        assertEquals(Color(0xFF0F746C), yamoraFor(BrandPalette.TEAL, com.rahmanilab.yamora.data.preferences.model.SurfaceMode.WARM_PAPER).accentText)
        assertEquals(Color(0xFFBA3E0C), yamoraFor(BrandPalette.TERRACOTTA, com.rahmanilab.yamora.data.preferences.model.SurfaceMode.WARM_PAPER).accentText)
    }

    @Test
    fun accentText_meets4_5_onEveryTier_inAll20Combinations() {
        val f = Failures()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            f.check("$palette/$mode accentText on canvas", c.accentText, c.canvas, 4.5)
            f.check("$palette/$mode accentText on surface", c.accentText, c.surface, 4.5)
            f.check("$palette/$mode accentText on soft card", c.accentText, c.surfaceSoft, 4.5)
        }
        assertTrue(f.list.toString(), f.list.isEmpty())
    }

    @Test
    fun homeText_isReadable_onEveryTierItIsDrawnOn() {
        val f = Failures()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            // Heading on the canvas; workspace name, row titles and descriptions on soft cards; tile numerals and
            // labels on the soft tiles inside the elevated card; welcome text on the elevated card.
            f.check("$palette/$mode heading on canvas", c.textPrimary, c.canvas, 4.5)
            f.check("$palette/$mode title on soft", c.textPrimary, c.surfaceSoft, 4.5)
            f.check("$palette/$mode description on soft", c.textSecondary, c.surfaceSoft, 4.5)
            f.check("$palette/$mode tile label on soft tile", c.textSecondary, c.surfaceSoft, 4.5)
            f.check("$palette/$mode welcome text on elevated", c.textSecondary, c.surface, 4.5)
            f.check("$palette/$mode chevron/swap icon on soft", c.textSecondary, c.surfaceSoft, 3.0)
        }
        assertTrue(f.list.toString(), f.list.isEmpty())
    }

    @Test
    fun buttons_andIconTiles_areReadable() {
        val f = Failures()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            f.check("$palette/$mode Start review label", c.onAccent, c.accent, 4.5)
            f.check("$palette/$mode Add a card label on canvas", c.accent, c.canvas, 4.5)
            f.check("$palette/$mode row icon on icon tile", c.onAccentContainer, c.accentContainer, 4.5)
            f.check("$palette/$mode chip globe icon on soft", c.accentText, c.surfaceSoft, 3.0)
            // The Start review fill must stand out from the elevated card it sits on (non-text, 3:1).
            f.check("$palette/$mode Start review fill on elevated card", c.accent, c.surface, 3.0)
        }
        assertTrue(f.list.toString(), f.list.isEmpty())
    }

    @Test
    fun heroCounts_andStartReview_onTheCanvas_areReadable() {
        // Layout B draws Due and New straight on the page (no card) and Start review directly on the canvas.
        val f = Failures()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            f.check("$palette/$mode count numeral on canvas", c.textPrimary, c.canvas, 4.5)
            f.check("$palette/$mode count label on canvas", c.textSecondary, c.canvas, 4.5)
            f.check("$palette/$mode Start review fill on canvas", c.accent, c.canvas, 3.0)
            f.check("$palette/$mode switcher name on soft", c.textPrimary, c.surfaceSoft, 4.5)
            f.check("$palette/$mode switcher globe icon on soft", c.accentText, c.surfaceSoft, 3.0)
        }
        assertTrue(f.list.toString(), f.list.isEmpty())
    }

    @Test
    fun caughtUpPanel_textAndIcon_areReadable() {
        val f = Failures()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            f.check("$palette/$mode caught-up text", c.success.onContainer, c.success.container, 4.5)
            f.check("$palette/$mode caught-up icon", c.success.content, c.success.container, 3.0)
        }
        assertTrue(f.list.toString(), f.list.isEmpty())
    }
}
