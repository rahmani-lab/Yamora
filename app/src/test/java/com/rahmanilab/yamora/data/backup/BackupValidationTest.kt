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
import org.junit.Assert.assertEquals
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
        assertTrue(problems.all { it.startsWith("1 ") })
    }
}
