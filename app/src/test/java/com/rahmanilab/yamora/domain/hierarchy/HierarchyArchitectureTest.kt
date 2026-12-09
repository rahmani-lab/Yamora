package com.rahmanilab.yamora.domain.hierarchy

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * **The hierarchy engine stays a pure domain component (B2.1):** its sources import only the Kotlin standard library —
 * no Android, Room, Compose, ViewModel or app-layer types — and carry no product branding in their code.
 */
class HierarchyArchitectureTest {

    private val sources: List<File> = listOf("src/main/java", "src/main/kotlin")
        .map { File(it, "com/rahmanilab/yamora/domain/hierarchy") }
        .firstOrNull { it.isDirectory }
        ?.listFiles { f -> f.extension == "kt" }
        ?.toList()
        .orEmpty()

    @Test
    fun theEngineImportsOnlyTheKotlinStandardLibrary() {
        assertTrue("engine sources found", sources.size >= 3)
        for (file in sources) {
            val imports = file.readLines().filter { it.startsWith("import ") }.map { it.removePrefix("import ").trim() }
            for (imported in imports) {
                assertTrue("${file.name} imports $imported", imported.startsWith("kotlin."))
            }
        }
    }

    @Test
    fun theEngineCarriesNoProductBranding() {
        for (file in sources) {
            val code = file.readLines().filterNot { it.startsWith("package ") }.joinToString("\n")
            assertTrue("${file.name} mentions the product name", !code.contains("yamora", ignoreCase = true))
        }
    }
}
