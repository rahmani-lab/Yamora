package com.rahmanilab.yamora.data.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * **Provenance of the build-exported historical schemas** (`src/test/resources/legacy/historical-schemas/`, B2.3
 * review). Every committed file must be exactly the one Room exported in the recorded build of its original commit,
 * with an honest build label; the patched builds are the four commits that never built, with the one recorded
 * resource patch; first and last commits of a version agree; and the v9 control equals the committed `9.json`.
 */
class HistoricalSchemaProvenanceTest {

    private val dir: File = listOf("src/test/resources", "app/src/test/resources")
        .map { File(it, "legacy/historical-schemas") }
        .first { it.isDirectory }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun provenance(name: String): Map<String, String> =
        File(dir, "provenance/$name.provenance.txt").readLines().filter { ": " in it }.associate { it.substringBefore(": ") to it.substringAfter(": ") }

    /** Committed file → (the build it comes from, the version it must declare, whether that build was patched). */
    private val files = mapOf(
        "v1a" to Triple("v1a-only-469b388", 1, false),
        "v1b" to Triple("v1b-only-43fc869", 1, false),
        "v2" to Triple("v2-last-7c730c4", 2, false),
        "v3" to Triple("v3-last-6dce8f8", 3, false),
        "v4" to Triple("v4-first-738911c", 4, false),
        "v5" to Triple("v5-only-64d2b74", 5, true),
        "v6" to Triple("v6-only-697a24d", 6, true),
        "v7" to Triple("v7-last-73a3159", 7, false),
        "v8" to Triple("v8-last-faae38a", 8, false)
    )

    private val patchedBuilds = setOf("v4-last-9a97aa0", "v5-only-64d2b74", "v6-only-697a24d", "v7-first-546b106")

    @Test
    fun everyCommittedSchemaIsExactlyItsRecordedBuildExport() {
        for ((file, expected) in files) {
            val (build, version, patched) = expected
            val p = provenance(build)
            val bytes = File(dir, "$file.json").readBytes()
            assertEquals("$file: sha256 as recorded by the build", p.getValue("schema sha256"), sha256(bytes))
            assertTrue("$file: from commit ${build.takeLast(7)}", p.getValue("commit").startsWith(build.takeLast(7)))
            assertEquals("$file: build label", patched, p.getValue("build").startsWith("PATCHED"))
            val database = Json.parseToJsonElement(bytes.decodeToString()).jsonObject["database"]!!.jsonObject
            assertEquals("$file: database version", version, database["version"]!!.jsonPrimitive.int)
            assertTrue("$file: Room's own toolchain", p.getValue("toolchain (gradle/libs.versions.toml)").contains("room=\"2.6.1\""))
        }
    }

    @Test
    fun v1aAndV1bDifferOnlyInTheMeaningColumnName() {
        fun cardColumns(file: String) = Json.parseToJsonElement(File(dir, "$file.json").readText()).jsonObject["database"]!!.jsonObject["entities"]!!
            .jsonArray.map { it.jsonObject }.single { it["tableName"]!!.jsonPrimitive.content == "cards" }["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertTrue("persianMeaning" in cardColumns("v1a") && "meaning" !in cardColumns("v1a"))
        assertTrue("meaning" in cardColumns("v1b") && "persianMeaning" !in cardColumns("v1b"))
        assertEquals(cardColumns("v1a").map { if (it == "persianMeaning") "meaning" else it }, cardColumns("v1b"))
    }

    @Test
    fun onlyTheFourCommitsThatNeverBuiltArePatchedWithTheRecordedOneCharacterFix() {
        val builds = File(dir, "provenance").listFiles { f -> f.name.endsWith(".provenance.txt") }!!.map { it.name.removeSuffix(".provenance.txt") }
        assertEquals(15, builds.size)
        for (build in builds) {
            val p = provenance(build)
            val patch = File(dir, "provenance/$build.resource.patch")
            if (build in patchedBuilds) {
                assertTrue("$build: labelled patched", p.getValue("build").startsWith("PATCHED"))
                assertEquals("$build: the recorded patch", p.getValue("resource patch sha256"), sha256(patch.readBytes()))
                val changed = patch.readLines().filter { (it.startsWith("+") || it.startsWith("-")) && !it.startsWith("+++") && !it.startsWith("---") }
                assertEquals("$build: one line out, one line in", 2, changed.size)
                assertEquals("$build: only the apostrophe escaped", changed[0].substring(1).replace("publisher's", "publisher\\'s"), changed[1].substring(1))
                assertTrue("$build: only strings.xml", patch.readLines().filter { it.startsWith("diff --git") } == listOf("diff --git a/app/src/main/res/values/strings.xml b/app/src/main/res/values/strings.xml"))
            } else {
                assertTrue("$build: unmodified", p.getValue("build").startsWith(":app:kspDebugKotlin (unmodified commit"))
                assertTrue("$build: no patch", !patch.exists())
            }
        }
    }

    @Test
    fun firstAndLastCommitsAgreeAndTheV9ControlEqualsTheCommitted9Json() {
        val sha = { build: String -> provenance(build).getValue("schema sha256") }
        assertEquals(sha("v2-first-c3eefdc"), sha("v2-last-7c730c4"))
        assertEquals(sha("v3-first-6d6a4f7"), sha("v3-last-6dce8f8"))
        assertEquals("patched v4 = unmodified v4", sha("v4-first-738911c"), sha("v4-last-9a97aa0"))
        assertEquals("patched v7 = unmodified v7", sha("v7-last-73a3159"), sha("v7-first-546b106"))
        assertEquals(sha("v8-first-7e2dd6a"), sha("v8-last-faae38a"))
        val committed9 = listOf("schemas", "app/schemas").map { File(it, "com.rahmanilab.yamora.data.local.YamoraDatabase/9.json") }.first { it.isFile }
        assertEquals("the method reproduces the build-exported 9.json byte for byte", sha("v9-control-85ba23a"), sha256(committed9.readBytes()))
    }
}
