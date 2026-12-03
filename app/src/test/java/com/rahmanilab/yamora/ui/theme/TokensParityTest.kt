package com.rahmanilab.yamora.ui.theme

import com.rahmanilab.yamora.ui.theme.tokens.YamoraTypeScale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * docs/design/tokens/tokens.json is the platform-independent source of truth; the Kotlin theme maps it.
 * This test flattens both and fails on any missing, extra or differing token, so the two cannot drift.
 */
class TokensParityTest {

    private fun findTokensFile(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "docs/design/tokens/tokens.json")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        error("docs/design/tokens/tokens.json not found above ${System.getProperty("user.dir")}")
    }

    private fun flatten(prefix: String, element: JsonElement, out: MutableMap<String, String>) {
        when (element) {
            is JsonObject -> element.forEach { (k, v) -> flatten(if (prefix.isEmpty()) k else "$prefix.$k", v, out) }
            is JsonPrimitive -> out[prefix] = element.content
            else -> error("Unsupported JSON value at $prefix")
        }
    }

    private fun jsonTokens(): Map<String, String> {
        val root = Json.parseToJsonElement(findTokensFile().readText()).jsonObject
        val out = linkedMapOf<String, String>()
        // `meta` carries documentation only; the three token tiers are compared.
        for (tier in listOf("primitive", "semantic", "component")) {
            flatten(tier, requireNotNull(root[tier]) { "tokens.json has no '$tier' tier" }, out)
        }
        return out
    }

    @Test
    fun tokensJson_matchesTheKotlinTokens() {
        val json = jsonTokens()
        val kotlin = TokenCatalog.build()
        val missingInJson = kotlin.keys - json.keys
        val missingInKotlin = json.keys - kotlin.keys
        val different = kotlin.keys.intersect(json.keys).filter { kotlin[it] != json[it] }
            .map { "$it: kotlin=${kotlin[it]} json=${json[it]}" }
        assertTrue("In Kotlin but not in tokens.json: ${missingInJson.take(20)}", missingInJson.isEmpty())
        assertTrue("In tokens.json but not in Kotlin: ${missingInKotlin.take(20)}", missingInKotlin.isEmpty())
        assertTrue("Different values: ${different.take(20)}", different.isEmpty())
    }

    @Test
    fun tokensJson_coversAll20PaletteSurfaceCombinations() {
        val semantic = jsonTokens().keys.filter { it.startsWith("semantic.") }
            .map { it.split('.').let { p -> p[1] to p[2] } }.toSet()
        assertEquals(20, semantic.size)
    }

    @Test
    fun spacingScale_isTheApprovedOne() {
        assertEquals(
            listOf(4f, 8f, 12f, 16f, 20f, 24f, 32f, 40f, 48f),
            com.rahmanilab.yamora.ui.theme.tokens.YamoraSpacing.all.values.map { it.value }
        )
    }

    @Test
    fun touchTarget_isAtLeast48dp() {
        assertTrue(com.rahmanilab.yamora.ui.theme.tokens.YamoraSize.minTouchTarget.value >= 48f)
        assertTrue(com.rahmanilab.yamora.ui.theme.tokens.YamoraComponent.Button.minHeight.value >= 48f)
    }

    /** The shipped Compose typography must be exactly the token scale (no drift between Type.kt and the tokens). */
    @Test
    fun composeTypography_matchesTheTypeScaleTokens() {
        val t = YamoraTypography
        val styles = mapOf(
            "displayLarge" to t.displayLarge, "displayMedium" to t.displayMedium, "displaySmall" to t.displaySmall,
            "headlineLarge" to t.headlineLarge, "headlineMedium" to t.headlineMedium, "headlineSmall" to t.headlineSmall,
            "titleLarge" to t.titleLarge, "titleMedium" to t.titleMedium, "titleSmall" to t.titleSmall,
            "bodyLarge" to t.bodyLarge, "bodyMedium" to t.bodyMedium, "bodySmall" to t.bodySmall,
            "labelLarge" to t.labelLarge, "labelMedium" to t.labelMedium, "labelSmall" to t.labelSmall
        )
        assertEquals(YamoraTypeScale.all.keys, styles.keys)
        for ((name, role) in YamoraTypeScale.all) {
            val s = styles.getValue(name)
            assertEquals("$name size", role.size.toFloat(), s.fontSize.value, 0.001f)
            assertEquals("$name lineHeight", role.lineHeight.toFloat(), s.lineHeight.value, 0.001f)
            assertEquals("$name weight", role.weight, s.fontWeight?.weight)
            assertEquals("$name letterSpacing", role.letterSpacing.toFloat(), s.letterSpacing.value, 0.001f)
        }
    }
}
