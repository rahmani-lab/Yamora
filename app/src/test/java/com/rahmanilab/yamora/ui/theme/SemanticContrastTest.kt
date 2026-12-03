package com.rahmanilab.yamora.ui.theme

import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Palette-independent semantic colours: contrast on every surface, and independence from the brand palette. */
class SemanticContrastTest {

    @Test
    fun statusContent_meets4_5_onCanvasSurfaceAndSoftCard_inAll20Combinations() {
        val failures = mutableListOf<String>()
        for ((palette, mode) in allCombinations()) {
            val c = yamoraFor(palette, mode)
            for (status in YamoraStatus.entries) {
                val tone = c.status(status)
                for ((tier, bg) in listOf("canvas" to c.canvas, "surface" to c.surface, "soft" to c.surfaceSoft)) {
                    val r = contrast(tone.content, bg)
                    if (r < 4.5) failures += "$palette/$mode $status content on $tier = %.2f".format(r)
                }
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test
    fun statusContainers_haveReadableTextAndIcon() {
        val failures = mutableListOf<String>()
        for (dark in listOf(false, true)) {
            val c = yamoraFor(BrandPalette.INDIGO_MIST, if (dark) com.rahmanilab.yamora.data.preferences.model.SurfaceMode.MATERIAL_DARK else com.rahmanilab.yamora.data.preferences.model.SurfaceMode.CLEAN_LIGHT)
            for (status in YamoraStatus.entries) {
                val tone = c.status(status)
                val text = contrast(tone.onContainer, tone.container)
                val icon = contrast(tone.content, tone.container)
                if (text < 4.5) failures += "dark=$dark $status onContainer/container = %.2f".format(text)
                if (icon < 4.5) failures += "dark=$dark $status content/container = %.2f".format(icon)
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test
    fun statusAndSrsColours_doNotDependOnThePalette() {
        for (mode in ConcreteSurfaces) {
            val reference = yamoraFor(BrandPalette.INDIGO_SLATE, mode)
            for (palette in BrandPalette.entries) {
                val c = yamoraFor(palette, mode)
                for (status in YamoraStatus.entries) assertEquals("$palette/$mode $status", reference.status(status), c.status(status))
                assertEquals("$palette/$mode srs", reference.srs, c.srs)
            }
        }
    }

    @Test
    fun ratingLabels_meet4_5_onTheirFill() {
        val failures = mutableListOf<String>()
        for (srs in listOf(SrsColors.Light, SrsColors.Dark)) {
            for ((name, fill) in listOf("again" to srs.again, "hard" to srs.hard, "good" to srs.good, "easy" to srs.easy)) {
                val r = contrast(onColorFor(fill), fill)
                if (r < 4.5) failures += "$name label on fill = %.2f".format(r)
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }
}
