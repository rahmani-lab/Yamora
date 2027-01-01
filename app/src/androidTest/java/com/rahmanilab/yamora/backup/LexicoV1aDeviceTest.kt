package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.unchanged
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Lexico 1a files on the real pipeline (B2.0.3).** The genuine Lexico 1a full backup, JSON card export and CSV card
 * export (written by the original 469b388 code; see the JVM `LexicoV1aProvenanceTest`) are restored, merged and
 * imported into an isolated database, and every card is compared field by field with the file itself — the expected
 * values are read straight from the file's JSON, independently of the compatibility code under test.
 */
@RunWith(AndroidJUnit4::class)
class LexicoV1aDeviceTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String): String =
        InstrumentationRegistry.getInstrumentation().context.assets.open("lexico-v1a/$name").use { it.readBytes().decodeToString() }

    private inner class Rig(val env: HierarchyTestEnv) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun details(): List<CardWithDetails> = runBlocking { env.db.cardDao().getAllWithDetails() }
        fun deckName(id: Long) = runBlocking { env.db.deckDao().getAll() }.first { it.id == id }.name
    }

    private fun rig(block: Rig.() -> Unit) {
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                runBlocking { env.settings.setActivePairId(1L) }
                Rig(env).block()
            }
        }
    }

    // ---------------------------------------------------------------- the oracle: the files themselves

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.strings(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.examples() = getValue("examples").jsonArray.map { it.jsonObject.text("text") to it.jsonObject.text("translation") }

    private fun cardsOf(file: String): List<JsonObject> =
        FullBackupJson.parseToJsonElement(asset(file)).jsonObject.getValue("cards").jsonArray.map { it.jsonObject }

    /** The fields every card file carries, against a card in the database. */
    private fun assertContent(expected: JsonObject, actual: CardEntity, csv: Boolean = false) {
        val where = "card ${expected.text("word")}"
        assertEquals(where, expected.text("word"), actual.word)
        assertEquals(where, expected.text("partOfSpeech"), actual.partOfSpeech)
        assertEquals(where, expected.text("phonetic"), actual.phonetic)
        assertEquals(where, expected.text("pronunciationHint"), actual.pronunciationHint)
        assertEquals("$where: the meaning is the file's persianMeaning", expected.text("persianMeaning"), actual.meaning)
        assertEquals(where, expected.text("englishDefinition"), actual.englishDefinition)
        assertEquals(where, expected.examples(), actual.examples.map { it.text to it.translation })
        assertEquals(where, expected.strings("synonyms"), actual.synonyms)
        assertEquals(where, expected.strings("antonyms"), actual.antonyms)
        assertEquals(where, expected.strings("collocations"), actual.collocations)
        assertEquals(where, expected.text("notes"), actual.notes)
        assertEquals(where, expected.text("source"), actual.source)
        if (!csv) {
            assertEquals(where, (expected.getValue("imageUri") as? JsonPrimitive)?.takeIf { it.isString }?.content, actual.imageUri)
            assertEquals(where, expected.text("languageCode"), actual.languageCode)
        }
    }

    // ---------------------------------------------------------------- full backup

    @Test
    fun restoringALexico1aBackupKeepsEveryCardAndItsMeaning() = rig {
        val result = runBlocking { repo.restoreBackupJson(asset("full-backup.json"), SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        val expected = cardsOf("full-backup.json")
        val cards = runBlocking { env.db.cardDao().getAllCards() }.sortedBy { it.id }
        assertEquals(expected.size, cards.size)
        expected.zip(cards).forEach { (e, a) ->
            assertEquals(e.getValue("id").jsonPrimitive.long, a.id)
            assertEquals(e.getValue("deckId").jsonPrimitive.long, a.deckId)
            assertEquals(e.getValue("createdAt").jsonPrimitive.long, a.createdAt)
            assertEquals(e.getValue("updatedAt").jsonPrimitive.long, a.updatedAt)
            assertContent(e, a)
        }
        val file = FullBackupJson.parseToJsonElement(asset("full-backup.json")).jsonObject
        val sql = env.db.openHelper.readableDatabase
        for ((table, key) in listOf("card_schedule" to "schedules", "review_logs" to "reviewLogs", "tags" to "tags", "card_tag_cross_ref" to "cardTags", "decks" to "decks")) {
            assertEquals(table, file.getValue(key).jsonArray.size, sql.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getInt(0) })
        }
        val tagged = details().single { it.card.word == "resilient" }
        assertEquals(listOf("واژگان"), tagged.tags.map { it.name })
        assertEquals("REVIEW", tagged.schedule!!.state)
    }

    /** Merging a 1a backup adds its cards with their meanings; merging it again adds nothing (duplicate detection). */
    @Test
    fun mergingALexico1aBackupAddsEveryCardOnce() = rig {
        val before = snapshot().rows("cards")
        val first = runBlocking { repo.mergeBackupJson(asset("full-backup.json"), SafetyBackup.SKIP) }
        assertTrue(first.message, first.success)
        val expected = cardsOf("full-backup.json")
        assertEquals(before + expected.size, snapshot().rows("cards"))
        val byWord = details().associateBy { it.card.word }
        for (e in expected) assertContent(e, byWord.getValue(e.text("word")).card)
        val again = runBlocking { repo.mergeBackupJson(asset("full-backup.json"), SafetyBackup.SKIP) }
        assertTrue(again.message, again.success)
        assertEquals(before + expected.size, snapshot().rows("cards"))
    }

    // ---------------------------------------------------------------- card exports

    @Test
    fun importingALexico1aJsonExportKeepsEveryCardAndItsMeaning() = rig {
        val result = runBlocking { repo.importJson(asset("cards-export.json")) }
        assertTrue(result.message, result.success)
        val expected = cardsOf("cards-export.json")
        assertEquals(result.message, expected.size, result.imported)
        val byWord = details().associateBy { it.card.word }
        for (e in expected) {
            val card = byWord.getValue(e.text("word"))
            assertContent(e, card.card)
            assertEquals(e.text("deck"), deckName(card.card.deckId))
            assertEquals(e.strings("tags").toSet(), card.tags.map { it.name }.toSet())
        }
    }

    @Test
    fun importingALexico1aCsvExportKeepsEveryCardAndItsMeaning() = rig {
        val result = runBlocking { repo.importCsv(asset("cards-export.csv")) }
        assertTrue(result.message, result.success)
        val expected = cardsOf("cards-export.json") // the same cards, written by v1a as JSON
        assertEquals(result.message, expected.size, result.imported)
        val byWord = details().associateBy { it.card.word }
        for (e in expected) {
            val card = byWord.getValue(e.text("word"))
            assertContent(e, card.card, csv = true)
            assertEquals(e.text("deck"), deckName(card.card.deckId))
            assertEquals(e.strings("tags").toSet(), card.tags.map { it.name }.toSet())
        }
    }

    // ---------------------------------------------------------------- refused files change nothing

    /**
     * The genuine file with a conflicting meaning on its **last** card: every card before it would already have been
     * written if a reader worked card by card, so an unchanged database shows the whole file was refused up front.
     */
    private fun withConflict(file: String): String {
        val root = FullBackupJson.parseToJsonElement(asset(file)).jsonObject
        val cards = root.getValue("cards").jsonArray.map { it.jsonObject }.toMutableList()
        cards[cards.lastIndex] = JsonObject(cards.last() + ("meaning" to JsonPrimitive("a different meaning")))
        return JsonObject(root + ("cards" to JsonArray(cards))).toString()
    }

    @Test
    fun aConflictingLexico1aFileChangesNothing() = rig {
        val before = snapshot()
        val restore = runBlocking { repo.restoreBackupJson(withConflict("full-backup.json"), SafetyBackup.SKIP) }
        assertFalse(restore.success)
        assertEquals(restore.message, FileProblem.LegacyMeaning("Zürich", null, null), restore.problem)
        val merge = runBlocking { repo.mergeBackupJson(withConflict("full-backup.json"), SafetyBackup.SKIP) }
        assertFalse(merge.success)
        val json = runBlocking { repo.importJson(withConflict("cards-export.json")) }
        assertFalse(json.success)
        assertTrue(json.message, json.problem is FileProblem.LegacyMeaning && json.unchanged)
        // The genuine CSV with a "meaning" column added after the others: empty (missing) on every card except the
        // last, a single-line record, where it differs. Multi-line quoted records in between stay untouched.
        val text = asset("cards-export.csv").trimEnd('\n')
        val header = text.substringBefore('\n')
        val lastRecord = text.substringAfterLast('\n')
        val middle = text.removePrefix(header).removeSuffix(lastRecord)
        val conflictingCsv = "$header,meaning$middle$lastRecord,a different meaning\n"
        val csv = runBlocking { repo.importCsv(conflictingCsv) }
        assertFalse(csv.success)
        assertEquals(csv.message, FileProblem.LegacyMeaning("Zürich", 6, null), csv.problem)
        assertEquals(before, snapshot())
        assertFalse("the restore marker was not left behind", runBlocking { env.settings.isFullRestorePending() })
    }
}
