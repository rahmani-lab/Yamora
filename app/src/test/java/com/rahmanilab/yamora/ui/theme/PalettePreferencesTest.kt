package com.rahmanilab.yamora.ui.theme

import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** The identifiers persisted in DataStore must never change; Indigo Mist is appended, not inserted. */
class PalettePreferencesTest {

    @Test
    fun palettePreferenceNames_areStable() {
        assertEquals(
            listOf("INDIGO_SLATE", "INDIGO", "TEAL", "TERRACOTTA", "INDIGO_MIST"),
            BrandPalette.entries.map { it.name }
        )
    }

    @Test
    fun storedPaletteNames_resolve_andUnknownFallsBackToTheDefault() {
        BrandPalette.entries.forEach { assertEquals(it, BrandPalette.fromName(it.name)) }
        assertEquals(BrandPalette.INDIGO_SLATE, BrandPalette.fromName(null))
        assertEquals(BrandPalette.INDIGO_SLATE, BrandPalette.fromName("NO_SUCH_PALETTE"))
    }

    @Test
    fun surfaceModeNames_areStable() {
        assertEquals(
            listOf("SYSTEM", "CLEAN_LIGHT", "WARM_PAPER", "MATERIAL_DARK", "AMOLED"),
            SurfaceMode.entries.map { it.name }
        )
    }

    @Test
    fun theDefaultPaletteIsStillIndigoSlate() {
        assertEquals(BrandPalette.INDIGO_SLATE, com.rahmanilab.yamora.data.preferences.model.AppSettings().brandPalette)
    }
}
