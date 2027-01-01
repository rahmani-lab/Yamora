package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2.0.1: the pre-restore validation rejects exactly what the database's foreign keys would reject. */
class BackupValidationTest {

    private fun card(id: Long, deck: Long) = CardEntity(id = id, deckId = deck, word = "w$id", meaning = "m", createdAt = 1, updatedAt = 1)

    private val valid = BackupData(
        decks = listOf(DeckEntity(id = 1, name = "A", createdAt = 1), DeckEntity(id = 2, name = "B", createdAt = 1, parentId = 1)),
        cards = listOf(card(10, 1), card(11, 2)),
        schedules = listOf(CardScheduleEntity(cardId = 10, dueAt = 1)),
        tags = listOf(TagEntity(id = 5, name = "t")),
        cardTags = listOf(CardTagCrossRef(cardId = 10, tagId = 5)),
        cardLinks = listOf(CardLinkCrossRef(cardId = 10, linkedCardId = 11)),
        reviewLogs = listOf(ReviewLogEntity(cardId = 11, rating = 3, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 1)),
        readingBooks = listOf(ReadingBookEntity(id = 7, title = "b", createdAt = 1, updatedAt = 1, deckId = 1)),
        readingChapters = listOf(ReadingChapterEntity(bookId = 7, title = "c", orderIndex = 0, content = "x", createdAt = 1, updatedAt = 1, deckId = 2))
    )

    @Test
    fun aConsistentBackupHasNoProblems() = assertEquals(emptyList<String>(), valid.restoreProblems())

    @Test
    fun anEmptyBackupHasNoProblems() = assertEquals(emptyList<String>(), BackupData().restoreProblems())

    @Test
    fun softReferencesAreNotRejected() {
        // A missing parent deck, a deck in an unknown workspace and reading links to missing decks restored before; they still must.
        val legacy = valid.copy(
            decks = valid.decks + DeckEntity(id = 3, name = "Orphan", createdAt = 1, languagePairId = 99, parentId = 999),
            readingBooks = valid.readingBooks.map { it.copy(deckId = 12345) }
        )
        assertEquals(emptyList<String>(), legacy.restoreProblems())
    }

    @Test
    fun everyEnforcedRelationshipIsChecked() {
        val broken = valid.copy(
            cards = valid.cards + card(12, 42),
            schedules = valid.schedules + CardScheduleEntity(cardId = 99, dueAt = 1),
            reviewLogs = valid.reviewLogs + ReviewLogEntity(cardId = 99, rating = 1, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 0),
            cardTags = valid.cardTags + CardTagCrossRef(cardId = 10, tagId = 77),
            cardLinks = valid.cardLinks + CardLinkCrossRef(cardId = 10, linkedCardId = 99),
            readingChapters = valid.readingChapters + ReadingChapterEntity(bookId = 8, title = "c", orderIndex = 1, content = "x", createdAt = 1, updatedAt = 1)
        )
        val problems = broken.restoreProblems()
        assertEquals(6, problems.size)
        assertTrue(problems.all { it.count == 1 })
    }

    // ---------------------------------------------------------------- recognising a full backup (B2.0.1 review)

    /** The same configuration the repository reads backups with. */
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    private fun problem(text: String) = (checkFullBackup(text, json) as FullBackupCheck.Invalid).problem

    @Test
    fun aRealBackupIsRecognised() {
        val check = checkFullBackup(json.encodeToString(BackupData.serializer(), valid), json)
        assertEquals(valid, (check as FullBackupCheck.Valid).backup)
        assertTrue(check.backup.hasLearningData)
    }

    /** Every historical full backup (Lexico v1 onward) carried these keys; v1 had no workspaces, links or reading data. */
    @Test
    fun aVersion1BackupIsRecognised() {
        val v1 = """{"version":1,"exportedAt":5,"decks":[{"id":1,"name":"D","createdAt":1}],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        assertTrue(checkFullBackup(v1, json) is FullBackupCheck.Valid)
    }

    @Test
    fun aLegitimateEmptyBackupIsValidButHasNoLearningData() {
        val check = checkFullBackup(json.encodeToString(BackupData.serializer(), BackupData()), json)
        assertFalse((check as FullBackupCheck.Valid).backup.hasLearningData)
    }

    @Test
    fun documentsThatMerelyParseAreNotBackups() {
        for (text in listOf(
            "", "{", "[]", "null", "42", "\"text\"", "{}",
            """{"name":"shopping","items":["milk"]}""",
            """{"theme_mode":"DARK","daily_new_limit":20,"excluded_deck_ids":["4"]}""",
            """{"version":3}""",
            """{"version":3,"decks":5,"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        )) {
            assertTrue(text, checkFullBackup(text, json) is FullBackupCheck.Invalid)
        }
    }

    @Test
    fun otherExportFormatsAreNamed() {
        assertEquals(FileProblem.CardExport, problem(json.encodeToString(CardsExport.serializer(), CardsExport(version = 1))))
        assertEquals(FileProblem.CardExport, problem(json.encodeToString(GeneralCardsExport.serializer(), GeneralCardsExport())))
        assertEquals(FileProblem.SelectiveExport, problem(json.encodeToString(SelectiveBundle.serializer(), SelectiveBundle())))
    }

    @Test
    fun unsupportedVersionsAreRejected() {
        fun withVersion(v: String) = """{"version":$v,"decks":[],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        assertEquals(FileProblem.NewerFormat(CURRENT_FULL_BACKUP_VERSION + 1), problem(withVersion("${CURRENT_FULL_BACKUP_VERSION + 1}")))
        assertTrue(checkFullBackup(withVersion("0"), json) is FullBackupCheck.Invalid)
        assertTrue(checkFullBackup(withVersion("\"3\""), json) is FullBackupCheck.Invalid)
        assertTrue(checkFullBackup(withVersion("3.5"), json) is FullBackupCheck.Invalid)
        assertTrue(checkFullBackup(withVersion("$CURRENT_FULL_BACKUP_VERSION"), json) is FullBackupCheck.Valid)
    }

    @Test
    fun aDamagedBackupIsRejected() {
        val damaged = """{"version":3,"decks":[{"id":"x"}],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        assertEquals(FileProblem.Damaged, problem(damaged))
    }

    /**
     * B2.3: a generated id of 0 means "not set" and identifies no record, so a reference to 0 never resolves — in a restore
     * it is a reference to a record that is not in the backup (refused before anything is written), and a merge refuses
     * any reference to 0. Records without an id that nothing refers to stay accepted.
     */
    @Test
    fun aReferenceToIdZeroNeverResolves() {
        val withZeros = valid.copy(
            decks = valid.decks + DeckEntity(id = 0, name = "no id", createdAt = 1),
            cards = valid.cards + card(0, 1) + card(0, 2),
            tags = valid.tags + TagEntity(id = 0, name = "no id")
        )
        assertEquals("records with id 0 and no references to them are fine", emptyList<ReferenceProblem>(), withZeros.restoreProblems())
        assertEquals(emptyList<ReferenceProblem>(), withZeros.zeroIdReferenceProblems())

        val toZero = withZeros.copy(
            cards = withZeros.cards + card(20, 0),
            schedules = valid.schedules + CardScheduleEntity(cardId = 0, dueAt = 1),
            reviewLogs = valid.reviewLogs + ReviewLogEntity(cardId = 0, rating = 3, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 1),
            cardTags = valid.cardTags + CardTagCrossRef(cardId = 10, tagId = 0) + CardTagCrossRef(cardId = 0, tagId = 5),
            cardLinks = valid.cardLinks + CardLinkCrossRef(cardId = 0, linkedCardId = 10),
            readingBooks = valid.readingBooks + ReadingBookEntity(id = 0, title = "no id", createdAt = 1, updatedAt = 1),
            readingChapters = valid.readingChapters + ReadingChapterEntity(bookId = 0, title = "c", orderIndex = 1, content = "x", createdAt = 1, updatedAt = 1)
        )
        assertEquals(
            listOf(
                ReferenceProblem(ReferenceKind.CARD_TO_DECK, 1),
                ReferenceProblem(ReferenceKind.SCHEDULE_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.REVIEW_LOG_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.TAG_LINK_TO_CARD_OR_TAG, 2),
                ReferenceProblem(ReferenceKind.CARD_LINK_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.CHAPTER_TO_BOOK, 1)
            ),
            toZero.restoreProblems()
        )
        assertEquals(
            listOf(
                ReferenceProblem(ReferenceKind.CARD_TO_DECK, 1),
                ReferenceProblem(ReferenceKind.SCHEDULE_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.REVIEW_LOG_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.TAG_LINK_TO_CARD_OR_TAG, 2),
                ReferenceProblem(ReferenceKind.CARD_LINK_TO_CARD, 1),
                ReferenceProblem(ReferenceKind.CHAPTER_TO_BOOK, 1)
            ),
            toZero.zeroIdReferenceProblems()
        )
        // A deck's parent 0 is a missing parent: repaired by the restore, not refused.
        assertEquals(emptyList<String>(), withZeros.copy(decks = withZeros.decks + DeckEntity(id = 3, name = "C", createdAt = 1, parentId = 0)).restoreProblems())
    }
}
