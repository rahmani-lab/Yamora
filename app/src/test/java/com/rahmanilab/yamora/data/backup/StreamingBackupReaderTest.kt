package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * B2.0.2b: restore and merge read the user's file by **streaming** ([readFullBackup]) instead of loading it as text and
 * a JSON tree. The streaming reader must accept and reject exactly what [checkFullBackup] (B2.0.1) does — checked here
 * on the documents of [BackupValidationTest] and on systematic mutations of real backups, in both the exported
 * (pretty) and the recovery (compact) format.
 */
class StreamingBackupReaderTest {

    private val json = FullBackupJson

    private fun card(id: Long, deck: Long) = CardEntity(id = id, deckId = deck, word = "w$id", meaning = "m", createdAt = 1, updatedAt = 1)

    private val full = BackupData(
        version = 3,
        exportedAt = 42,
        languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "en", targetCode = "fa", createdAt = 1, name = "EN-FA")),
        decks = listOf(DeckEntity(id = 1, name = "A", createdAt = 1), DeckEntity(id = 2, name = "B", createdAt = 1, parentId = 1)),
        cards = listOf(card(10, 1), card(11, 2)),
        schedules = listOf(CardScheduleEntity(cardId = 10, dueAt = 1, state = "REVIEW", intervalDays = 4)),
        tags = listOf(TagEntity(id = 5, name = "t")),
        cardTags = listOf(CardTagCrossRef(cardId = 10, tagId = 5)),
        cardLinks = listOf(CardLinkCrossRef(cardId = 10, linkedCardId = 11)),
        reviewLogs = listOf(ReviewLogEntity(cardId = 11, rating = 3, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 1)),
        readingBooks = listOf(ReadingBookEntity(id = 7, title = "b", createdAt = 1, updatedAt = 1, deckId = 1)),
        readingChapters = listOf(ReadingChapterEntity(bookId = 7, title = "c", orderIndex = 0, content = "x", createdAt = 1, updatedAt = 1))
    )

    private fun stream(text: String, sizeKnown: Boolean = true) =
        readFullBackup(BackupSource.of(text), json, if (sizeKnown) text.toByteArray().size.toLong() else null)

    /** Same verdict; same backup when valid; same reason when invalid and the size is known (small files). */
    private fun assertSameAsCheck(text: String) {
        val expected = checkFullBackup(text, json)
        val actual = stream(text)
        when (expected) {
            is FullBackupCheck.Valid -> assertEquals(text.take(200), expected, actual)
            is FullBackupCheck.Invalid -> {
                assertTrue("accepted by the stream reader only: ${text.take(200)}", actual is FullBackupCheck.Invalid)
                assertEquals(text.take(200), expected.problem, (actual as FullBackupCheck.Invalid).problem)
                // Without a known size (or for a large file) the verdict is the same; only the wording is generic.
                assertTrue(stream(text, sizeKnown = false) is FullBackupCheck.Invalid)
            }
        }
    }

    @Test
    fun realBackupsInBothFormatsAreReadIdentically() {
        for (format in listOf(FullBackupJson, CompactBackupJson)) {
            val text = format.encodeToString(BackupData.serializer(), full)
            assertEquals(FullBackupCheck.Valid(full), stream(text))
            assertSameAsCheck(text)
        }
        assertSameAsCheck(json.encodeToString(BackupData.serializer(), BackupData()))
    }

    @Test
    fun historicalVersionsAreRead() {
        val v1 = """{"version":1,"exportedAt":5,"decks":[{"id":1,"name":"D","createdAt":1}],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        assertSameAsCheck(v1)
        assertTrue(stream(v1) is FullBackupCheck.Valid)
        // A v2 backup: workspaces and links, no reading library yet.
        val v2 = """{"version":2,"exportedAt":5,"languagePairs":[],"decks":[],"cards":[],"schedules":[],"tags":[],"cardTags":[],"cardLinks":[],"reviewLogs":[]}"""
        assertSameAsCheck(v2)
        assertTrue(stream(v2) is FullBackupCheck.Valid)
    }

    /**
     * HD-16: a repeated deck id is refused by both readers with the same actionable reason — in both formats, for
     * identical and for differing records, and whatever else the file holds. Never deduplicated.
     */
    @Test
    fun repeatedDeckIdsAreRefusedByBothReaders() {
        val differing = full.copy(decks = full.decks + DeckEntity(id = 2, name = "Another B", createdAt = 1))
        val identical = full.copy(decks = full.decks + full.decks.first())
        val many = full.copy(decks = (1L..5L).flatMap { listOf(DeckEntity(id = it, name = "x", createdAt = 1), DeckEntity(id = it, name = "y", createdAt = 1)) })
        for (format in listOf(FullBackupJson, CompactBackupJson)) {
            for ((backup, ids) in listOf(differing to listOf("2"), identical to listOf("1"), many to listOf("1", "2", "3"))) {
                val text = format.encodeToString(BackupData.serializer(), backup)
                assertSameAsCheck(text)
                val problem = (stream(text) as FullBackupCheck.Invalid).problem as FileProblem.RepeatedIdentities
                assertEquals(problem.toString(), ids, problem.conflicts.single { it.kind == IdentityKind.DECK_ID }.examples)
                assertTrue("also without a known size", stream(text, sizeKnown = false) is FullBackupCheck.Invalid)
            }
        }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), many.repeatedDeckIds())
        assertEquals(emptyList<Long>(), full.repeatedDeckIds())
    }

    @Test
    fun theDocumentsCheckFullBackupRejectsAreRejected() {
        for (text in listOf(
            "", "{", "[]", "null", "42", "\"text\"", "{}",
            """{"name":"shopping","items":["milk"]}""",
            """{"theme_mode":"DARK","daily_new_limit":20,"excluded_deck_ids":["4"]}""",
            """{"version":3}""",
            """{"version":3,"decks":5,"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}""",
            """{"version":3,"decks":[{"id":"x"}],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}""",
            json.encodeToString(CardsExport.serializer(), CardsExport(version = 1)),
            json.encodeToString(GeneralCardsExport.serializer(), GeneralCardsExport()),
            json.encodeToString(SelectiveBundle.serializer(), SelectiveBundle())
        )) {
            assertSameAsCheck(text)
        }
    }

    @Test
    fun versionsAreCheckedTheSameWay() {
        fun withVersion(v: String) = """{"version":$v,"decks":[],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        for (v in listOf("0", "-1", "1", "2", "3", "${CURRENT_FULL_BACKUP_VERSION + 1}", "\"3\"", "3.5", "true", "null", "{}", "[]", "99999999999")) {
            assertSameAsCheck(withVersion(v))
        }
        assertEquals(FileProblem.NewerFormat(CURRENT_FULL_BACKUP_VERSION + 1), (stream(withVersion("${CURRENT_FULL_BACKUP_VERSION + 1}")) as FullBackupCheck.Invalid).problem)
    }

    /** A file shaped like a full backup that also says it is a selective export is rejected by both readers. */
    @Test
    fun aStringFormatKeyIsRejected() {
        val text = json.encodeToString(BackupData.serializer(), full).replaceFirst("{", """{"format":"lingodo-bundle",""")
        assertSameAsCheck(text)
        assertTrue(stream(text) is FullBackupCheck.Invalid)
    }

    /**
     * Systematic mutations of a real backup: every top-level key removed, or replaced by each wrong type; an extra
     * unknown key; trailing garbage; truncation. The stream reader's verdict matches [checkFullBackup] for every one.
     */
    @Test
    fun mutationsOfARealBackupGetTheSameVerdict() {
        val root = json.parseToJsonElement(json.encodeToString(BackupData.serializer(), full)) as JsonObject
        val replacements: List<JsonElement> = listOf(
            JsonNull, JsonPrimitive(5), JsonPrimitive("x"), JsonPrimitive(true), JsonObject(emptyMap()), JsonArray(emptyList()),
            JsonArray(listOf(JsonPrimitive(1))), JsonArray(listOf(JsonObject(emptyMap())))
        )
        var cases = 0
        for (key in root.keys) {
            assertSameAsCheck(JsonObject(root - key).toString()); cases++
            for (r in replacements) {
                assertSameAsCheck(JsonObject(root + (key to r)).toString()); cases++
            }
        }
        assertSameAsCheck(JsonObject(root + ("somethingNew" to JsonPrimitive(1))).toString())
        val text = root.toString()
        for (suffix in listOf(" ", "\n", "x", "{}", ",", "]")) assertSameAsCheck(text + suffix)
        for (cut in listOf(1, 10, text.length / 2, text.length - 1)) assertSameAsCheck(text.take(cut))
        assertTrue(cases > 100)
    }

    /** Every entity array with one element whose field has the wrong type: rejected by both (a damaged backup). */
    @Test
    fun aDamagedEntityIsRejected() {
        val root = json.parseToJsonElement(json.encodeToString(BackupData.serializer(), full)) as JsonObject
        for ((key, value) in root) {
            val first = (value as? JsonArray)?.firstOrNull() as? JsonObject ?: continue
            for (field in first.keys) {
                val damaged = JsonObject(root + (key to JsonArray(listOf(JsonObject(first + (field to JsonObject(emptyMap())))))))
                assertSameAsCheck(damaged.toString())
            }
        }
    }

    @Test
    fun theSourceIsReadAsAStreamAndClosed() {
        val text = json.encodeToString(BackupData.serializer(), full)
        var opened = 0
        var closed = 0
        val source = BackupSource {
            opened++
            object : ByteArrayInputStream(text.toByteArray()) {
                override fun close() { closed++; super.close() }
            }
        }
        assertEquals(FullBackupCheck.Valid(full), readFullBackup(source, json, text.length.toLong()))
        assertEquals("a valid file is read once", 1, opened)
        assertEquals(opened, closed)

        // A small rejected file is read a second time, only to name what it is; both streams are closed.
        opened = 0; closed = 0
        val cardExport = json.encodeToString(CardsExport.serializer(), CardsExport(version = 1))
        val rejecting = BackupSource {
            opened++
            object : ByteArrayInputStream(cardExport.toByteArray()) {
                override fun close() { closed++; super.close() }
            }
        }
        assertEquals(FileProblem.CardExport, (readFullBackup(rejecting, json, cardExport.length.toLong()) as FullBackupCheck.Invalid).problem)
        assertEquals(2, opened)
        assertEquals(opened, closed)
    }

    /** A file the system cannot read (an I/O error) is rejected, not mistaken for a backup or thrown at the screen. */
    @Test
    fun anUnreadableFileIsRejected() {
        val failing = BackupSource {
            object : InputStream() {
                override fun read(): Int = throw java.io.IOException("device error")
            }
        }
        assertTrue(readFullBackup(failing, json, null) is FullBackupCheck.Invalid)
    }

    /** Cancelling the caller stops the read with a CancellationException — never a verdict on the file. */
    @Test
    fun cancellationStopsTheReadAndIsNotAVerdict() {
        val text = json.encodeToString(BackupData.serializer(), full)
        val job = Job().apply { cancel() }
        try {
            readFullBackup(BackupSource { CancellableInputStream(text.byteInputStream(), job) }, json, text.length.toLong())
            fail("a cancelled read must not produce a verdict")
        } catch (e: CancellationException) {
            // expected
        }
        // A live job does not get in the way.
        val live = Job()
        assertEquals(FullBackupCheck.Valid(full), readFullBackup(BackupSource { CancellableInputStream(text.byteInputStream(), live) }, json, null))
    }
}
