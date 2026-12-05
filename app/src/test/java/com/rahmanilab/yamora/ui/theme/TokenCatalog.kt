package com.rahmanilab.yamora.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.ui.theme.tokens.SurfaceKind
import com.rahmanilab.yamora.ui.theme.tokens.YamoraAccentText
import com.rahmanilab.yamora.ui.theme.tokens.YamoraAlpha
import com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent
import com.rahmanilab.yamora.ui.theme.tokens.YamoraIconSize
import com.rahmanilab.yamora.ui.theme.tokens.YamoraMist
import com.rahmanilab.yamora.ui.theme.tokens.YamoraMotion
import com.rahmanilab.yamora.ui.theme.tokens.YamoraRadius
import com.rahmanilab.yamora.ui.theme.tokens.YamoraSize
import com.rahmanilab.yamora.ui.theme.tokens.YamoraSpacing
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatusTokens
import com.rahmanilab.yamora.ui.theme.tokens.YamoraTypeScale
import java.util.TreeMap

/**
 * Flattens every Kotlin token into `dotted.path -> string`, in the same shape as
 * docs/design/tokens/tokens.json (primitive / semantic / component). `TokensParityTest` compares this
 * with the flattened JSON. Colour values are `#RRGGBB`; numbers use the shortest form (`12`, `0.38`).
 */
object TokenCatalog {

    fun num(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

    fun hex(c: Color): String = "#%06X".format(c.toArgb() and 0xFFFFFF)

    fun camel(name: String): String =
        name.lowercase().split('_').mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar { it.uppercase() } }.joinToString("")

    private val surfaceKinds = listOf(
        SurfaceMode.CLEAN_LIGHT to SurfaceKind.CLEAN_LIGHT,
        SurfaceMode.WARM_PAPER to SurfaceKind.WARM_PAPER,
        SurfaceMode.MATERIAL_DARK to SurfaceKind.MATERIAL_DARK,
        SurfaceMode.AMOLED to SurfaceKind.AMOLED
    )

    fun build(): Map<String, String> {
        val m = TreeMap<String, String>()

        // ---- primitive: numeric scales
        YamoraSpacing.all.forEach { (k, v) -> m["primitive.spacing.$k"] = num(v.value) }
        YamoraRadius.all.forEach { (k, v) -> m["primitive.radius.$k"] = num(v.value) }
        YamoraIconSize.all.forEach { (k, v) -> m["primitive.iconSize.$k"] = num(v.value) }
        YamoraSize.all.forEach { (k, v) -> m["primitive.size.$k"] = num(v.value) }
        YamoraMotion.durations.forEach { (k, v) -> m["primitive.motion.duration.$k"] = v.toString() }
        YamoraMotion.easings.forEach { (k, v) -> m["primitive.motion.easing.$k"] = v }
        YamoraAlpha.all.forEach { (k, v) -> m["primitive.alpha.$k"] = num(v) }
        YamoraTypeScale.all.forEach { (k, r) ->
            m["primitive.typography.$k.size"] = r.size.toString()
            m["primitive.typography.$k.lineHeight"] = r.lineHeight.toString()
            m["primitive.typography.$k.weight"] = r.weight.toString()
            m["primitive.typography.$k.letterSpacing"] = r.letterSpacing.toString()
        }

        // ---- primitive: colours
        for (palette in BrandPalette.entries) {
            val id = camel(palette.name)
            val colors = paletteColors(palette)
            for ((side, s) in listOf("light" to colors.light, "dark" to colors.dark)) {
                m["primitive.color.palette.$id.$side.primary"] = hex(s.primary)
                m["primitive.color.palette.$id.$side.secondary"] = hex(s.secondary)
                m["primitive.color.palette.$id.$side.primaryContainer"] = hex(s.primaryContainer)
                m["primitive.color.palette.$id.$side.onPrimaryContainer"] = hex(s.onPrimaryContainer)
            }
        }
        for ((mode, kind) in surfaceKinds) {
            val id = camel(kind.name)
            val s = surfaceColors(mode, systemDark = false)
            m["primitive.color.surfaceMode.$id.background"] = hex(s.background)
            m["primitive.color.surfaceMode.$id.surface"] = hex(s.surface)
            m["primitive.color.surfaceMode.$id.surfaceVariant"] = hex(s.surfaceVariant)
            val t = YamoraMist.tone(kind)
            m["primitive.color.indigoMistTone.$id.surfaceVariant"] = hex(t.surfaceVariant)
            m["primitive.color.indigoMistTone.$id.onSurface"] = hex(t.onSurface)
            m["primitive.color.indigoMistTone.$id.onSurfaceVariant"] = hex(t.onSurfaceVariant)
            m["primitive.color.indigoMistTone.$id.outline"] = hex(t.outline)
            m["primitive.color.indigoMistTone.$id.outlineVariant"] = hex(t.outlineVariant)
        }
        m["primitive.color.accentText.tealOnWarmPaper"] = hex(YamoraAccentText.tealOnWarmPaper)
        m["primitive.color.accentText.terracottaOnWarmPaper"] = hex(YamoraAccentText.terracottaOnWarmPaper)
        for ((side, dark) in listOf("light" to false, "dark" to true)) {
            for (status in YamoraStatus.entries) {
                val t = YamoraStatusTokens.tone(status, dark)
                val id = status.name.lowercase()
                m["primitive.color.status.$side.$id.content"] = hex(t.content)
                m["primitive.color.status.$side.$id.container"] = hex(t.container)
                m["primitive.color.status.$side.$id.onContainer"] = hex(t.onContainer)
            }
            val srs = if (dark) SrsColors.Dark else SrsColors.Light
            m["primitive.color.srs.$side.again"] = hex(srs.again)
            m["primitive.color.srs.$side.hard"] = hex(srs.hard)
            m["primitive.color.srs.$side.good"] = hex(srs.good)
            m["primitive.color.srs.$side.easy"] = hex(srs.easy)
        }

        // ---- semantic: the resolved roles of every palette × concrete surface mode (20 combinations)
        for (palette in BrandPalette.entries) {
            for ((mode, kind) in surfaceKinds) {
                val c = yamoraFor(palette, mode)
                val p = "semantic.${camel(palette.name)}.${camel(kind.name)}"
                m["$p.canvas"] = hex(c.canvas)
                m["$p.surface"] = hex(c.surface)
                m["$p.surfaceSoft"] = hex(c.surfaceSoft)
                m["$p.border"] = hex(c.border)
                m["$p.textPrimary"] = hex(c.textPrimary)
                m["$p.textSecondary"] = hex(c.textSecondary)
                m["$p.accent"] = hex(c.accent)
                m["$p.accentText"] = hex(c.accentText)
                m["$p.onAccent"] = hex(c.onAccent)
                m["$p.accentContainer"] = hex(c.accentContainer)
                m["$p.onAccentContainer"] = hex(c.onAccentContainer)
            }
        }

        // ---- component
        YamoraComponent.all.forEach { (k, v) -> m["component.$k"] = num(v.value) }
        return m
    }
}
