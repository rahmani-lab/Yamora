package com.rahmanilab.yamora.data.backup

import com.rahmanilab.lexico.fixtures.LexicoV1aSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * **The Lexico 1a fixtures are genuine (B2.0.3).** They are the output of the original Lexico 1a code — commit
 * `469b388` of this repository — not hand-written imitations:
 *
 * * the v1a classes under `src/test/java/com/rahmanilab/lexico/` are byte-for-byte copies of that commit's files
 *   (checked here against their SHA-256, which anyone can recompute with
 *   `git show 469b388:app/src/main/java/com/rahmanilab/lexico/<path> | sha256sum`);
 * * v1a's private export code (`Csv`, `toExportDto`, the `Json` configuration) is extracted unchanged from that
 *   commit's `ImportExportRepository.kt`, kept whole in the test resources, and checked here block by block;
 * * the fixtures are regenerated here with that code and must equal the committed files byte for byte.
 *
 * The v1a classes are compiled against the real Room annotations of this project (they carry no serialization
 * behaviour) with the same Kotlin and kotlinx-serialization versions Lexico 1a used (2.0.21 / 1.7.3).
 */
class LexicoV1aProvenanceTest {

    private val v1aSources = File("src/test/java/com/rahmanilab/lexico")

    /** SHA-256 of each file at commit 469b388 (`git show 469b388:app/src/main/java/com/rahmanilab/lexico/<path>`). */
    private val verbatim = mapOf(
        "data/backup/BackupModels.kt" to "648c6f71f800bad14e61bdd271bb68d4b5427bc71a7dfbef049e1233351e6ea0",
        "data/local/entity/CardEntity.kt" to "504f7c5e800dd8177e9267db3bfff124fb6140cfb54cd602b6c6d171840eaa1b",
        "data/local/entity/CardScheduleEntity.kt" to "fd4aa6dd2c245cf7b9e17b998d660b1e9dc2f4958f5bfc412275439f026efcb4",
        "data/local/entity/CardTagCrossRef.kt" to "01525d25c3692735673ba41d42eb05ffe5b787ff4c8584c3643186531843503e",
        "data/local/entity/DeckEntity.kt" to "5adaf92e843f6682b6f0841e0e30ef853c340063fdeabba3e15919a374e9ff84",
        "data/local/entity/ReviewLogEntity.kt" to "7884a255e4cbfc3eb8a4ade9daae276305e340123ba29cf30782be900c12bfc9",
        "data/local/entity/TagEntity.kt" to "4c33b4301adfad4d7f6a1f62bf78e17304f3f7b2a931cb05ca62bfca55b61385",
        "data/local/relation/CardWithDetails.kt" to "bd241fb13ff3ca64808f06866845fb31f4af7cfe96a012806a4d9831f525b7d6",
        "domain/model/Example.kt" to "35062cd202de8a2b2c0fcfa0b29c99299aa65fc7b35cd73993f116967d397abe"
    )

    /** `data/backup/ImportExportRepository.kt` at 469b388, kept whole as a resource. */
    private val originalRepositorySha = "259ddf9a398a6ae8eeefaf8089ed824da8b4f6d3a36841df1f94f958c9f179d9"

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun resourceBytes(name: String): ByteArray =
        javaClass.getResourceAsStream("/legacy/lexico-v1a/$name")!!.use { it.readBytes() }

    @Test
    fun theV1aClassesAreUnchangedCopiesOfCommit469b388() {
        for ((path, sha) in verbatim) assertEquals(path, sha, sha256(File(v1aSources, path).readBytes()))
    }

    @Test
    fun theV1aExportCodeIsExtractedUnchanged() {
        val original = resourceBytes("source/ImportExportRepository.kt.txt")
        assertEquals(originalRepositorySha, sha256(original))
        val originalText = original.decodeToString()
        val extract = File(v1aSources, "data/backup/LexicoV1aExportCode.kt").readText()
        val blocks = Regex("""// ---- BEGIN VERBATIM: ([^\n]+)\n(.*?)[ ]*// ---- END VERBATIM""", RegexOption.DOT_MATCHES_ALL).findAll(extract).toList()
        assertEquals("toExportDto, Csv and the Json configuration", 3, blocks.size)
        for (block in blocks) {
            val (name, body) = block.destructured
            assertTrue("$name is not verbatim", body.isNotBlank() && originalText.contains(body))
        }
    }

    /**
     * The committed fixtures must be exactly what the v1a code writes for [LexicoV1aSamples]. To regenerate them after
     * changing the samples, run this test once with the environment variable `YAMORA_WRITE_LEXICO_V1A_FIXTURES=1`.
     */
    @Test
    fun theFixturesAreExactlyWhatLexico1aWrites() {
        if (System.getenv("YAMORA_WRITE_LEXICO_V1A_FIXTURES") == "1") {
            val dir = File("src/test/resources/legacy/lexico-v1a")
            File(dir, "full-backup.json").writeText(LexicoV1aSamples.fullBackup())
            File(dir, "cards-export.json").writeText(LexicoV1aSamples.cardsJson())
            File(dir, "cards-export.csv").writeText(LexicoV1aSamples.cardsCsv())
        }
        assertEquals(LexicoV1aSamples.fullBackup(), resourceBytes("full-backup.json").decodeToString())
        assertEquals(LexicoV1aSamples.cardsJson(), resourceBytes("cards-export.json").decodeToString())
        assertEquals(LexicoV1aSamples.cardsCsv(), resourceBytes("cards-export.csv").decodeToString())
    }
}
