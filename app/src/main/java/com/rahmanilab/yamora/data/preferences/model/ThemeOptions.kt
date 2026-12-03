package com.rahmanilab.yamora.data.preferences.model

/** The selectable brand palettes. [INDIGO_SLATE] is the default. */
enum class BrandPalette {
    INDIGO_SLATE,
    INDIGO,
    TEAL,
    TERRACOTTA,

    /** Opt-in cool palette: Indigo accent on Cloud / Indigo Mist surfaces. Appended last so stored names are unchanged. */
    INDIGO_MIST;

    companion object {
        fun fromName(name: String?): BrandPalette = entries.firstOrNull { it.name == name } ?: INDIGO_SLATE
    }
}

/**
 * Surface (background) modes. [SYSTEM] follows the Theme setting (Clean Light or Material Dark);
 * the others force a light or dark look.
 */
enum class SurfaceMode {
    SYSTEM,
    CLEAN_LIGHT,
    WARM_PAPER,
    MATERIAL_DARK,
    AMOLED;

    /** True/false when the mode forces dark/light, null when it follows the theme setting. */
    val forcedDark: Boolean?
        get() = when (this) {
            SYSTEM -> null
            CLEAN_LIGHT, WARM_PAPER -> false
            MATERIAL_DARK, AMOLED -> true
        }

    companion object {
        fun fromName(name: String?): SurfaceMode = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
