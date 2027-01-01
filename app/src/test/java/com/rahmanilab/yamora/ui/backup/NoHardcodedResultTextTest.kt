package com.rahmanilab.yamora.ui.backup

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * **No hardcoded English operation result (B2.6, M1 acceptance).** Restore, merge and import results are structured
 * ([com.rahmanilab.yamora.data.backup.TransferOutcome], [com.rahmanilab.yamora.data.backup.FileProblem]) and worded
 * only by [TransferText] from string resources, in the ten UI locales. This test reads the sources: the data layer
 * builds no result from text, the result types carry no sentence, and the Backup & Restore screens show no literal text.
 */
class NoHardcodedResultTextTest {

    private val main: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private fun source(path: String) = File(main, "com/rahmanilab/yamora/$path").also { assertTrue("missing: $it", it.isFile) }
    private fun sources(dir: String) = File(main, "com/rahmanilab/yamora/$dir").listFiles { f -> f.extension == "kt" }.orEmpty().toList()

    /** Lines without their comments (a `//` outside a string, and KDoc lines). */
    private fun codeLines(file: File): List<Pair<Int, String>> = file.readLines().withIndex().mapNotNull { (i, line) ->
        val t = line.trim()
        if (t.startsWith("*") || t.startsWith("/*") || t.startsWith("//")) null else (i + 1) to line
    }

    @Test
    fun theDataLayerBuildsNoResultFromText() {
        val offending = mutableListOf<String>()
        for (file in sources("data/backup")) for ((n, line) in codeLines(file)) {
            // A result, outcome or problem is built from values, never from a sentence.
            if (Regex("""\b(ImportResult|Refused|Failed|ImportReport)\([^)]*"""").containsMatchIn(line)) offending += "${file.name}:$n: ${line.trim()}"
        }
        assertTrue("results built from text: $offending", offending.isEmpty())
    }

    @Test
    fun theResultTypesCarryNoSentence() {
        for (name in listOf("data/backup/TransferOutcome.kt", "data/backup/TransferProblems.kt")) {
            // (ImportLimits.TextRead.Text holds the file being read, not a result.)
            val text = codeLines(source(name)).filterNot { ": TextRead" in it.second }.joinToString("\n") { it.second }
            assertTrue("$name: no message field", !Regex("""\bval (message|reason|text|description)\s*:\s*String""").containsMatchIn(text))
        }
    }

    @Test
    fun theBackupScreensShowNoLiteralText() {
        val files = sources("ui/backup") + source("ui/settings/SettingsScreen.kt")
        val offending = mutableListOf<String>()
        for (file in files) for ((n, line) in codeLines(file)) {
            // A literal with a letter in it is text; a bullet or spacing is not.
            if (Regex("""\b(Text|showSnackbar|UiText\.raw)\(\s*"[^"]*\p{L}""").containsMatchIn(line)) {
                offending += "${file.name}:$n: ${line.trim()}"
            }
        }
        assertTrue("literal UI text: $offending", offending.isEmpty())
    }
}
