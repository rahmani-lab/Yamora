package com.rahmanilab.yamora.ui.theme.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Palette-independent semantic colours. A correct answer, a warning or an error keeps its meaning
 * whichever brand palette is selected; every value is checked against all surfaces by
 * `SemanticContrastTest` and is always paired with an icon or text (never colour alone).
 */
@Immutable
data class StatusTone(val content: Color, val container: Color, val onContainer: Color)

enum class YamoraStatus { SUCCESS, WARNING, ERROR, INFO, NEUTRAL }

object YamoraStatusTokens {
    val light: Map<YamoraStatus, StatusTone> = mapOf(
        YamoraStatus.SUCCESS to StatusTone(Color(0xFF1A6E34), Color(0xFFE3F5E8), Color(0xFF0F4D24)),
        YamoraStatus.WARNING to StatusTone(Color(0xFF935300), Color(0xFFFFF1D6), Color(0xFF5C3500)),
        YamoraStatus.ERROR to StatusTone(Color(0xFFBA1A1A), Color(0xFFFFDAD6), Color(0xFF410002)),
        YamoraStatus.INFO to StatusTone(Color(0xFF0A6296), Color(0xFFE0F0FA), Color(0xFF04405F)),
        YamoraStatus.NEUTRAL to StatusTone(Color(0xFF475569), Color(0xFFE8EBF0), Color(0xFF1E293B))
    )
    val dark: Map<YamoraStatus, StatusTone> = mapOf(
        YamoraStatus.SUCCESS to StatusTone(Color(0xFF6FD58A), Color(0xFF12351F), Color(0xFFB8F0C8)),
        YamoraStatus.WARNING to StatusTone(Color(0xFFF5B85A), Color(0xFF3D2A0B), Color(0xFFFFE0A8)),
        YamoraStatus.ERROR to StatusTone(Color(0xFFFF8A80), Color(0xFF5C1A17), Color(0xFFFFDAD6)),
        YamoraStatus.INFO to StatusTone(Color(0xFF6CC0F0), Color(0xFF0E2F44), Color(0xFFBDE4FA)),
        YamoraStatus.NEUTRAL to StatusTone(Color(0xFFA9AFBD), Color(0xFF2A303C), Color(0xFFE6E8EE))
    )

    fun tone(status: YamoraStatus, dark: Boolean): StatusTone = (if (dark) this.dark else light).getValue(status)
}

/**
 * Small accent text on the Warm Paper soft card. Teal (#0F766E, 4.44:1) and Terracotta (#C2410C, 4.20:1)
 * fall just short of 4.5:1 there, so the `accentText` role uses these approved, slightly deeper values
 * for that one palette × surface pairing. Everywhere else `accentText` equals the accent.
 */
object YamoraAccentText {
    val tealOnWarmPaper = Color(0xFF0F746C)
    val terracottaOnWarmPaper = Color(0xFFBA3E0C)
}

/**
 * Indigo Mist's neutral tones for one concrete surface mode. Backgrounds and surfaces stay those of
 * the user's surface mode; Indigo Mist only refines the soft card tier, the text and the borders.
 */
@Immutable
data class MistTone(
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color
)

/** The four concrete surface modes (SYSTEM resolves to Clean Light or Material Dark). */
enum class SurfaceKind { CLEAN_LIGHT, WARM_PAPER, MATERIAL_DARK, AMOLED }

object YamoraMist {
    /** Clean Light: the full signature hierarchy — Cloud canvas, Indigo Mist soft cards, white elevated, Deep Ink / Slate text. */
    private val cleanLight = MistTone(Color(0xFFEBF0F6), Color(0xFF0F172A), Color(0xFF475569), Color(0xFF7C8497), Color(0xFFD5DAE4))

    /** Warm Paper keeps its warm canvas, surface and soft tier; Mist contributes the ink, slate and a harmonised border. */
    private val warmPaper = MistTone(Color(0xFFEDE7D8), Color(0xFF0F172A), Color(0xFF475569), Color(0xFF7C8497), Color(0xFFDCDAD2))

    /** Material Dark keeps its dark canvas; cool slate-indigo soft tier, border and text. */
    private val materialDark = MistTone(Color(0xFF232B3B), Color(0xFFE2E8F0), Color(0xFFA8B4CC), Color(0xFF8A94AB), Color(0xFF33405A))

    /** AMOLED keeps true black; a cooler, very dark soft tier and border. */
    private val amoled = MistTone(Color(0xFF161C2A), Color(0xFFE2E8F0), Color(0xFFA8B4CC), Color(0xFF8A94AB), Color(0xFF2A3550))

    fun tone(kind: SurfaceKind): MistTone = when (kind) {
        SurfaceKind.CLEAN_LIGHT -> cleanLight
        SurfaceKind.WARM_PAPER -> warmPaper
        SurfaceKind.MATERIAL_DARK -> materialDark
        SurfaceKind.AMOLED -> amoled
    }
}
