package com.rahmanilab.yamora.data.backup

import com.rahmanilab.lexico.fixtures.LexicoV1aSamples
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.domain.model.CardType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import com.rahmanilab.lexico.data.local.entity.CardEntity as V1aCard
import com.rahmanilab.lexico.domain.model.Example as V1aExample
import com.rahmanilab.yamora.domain.model.Example as Example

/**
 * **Lexico 1a compatibility (B2.0.3).** The fixtures in `resources/legacy/lexico-v1a/` were written by the original
 * Lexico 1a code (commit 469b388; see [LexicoV1aProvenanceTest]). Every card must come back with **all** its contents —
 * the meaning from `persianMeaning` in particular — not merely the right number of records; conflicting or malformed
 * legacy meanings refuse the file; current files and exports are unchanged.
 */
class LexicoV1aCompatibilityTest {

    private val json = FullBackupJson

    private fun resource(name: String): String =
        javaClass.getResourceAsStream("/legacy/lexico-v1a/$name")!!.use { it.readBytes().decodeToString() }

    private val v1aBackup get() = resource("full-backup.json")
    private val v1aCardsJson get() = resource("cards-export.json")
    private val v1aCardsCsv get() = resource("cards-export.csv")

    private fun read(text: String) = readFullBackup(BackupSource.of(text), json, text.toByteArray().size.toLong())

    private fun Example.pair() = text to translation
    private fun V1aExample.pair() = text to translation

    private fun deckName(card: V1aCard) = LexicoV1aSamples.decks.first { it.id == card.deckId }.name

    private fun tagsOf(card: V1aCard) =
        LexicoV1aSamples.cardTags.filter { it.cardId == card.id }.map { ref -> LexicoV1aSamples.tags.first { it.id == ref.tagId }.name }

    /** Every field of a restored card against the v1a card it came from. */
    private fun assertSameCard(expected: V1aCard, actual: CardEntity) {
        val where = "card ${expected.word}"
        assertEquals(where, expected.id, actual.id)
        assertEquals(where, expected.deckId, actual.deckId)
        assertEquals(where, CardType.VOCABULARY.name, actual.cardType)
        assertEquals(where, expected.word, actual.word)
        assertEquals(where, expected.partOfSpeech, actual.partOfSpeech)
        assertEquals(where, expected.phonetic, actual.phonetic)
        assertEquals(where, expected.pronunciationHint, actual.pronunciationHint)
        assertEquals("$where: the meaning comes from persianMeaning", expected.persianMeaning, actual.meaning)
        assertEquals(where, expected.englishDefinition, actual.englishDefinition)
        assertEquals(where, expected.examples.map { it.pair() }, actual.examples.map { it.pair() })
        assertEquals(where, expected.synonyms, actual.synonyms)
        assertEquals(where, expected.antonyms, actual.antonyms)
        assertEquals(where, expected.collocations, actual.collocations)
        assertEquals(where, expected.notes, actual.notes)
        assertEquals(where, expected.source, actual.source)
        assertEquals(where, expected.imageUri, actual.imageUri)
        assertEquals(where, expected.languageCode, actual.languageCode)
        assertEquals(where, expected.createdAt, actual.createdAt)
        assertEquals(where, expected.updatedAt, actual.updatedAt)
    }

    /** Every field a card export carries, against the v1a card. */
    private fun assertSameExportedCard(expected: V1aCard, actual: CardExportDto, csv: Boolean) {
        val where = "card ${expected.word}"
        assertEquals(where, deckName(expected), actual.deck)
        assertEquals(where, expected.word, actual.word)
        assertEquals(where, expected.partOfSpeech, actual.partOfSpeech)
        assertEquals(where, expected.phonetic, actual.phonetic)
        assertEquals(where, expected.pronunciationHint, actual.pronunciationHint)
        assertEquals("$where: the meaning comes from persianMeaning", expected.persianMeaning, actual.meaning)
        assertEquals(where, expected.englishDefinition, actual.englishDefinition)
        assertEquals(where, expected.examples.map { it.pair() }, actual.examples.map { it.pair() })
        assertEquals(where, expected.synonyms, actual.synonyms)
        assertEquals(where, expected.antonyms, actual.antonyms)
        assertEquals(where, expected.collocations, actual.collocations)
        assertEquals(where, expected.notes, actual.notes)
        assertEquals(where, expected.source, actual.source)
        assertEquals(where, tagsOf(expected), actual.tags)
        if (!csv) {
            // The CSV format never carried these two (v1a's own limitation).
            assertEquals(where, expected.imageUri, actual.imageUri)
            assertEquals(where, expected.languageCode, actual.languageCode)
        }
    }

    // ---------------------------------------------------------------- full backup

    @Test
    fun aLexico1aFullBackupIsReadWithEveryCardComplete() {
        val backup = (read(v1aBackup) as FullBackupCheck.Valid).backup
        assertEquals(1, backup.version)
        assertEquals(LexicoV1aSamples.cards.size, backup.cards.size)
        LexicoV1aSamples.cards.zip(backup.cards).forEach { (expected, actual) -> assertSameCard(expected, actual) }
        assertEquals("the empty meaning stays empty", "", backup.cards.single { it.word == "café" }.meaning)
        assertEquals("۱. قرار دادن\n۲. مجموعه", backup.cards.single { it.word == "set" }.meaning)
        assertTrue("ZWNJ and direction marks are kept", backup.cards.single { it.word == "Zürich" }.meaning.contains('‏'))

        assertEquals(LexicoV1aSamples.decks.map { Triple(it.id, it.name, it.description) }, backup.decks.map { Triple(it.id, it.name, it.description) })
        assertEquals(LexicoV1aSamples.schedules.map { listOf(it.cardId, it.state, it.dueAt, it.repetitions, it.intervalDays, it.easeFactor, it.learningStepIndex, it.lastReviewedAt) },
            backup.schedules.map { listOf(it.cardId, it.state, it.dueAt, it.repetitions, it.intervalDays, it.easeFactor, it.learningStepIndex, it.lastReviewedAt) })
        assertEquals(LexicoV1aSamples.tags.map { it.id to it.name }, backup.tags.map { it.id to it.name })
        assertEquals(LexicoV1aSamples.cardTags.map { it.cardId to it.tagId }, backup.cardTags.map { it.cardId to it.tagId })
        assertEquals(LexicoV1aSamples.reviewLogs.map { listOf(it.id, it.cardId, it.rating, it.reviewedAt, it.previousIntervalDays, it.nextIntervalDays, it.responseTimeMillis) },
            backup.reviewLogs.map { listOf(it.id, it.cardId, it.rating, it.reviewedAt, it.previousIntervalDays, it.nextIntervalDays, it.responseTimeMillis) })
        assertEquals("no relationship problem", emptyList<String>(), backup.restoreProblems())
    }

    /** The tree reader used for detailed reasons agrees with the streaming reader on every 1a variant below. */
    /** HD-16's check does not touch genuine historical backups: the Lexico 1a fixture has unique deck ids and is read. */
    @Test
    fun theRepeatedDeckIdCheckAcceptsTheGenuineLexico1aBackup() {
        val backup = (read(v1aBackup) as FullBackupCheck.Valid).backup
        assertEquals(emptyList<Long>(), backup.repeatedDeckIds())
        assertTrue((checkFullBackup(v1aBackup, json)) is FullBackupCheck.Valid)
        assertEquals(emptyList<String>(), backup.restoreProblems())
    }

    @Test
    fun bothBackupReadersAgreeOnLexico1aFiles() {
        for (text in listOf(v1aBackup, withCard(0) { it + ("meaning" to JsonPrimitive("different")) }, v1aBackup.take(v1aBackup.length / 2))) {
            assertEquals(checkFullBackup(text, json), read(text))
        }
    }

    /** One card of the 1a backup changed by [change]; the rest as written by Lexico 1a. */
    private fun withCard(index: Int, change: (JsonObject) -> Map<String, JsonElement>): String {
        val root = json.parseToJsonElement(v1aBackup) as JsonObject
        val cards = (root["cards"] as JsonArray).toMutableList()
        cards[index] = JsonObject(change(cards[index] as JsonObject))
        return JsonObject(root + ("cards" to JsonArray(cards))).toString()
    }

    private fun meaningOf(text: String, word: String) = (read(text) as FullBackupCheck.Valid).backup.cards.single { it.word == word }.meaning

    @Test
    fun bothNamesWithTheSameMeaningAreAccepted() {
        assertEquals("مقاوم، دارای توان بازیابی", meaningOf(withCard(0) { it + ("meaning" to it.getValue("persianMeaning")) }, "resilient"))
        // The same meaning with different surrounding spaces: the current field is kept as it is.
        assertEquals(" مقاوم، دارای توان بازیابی ", meaningOf(withCard(0) { it + ("meaning" to JsonPrimitive(" مقاوم، دارای توان بازیابی ")) }, "resilient"))
    }

    @Test
    fun anEmptyNameNeverHidesTheOtherMeaning() {
        assertEquals("مقاوم، دارای توان بازیابی", meaningOf(withCard(0) { it + ("meaning" to JsonPrimitive("")) }, "resilient"))
        assertEquals("new", meaningOf(withCard(3) { it + ("meaning" to JsonPrimitive("new")) }, "café"))
        assertEquals("", meaningOf(withCard(3) { it + ("meaning" to JsonPrimitive("")) }, "café"))
    }

    @Test
    fun twoDifferentMeaningsRefuseTheWholeBackup() {
        val result = read(withCard(0) { it + ("meaning" to JsonPrimitive("resistant")) })
        val problem = (result as FullBackupCheck.Invalid).problem
        assertEquals("the refusal names the card", FileProblem.LegacyMeaning("resilient", null, null), problem)
    }

    @Test
    fun aMalformedLegacyMeaningRefusesTheBackup() {
        for (bad in listOf<JsonElement>(JsonNull, JsonPrimitive(5), JsonPrimitive(true), JsonObject(emptyMap()), JsonArray(emptyList()))) {
            val result = read(withCard(1) { it + ("persianMeaning" to bad) })
            assertTrue("$bad", result is FullBackupCheck.Invalid)
        }
        // Neither name at all: as before, the card is damaged.
        assertTrue(read(withCard(1) { it - "persianMeaning" }) is FullBackupCheck.Invalid)
    }

    /** Writing never uses the old name: a current backup and a current card export are exactly as before. */
    @Test
    fun currentFilesAreWrittenAsBefore() {
        val card = CardEntity(id = 1, deckId = 1, word = "w", meaning = "m", createdAt = 1, updatedAt = 1)
        val backup = json.encodeToString(BackupData.serializer(), BackupData(cards = listOf(card)))
        assertFalse(backup.contains("persianMeaning"))
        assertTrue(backup.contains("\"meaning\": \"m\""))
        assertEquals(card, (read(backup) as FullBackupCheck.Valid).backup.cards.single())
        val export = json.encodeToString(CardsExport.serializer(), CardsExport(cards = listOf(CardExportDto(word = "w", meaning = "m"))))
        assertFalse(export.contains("persianMeaning"))
        assertEquals("m", parseCardsJson(export, json)!!.single().meaning)
    }

    // ---------------------------------------------------------------- JSON card export

    @Test
    fun aLexico1aJsonCardExportImportsEveryCardComplete() {
        val cards = parseCardsJson(v1aCardsJson, json)!!
        assertEquals(LexicoV1aSamples.cards.size, cards.size)
        LexicoV1aSamples.cards.zip(cards).forEach { (expected, actual) -> assertSameExportedCard(expected, actual, csv = false) }
        // The same cards as a bare list (the other shape the importer has always accepted).
        val list = (json.parseToJsonElement(v1aCardsJson) as JsonObject).getValue("cards").toString()
        assertEquals(cards, parseCardsJson(list, json))
    }

    private fun exportWith(card: Map<String, JsonElement>) = JsonObject(mapOf("version" to JsonPrimitive(1), "cards" to JsonArray(listOf(JsonObject(card))))).toString()

    @Test
    fun jsonExportConflictsAndAliasesFollowTheSameRule() {
        val word = "word" to JsonPrimitive("w")
        val legacy = "persianMeaning" to JsonPrimitive("معنی")
        assertEquals("معنی", parseCardsJson(exportWith(mapOf(word, legacy)), json)!!.single().meaning)
        assertEquals("معنی", parseCardsJson(exportWith(mapOf(word, legacy, "back" to JsonPrimitive(""))), json)!!.single().meaning)
        assertEquals("معنی", parseCardsJson(exportWith(mapOf(word, legacy, "meaning" to JsonPrimitive("معنی"))), json)!!.single().meaning)
        assertEquals("current", parseCardsJson(exportWith(mapOf(word, "persianMeaning" to JsonPrimitive(""), "answer" to JsonPrimitive("current"))), json)!!.single().meaning)
        for (current in listOf("meaning", "back", "answer")) {
            try {
                parseCardsJson(exportWith(mapOf(word, legacy, current to JsonPrimitive("other"))), json)
                fail("$current + persianMeaning with different values must be refused")
            } catch (e: LegacyMeaningException) {
                assertEquals("w", e.card)
            }
        }
        try {
            parseCardsJson(exportWith(mapOf(word, "persianMeaning" to JsonPrimitive(3))), json)
            fail("a meaning that is not text must be refused")
        } catch (e: LegacyMeaningException) {
            // expected
        }
    }

    @Test
    fun malformedJsonIsStillNotACardExport() {
        for (text in listOf("", "{", "not json", "42", v1aCardsJson.take(v1aCardsJson.length / 2))) assertNull(text, parseCardsJson(text, json))
    }

    // ---------------------------------------------------------------- CSV card export

    @Test
    fun aLexico1aCsvExportImportsEveryCardComplete() {
        val cards = parseCardsCsv(v1aCardsCsv)
        assertEquals(LexicoV1aSamples.cards.size, cards.size)
        LexicoV1aSamples.cards.zip(cards).forEach { (expected, actual) -> assertSameExportedCard(expected, actual, csv = true) }
    }

    @Test
    fun theLegacyColumnIsFoundWhateverItsCase() {
        for (name in listOf("PersianMeaning", "PERSIANMEANING", " persianmeaning ")) {
            assertEquals("معنی", parseCardsCsv("word,$name\nw,معنی\n").single().meaning)
        }
    }

    @Test
    fun csvConflictsFollowTheSameRule() {
        assertEquals("معنی", parseCardsCsv("word,meaning,persianMeaning\nw,معنی,معنی\n").single().meaning)
        assertEquals("معنی", parseCardsCsv("word,meaning,persianMeaning\nw,,معنی\n").single().meaning)
        assertEquals("current", parseCardsCsv("word,back,persianMeaning\nw,current,\n").single().meaning)
        try {
            parseCardsCsv("word,meaning,persianMeaning\nfirst,a,a\nsecond,current,old\n")
            fail("different meanings in the two columns must be refused")
        } catch (e: LegacyMeaningException) {
            assertEquals("the refusal names the card and its place in the file", FileProblem.LegacyMeaning("second", 2, null), e.problem)
        }
    }

    /** Files without the old column read exactly as before (Yamora layout, Q&A headers, no header at all). */
    @Test
    fun csvFilesWithoutTheOldColumnAreUnchanged() {
        assertEquals("m", parseCardsCsv("word,meaning\nw,m\n").single().meaning)
        assertEquals("b", parseCardsCsv("Front,Back\nf,b\n").single().meaning)
        assertEquals("b", parseCardsCsv("f,b\n").single().meaning)
        // Without a header, a value "persianMeaning" in the data is just data.
        assertEquals("persianMeaning", parseCardsCsv("f,persianMeaning\n").single().meaning)
    }
}
