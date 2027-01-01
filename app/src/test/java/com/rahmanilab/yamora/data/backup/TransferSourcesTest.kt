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
import com.rahmanilab.yamora.domain.model.CardType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * **What a file becomes for the import engine (B2.6, M1)**, pure: a full backup with everything that belongs to its cards,
 * records without an id kept apart, cards of a missing deck in "Imported"; card files with deck paths (and older files
 * by deck name); the CSV deck-path cell; and the two records the Backup & Restore screen shows.
 */
class TransferSourcesTest {

    private fun card(id: Long, deck: Long, word: String = "w$id") = CardEntity(id = id, deckId = deck, word = word, meaning = "m", createdAt = id, updatedAt = id)

    @Test
    fun aFullBackupBringsEachCardsScheduleHistoryAndTags() {
        val backup = BackupData(
            languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main")),
            decks = listOf(DeckEntity(id = 1, name = "Book", createdAt = 5), DeckEntity(id = 2, name = "Unit", createdAt = 6, parentId = 1)),
            cards = listOf(card(10, 2), card(11, 2), card(12, 99)),
            schedules = listOf(CardScheduleEntity(cardId = 10, dueAt = 7, state = "REVIEW", repetitions = 3)),
            tags = listOf(TagEntity(id = 5, name = "noun")),
            cardTags = listOf(CardTagCrossRef(10, 5)),
            cardLinks = listOf(CardLinkCrossRef(10, 11)),
            reviewLogs = listOf(
                ReviewLogEntity(id = 1, cardId = 10, rating = 3, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 1),
                ReviewLogEntity(id = 2, cardId = 10, rating = 4, reviewedAt = 2, previousIntervalDays = 1, nextIntervalDays = 3)
            ),
            readingBooks = listOf(ReadingBookEntity(id = 7, title = "Reader", createdAt = 1, updatedAt = 1, deckId = 1, workspaceId = 1)),
            readingChapters = listOf(ReadingChapterEntity(id = 3, bookId = 7, title = "One", orderIndex = 0, content = "x", createdAt = 1, updatedAt = 1, deckId = 2))
        )
        val source = backup.toTransferSource()
        assertEquals(listOf(1L), source.workspaces.map { it.id })
        val decks = source.decks.associateBy { it.deck.id }
        assertEquals(1L, decks.getValue(2).deck.parentId)
        assertEquals("the deck keeps its workspace", 1L, decks.getValue(2).deck.workspaceId)
        val first = source.cards.single { it.template.id == 10L }
        assertEquals(3, first.schedule!!.repetitions)
        assertEquals(2, first.reviewLogs.size)
        assertEquals(listOf("noun"), first.tags)
        assertNull("no schedule in the file: it starts as new", source.cards.single { it.template.id == 11L }.schedule)
        val orphan = source.cards.single { it.template.id == 12L }
        val imported = decks.getValue(orphan.template.deckId)
        assertEquals(IMPORTED_DECK_NAME, imported.deck.name)
        assertEquals(UNDESCRIBED_WORKSPACE, imported.deck.workspaceId)
        assertEquals(listOf(CardLinkCrossRef(10, 11)), source.cardLinks)
        val book = source.books.single()
        assertEquals(1L, book.deckId)
        assertEquals(2L, book.chapters.single().deckId)
    }

    @Test
    fun recordsWithoutAnIdAreKeptApart() {
        val backup = BackupData(
            decks = listOf(DeckEntity(id = 0, name = "A", createdAt = 1), DeckEntity(id = 0, name = "B", createdAt = 1), DeckEntity(id = 4, name = "C", createdAt = 1)),
            cards = listOf(card(0, 4), card(0, 4, "other"))
        )
        val source = backup.toTransferSource()
        val deckIds = source.decks.map { it.deck.id }
        assertEquals("every deck has its own id", deckIds.size, deckIds.toSet().size)
        assertTrue(deckIds.filter { it != 4L }.all { it < 0 })
        val cardIds = source.cards.map { it.template.id }
        assertNotEquals(cardIds[0], cardIds[1])
    }

    @Test
    fun aCardFilePlacesCardsAtTheirPathsAndOlderFilesByName() {
        val rows = listOf(
            CardExportDto(deck = "Verbs", deckPath = listOf("Spanish", "Grammar", "Verbs"), word = "ser"),
            CardExportDto(deck = "Verbs", deckPath = listOf("Spanish", "Grammar", "Verbs"), word = "estar"),
            CardExportDto(deck = "Nouns", deckPath = listOf("Spanish", "Grammar", "Nouns"), word = "casa"),
            CardExportDto(deck = "Travel", word = "hotel"),
            CardExportDto(word = "loose")
        )
        val source = cardFileSource(rows, CardType.VOCABULARY)
        val byName = source.decks.groupBy { it.deck.name }
        assertEquals("one deck per path prefix", listOf("Spanish", "Grammar", "Verbs", "Nouns", "Travel", IMPORTED_DECK_NAME), source.decks.map { it.deck.name })
        val grammar = byName.getValue("Grammar").single().deck
        assertEquals(byName.getValue("Spanish").single().deck.id, grammar.parentId)
        assertEquals(grammar.id, byName.getValue("Verbs").single().deck.parentId)
        assertTrue("an older file names a deck: matched anywhere", byName.getValue("Travel").single().deck.matchAnywhere)
        assertTrue(source.decks.all { it.deck.workspaceId == UNDESCRIBED_WORKSPACE })
        assertEquals(2, source.cards.count { it.template.deckId == byName.getValue("Verbs").single().deck.id })
        assertTrue(source.cards.all { it.template.cardType == CardType.VOCABULARY.name && it.schedule == null })
        val positions = source.decks.withIndex().associate { (i, d) -> d.deck.id to i }
        for (d in source.decks) d.deck.parentId?.let { assertTrue("parents first", positions.getValue(it) < positions.getValue(d.deck.id)) }
    }

    @Test
    fun aDeckPathCellRoundTripsAnyName() {
        val paths = listOf(
            listOf("Spanish", "Grammar", "Verbs"),
            listOf("A › B", "back\\slash", "plain"),
            listOf("کتاب", "فصل ۱"),
            listOf("one")
        )
        for (p in paths) assertEquals(p, DeckPathText.decode(DeckPathText.encode(p)))
        assertEquals("Spanish › Grammar › Verbs", DeckPathText.encode(paths[0]))
        assertEquals(listOf("Spanish", "Grammar"), DeckPathText.decode(" Spanish ›Grammar  "))
        assertEquals(emptyList<String>(), DeckPathText.decode(""))
    }

    @Test
    fun theCompletionSummaryIsKeptUntilDismissed() {
        val dir = Files.createTempDirectory("transfer").toFile()
        try {
            val store = CompletedTransferStore(dir)
            assertNull(store.last())
            val result = ImportResult(TransferOperation.MERGE, TransferOutcome.Added(TransferCounts(cardsAdded = 3, decksCreated = 2)))
            val record = completedTransferOf(result, 42)!!
            store.record(record)
            assertEquals(record, CompletedTransferStore(dir).last())
            assertNull("nothing committed: nothing recorded", completedTransferOf(ImportResult(TransferOperation.MERGE, TransferOutcome.Stale), 1))
            store.dismiss()
            assertNull(store.last())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aMigrationRepairIsShownOnlyAfterTheDatabaseOpened() {
        val dir = Files.createTempDirectory("repair").toFile()
        try {
            val store = MigrationRepairStore(dir)
            val repair = MigrationRepair(9, 10, 1, mapOf("MISSING_PARENT" to 2, "CYCLE" to 1), listOf(4, 5, 6))
            store.recordPending(repair)
            assertNull("pending while the migration may still roll back", store.current())
            store.confirmPending()
            assertEquals(repair, store.current())
            assertEquals(3, store.current()!!.total)
            store.markNoticeShown()
            assertTrue(store.current()!!.noticeShown)
            store.confirmPending() // nothing pending: unchanged
            assertTrue(store.current()!!.noticeShown)
            store.dismiss()
            assertNull(store.current())
            store.recordPending(repair.copy(reasons = emptyMap(), movedDeckIds = emptyList()))
            store.confirmPending()
            assertNull("nothing repaired: nothing to show", store.current())
        } finally {
            dir.deleteRecursively()
        }
    }
}

/** **Oversized card files (B2.6)**: refused by their size before they are opened, or while reading, never filling memory. */
class ImportLimitsTest {

    private fun stream(bytes: Int, fail: Boolean = false) = object : java.io.InputStream() {
        var left = bytes
        override fun read(): Int = if (left-- > 0) 'a'.code else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (fail) throw java.io.IOException("disk")
            if (left <= 0) return -1
            val n = minOf(len, left)
            java.util.Arrays.fill(b, off, off + n, 'a'.code.toByte())
            left -= n
            return n
        }
    }

    @Test
    fun aFileLargerThanTheLimitIsRefusedByItsSizeWithoutOpeningIt() {
        var opened = false
        val read = ImportLimits.readText({ opened = true; stream(10) }, sizeBytes = 2_000, limit = 1_000)
        assertEquals(ImportLimits.TextRead.Refused(FileProblem.TooLarge(2_000, 1_000)), read)
        assertTrue("never opened", !opened)
    }

    @Test
    fun aFileWithoutAKnownSizeIsStoppedAtTheLimit() {
        val read = ImportLimits.readText({ stream(5 * 1024 * 1024) }, sizeBytes = null, limit = 100_000)
        assertTrue(read is ImportLimits.TextRead.Refused && read.problem is FileProblem.TooLarge)
        val problem = (read as ImportLimits.TextRead.Refused).problem as FileProblem.TooLarge
        assertTrue("stopped soon after the limit", problem.sizeBytes <= 100_000 + 64 * 1024)
    }

    @Test
    fun aFileThatLiesAboutItsSizeIsStoppedToo() {
        val read = ImportLimits.readText({ stream(300_000) }, sizeBytes = 10, limit = 100_000)
        assertTrue(read is ImportLimits.TextRead.Refused && read.problem is FileProblem.TooLarge)
    }

    @Test
    fun unreadableFilesAreRefused() {
        assertEquals(ImportLimits.TextRead.Refused(FileProblem.Unreadable), ImportLimits.readText({ null }, null, 100))
        assertEquals(ImportLimits.TextRead.Refused(FileProblem.Unreadable), ImportLimits.readText({ throw java.io.IOException("gone") }, null, 100))
        assertEquals(ImportLimits.TextRead.Refused(FileProblem.Unreadable), ImportLimits.readText({ stream(10, fail = true) }, null, 100))
    }

    @Test
    fun aFileWithinTheLimitIsReadAsUtf8() {
        val text = "word,meaning\nکتاب,book\n"
        assertEquals(ImportLimits.TextRead.Text(text), ImportLimits.readText({ text.byteInputStream() }, text.toByteArray().size.toLong(), 1_000))
        assertEquals("the limit: an eighth of the heap, at most 64 MB", 64L * 1024 * 1024, ImportLimits.textFileLimit(maxHeapBytes = 4L shl 30))
        assertEquals(32L * 1024 * 1024, ImportLimits.textFileLimit(maxHeapBytes = 256L * 1024 * 1024))
    }
}

/** A hostile card file (B2.6): a deck path 200 000 levels deep is read on a small stack, in linear time. */
class HostileCardFileTest {
    @Test
    fun aVeryDeepDeckPathIsReadIterativelyAndLinearly() {
        val path = (1..200_000).map { "L$it" }
        var source: TransferSource? = null
        var thrown: Throwable? = null
        val t = Thread(null, { try { source = cardFileSource(listOf(CardExportDto(deckPath = path, word = "deep")), CardType.VOCABULARY) } catch (e: Throwable) { thrown = e } }, "small-stack", 512L * 1024)
        val started = System.nanoTime()
        t.start()
        t.join()
        assertNull(thrown)
        assertEquals(200_000, source!!.decks.size)
        assertEquals(source!!.decks.last().deck.id, source!!.cards.single().template.deckId)
        assertTrue("linear: well under 10 s", System.nanoTime() - started < 10_000_000_000L)
    }
}
