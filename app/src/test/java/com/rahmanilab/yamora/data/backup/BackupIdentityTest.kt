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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Every identity in a full backup** (follow-up to HD-16): each table's primary key or unique key repeated — with
 * identical or with differing records — is refused by both readers with the same actionable reason; repeated
 * **references** (many logs, tags or links per card; many cards per deck; many chapters per book) are not; genuine
 * historical backups pass; and the check stays cheap on large backups.
 */
class BackupIdentityTest {

    private val json = FullBackupJson

    private fun card(id: Long, deck: Long = 1) = CardEntity(id = id, deckId = deck, word = "w$id", meaning = "m", createdAt = 1, updatedAt = 1)
    private fun log(id: Long, card: Long) = ReviewLogEntity(id = id, cardId = card, rating = 3, reviewedAt = id, previousIntervalDays = 0, nextIntervalDays = 1)

    /** A valid backup with every table, and repeated references everywhere they are legitimate. */
    private val valid = BackupData(
        version = 3,
        languagePairs = listOf(
            LanguagePairEntity(id = 1, sourceCode = "en", targetCode = "fa", createdAt = 1, name = "A"),
            LanguagePairEntity(id = 2, sourceCode = "en", targetCode = "fa", createdAt = 1, name = "B") // same languages, other name
        ),
        decks = listOf(DeckEntity(id = 1, name = "D", createdAt = 1), DeckEntity(id = 2, name = "D", createdAt = 1, parentId = 1)),
        cards = listOf(card(10), card(11), card(12, deck = 2)),
        schedules = listOf(CardScheduleEntity(cardId = 10, dueAt = 1), CardScheduleEntity(cardId = 11, dueAt = 1)),
        tags = listOf(TagEntity(id = 5, name = "verb"), TagEntity(id = 6, name = "Verb")), // names differ in case: distinct
        cardTags = listOf(CardTagCrossRef(10, 5), CardTagCrossRef(10, 6), CardTagCrossRef(11, 5)),
        cardLinks = listOf(CardLinkCrossRef(10, 11), CardLinkCrossRef(11, 10), CardLinkCrossRef(10, 12)),
        reviewLogs = listOf(log(1, 10), log(2, 10), log(3, 10), log(4, 11)),
        readingBooks = listOf(ReadingBookEntity(id = 7, title = "b", createdAt = 1, updatedAt = 1)),
        readingChapters = listOf(
            ReadingChapterEntity(id = 1, bookId = 7, title = "c1", orderIndex = 0, content = "x", createdAt = 1, updatedAt = 1),
            ReadingChapterEntity(id = 2, bookId = 7, title = "c2", orderIndex = 1, content = "x", createdAt = 1, updatedAt = 1)
        )
    )

    private fun text(b: BackupData, format: kotlinx.serialization.json.Json = FullBackupJson) = format.encodeToString(BackupData.serializer(), b)

    /** Both readers refuse [b] with the same reason, which names [what] and [example]. */
    private fun assertRefused(b: BackupData, what: String, example: String) {
        for (format in listOf(FullBackupJson, CompactBackupJson)) {
            val t = text(b, format)
            val tree = checkFullBackup(t, json)
            val stream = readFullBackup(BackupSource.of(t), json, t.toByteArray().size.toLong())
            assertTrue("$what: tree reader refuses", tree is FullBackupCheck.Invalid)
            assertEquals("$what: both readers give the same reason", (tree as FullBackupCheck.Invalid).reason, (stream as FullBackupCheck.Invalid).reason)
            assertTrue("$what: ${tree.reason}", what in tree.reason && example in tree.reason && "use another backup" in tree.reason)
            assertTrue("also without a known size", readFullBackup(BackupSource.of(t), json, null) is FullBackupCheck.Invalid)
        }
    }

    @Test
    fun theValidBackupWithRepeatedReferencesIsAccepted() {
        assertEquals(emptyList<IdentityConflict>(), valid.identityConflicts())
        assertTrue(checkFullBackup(text(valid), json) is FullBackupCheck.Valid)
        assertEquals(FullBackupCheck.Valid(valid), readFullBackup(BackupSource.of(text(valid)), json, null))
        assertEquals(emptyList<String>(), valid.restoreProblems())
    }

    @Test
    fun everyIdentityRepeatedWithDifferingRecordsIsRefused() {
        assertRefused(valid.copy(languagePairs = valid.languagePairs + LanguagePairEntity(id = 2, sourceCode = "de", targetCode = "en", createdAt = 1)), "workspace id(s) appear more than once", "workspace 2")
        assertRefused(valid.copy(languagePairs = valid.languagePairs + LanguagePairEntity(id = 3, sourceCode = "en", targetCode = "fa", createdAt = 1, name = "B")), "workspace(s) have the same languages and name as another", "workspaces 2 and 3")
        assertRefused(valid.copy(decks = valid.decks + DeckEntity(id = 2, name = "Other", createdAt = 1)), "deck id(s) appear more than once", "deck 2")
        assertRefused(valid.copy(cards = valid.cards + card(11, deck = 2).copy(word = "other")), "card id(s) appear more than once", "card 11")
        assertRefused(valid.copy(schedules = valid.schedules + CardScheduleEntity(cardId = 10, dueAt = 99, state = "REVIEW")), "card(s) have more than one schedule", "card 10")
        assertRefused(valid.copy(tags = valid.tags + TagEntity(id = 6, name = "noun")), "tag id(s) appear more than once", "tag 6")
        assertRefused(valid.copy(tags = valid.tags + TagEntity(id = 9, name = "verb")), "tag name(s) are used by more than one tag", "tags 5 and 9")
        assertRefused(valid.copy(reviewLogs = valid.reviewLogs + log(2, 11)), "review log id(s) appear more than once", "review log 2")
        assertRefused(valid.copy(readingBooks = valid.readingBooks + ReadingBookEntity(id = 7, title = "other", createdAt = 1, updatedAt = 1)), "reading book id(s) appear more than once", "book 7")
        assertRefused(valid.copy(readingChapters = valid.readingChapters + ReadingChapterEntity(id = 2, bookId = 7, title = "other", orderIndex = 2, content = "y", createdAt = 1, updatedAt = 1)), "reading chapter id(s) appear more than once", "chapter 2")
    }

    @Test
    fun identicalRepeatsAreRefusedTooNeverDeduplicated() {
        assertRefused(valid.copy(cardTags = valid.cardTags + valid.cardTags[0]), "tag link(s) appear more than once", "card 10 – tag 5")
        assertRefused(valid.copy(cardLinks = valid.cardLinks + valid.cardLinks[2]), "card link(s) appear more than once", "card 10 → card 12")
        assertRefused(valid.copy(schedules = valid.schedules + valid.schedules[0]), "card(s) have more than one schedule", "card 10")
        assertRefused(valid.copy(cards = valid.cards + valid.cards[0]), "card id(s) appear more than once", "card 10")
        assertRefused(valid.copy(reviewLogs = valid.reviewLogs + valid.reviewLogs[0]), "review log id(s) appear more than once", "review log 1")
    }

    @Test
    fun severalConflictsAreAllNamedWithAFewExamplesEach() {
        val many = valid.copy(
            cards = valid.cards + (1L..5L).map { card(100 + it) } + (1L..5L).map { card(100 + it) },
            reviewLogs = valid.reviewLogs + valid.reviewLogs
        )
        val conflicts = many.identityConflicts()
        assertEquals(listOf("card id(s) appear more than once", "review log id(s) appear more than once"), conflicts.map { it.what })
        assertEquals(5, conflicts[0].count)
        assertEquals(listOf("card 101", "card 102", "card 103"), conflicts[0].examples)
        val reason = (checkFullBackup(text(many), json) as FullBackupCheck.Invalid).reason
        assertTrue(reason, "5 card id(s) appear more than once (card 101, card 102, card 103, …)" in reason)
        assertTrue(reason, "4 review log id(s) appear more than once" in reason)
    }

    private fun conflicts(b: BackupData) = b.identityConflicts().map { it.what }

    /**
     * **Zero ids follow the database.** Room generates the `id` of seven tables (`BackupIdentitySchemaTest`). There, 0 means
     * "not set": the insert stores `nullif(?, 0)`, a new row each time. So repeated zeros replace nothing and are accepted
     * in every one of those tables, both readers included.
     *
     * The other cases are identities:
     * * keys Room does not generate (a schedule's card, a tag link, a card link) are identities even when they are 0;
     * * the unique keys (tag name; workspace languages and name) apply whatever the id;
     * * a negative id is stored as given, so it is an identity too.
     */
    @Test
    fun zeroIdsFollowTheDatabase() {
        val zeros = valid.copy(
            languagePairs = valid.languagePairs +
                LanguagePairEntity(id = 0, sourceCode = "de", targetCode = "en", createdAt = 1, name = "z1") +
                LanguagePairEntity(id = 0, sourceCode = "de", targetCode = "en", createdAt = 1, name = "z2"),
            decks = valid.decks + DeckEntity(id = 0, name = "z", createdAt = 1) + DeckEntity(id = 0, name = "z", createdAt = 1),
            cards = valid.cards + card(0) + card(0),
            tags = valid.tags + TagEntity(id = 0, name = "a") + TagEntity(id = 0, name = "b"),
            reviewLogs = valid.reviewLogs + log(0, 10) + log(0, 11),
            readingBooks = valid.readingBooks +
                ReadingBookEntity(id = 0, title = "z", createdAt = 1, updatedAt = 1) + ReadingBookEntity(id = 0, title = "z", createdAt = 1, updatedAt = 1),
            readingChapters = valid.readingChapters +
                ReadingChapterEntity(id = 0, bookId = 7, title = "z", orderIndex = 5, content = "x", createdAt = 1, updatedAt = 1) +
                ReadingChapterEntity(id = 0, bookId = 7, title = "z", orderIndex = 6, content = "x", createdAt = 1, updatedAt = 1)
        )
        assertEquals(emptyList<IdentityConflict>(), zeros.identityConflicts())
        for (format in listOf(FullBackupJson, CompactBackupJson)) {
            assertTrue("tree reader", checkFullBackup(text(zeros, format), json) is FullBackupCheck.Valid)
            assertTrue("streaming reader", readFullBackup(BackupSource.of(text(zeros, format)), json, null) is FullBackupCheck.Valid)
        }

        // Not generated: 0 is a key like any other.
        assertEquals(listOf("card(s) have more than one schedule"), conflicts(valid.copy(schedules = listOf(CardScheduleEntity(cardId = 0, dueAt = 1), CardScheduleEntity(cardId = 0, dueAt = 2)))))
        assertEquals(listOf("tag link(s) appear more than once"), conflicts(valid.copy(cardTags = listOf(CardTagCrossRef(0, 5), CardTagCrossRef(0, 5)))))
        assertEquals(listOf("card link(s) appear more than once"), conflicts(valid.copy(cardLinks = listOf(CardLinkCrossRef(0, 10), CardLinkCrossRef(0, 10)))))
        // The unique keys apply to rows without an id too.
        assertEquals(listOf("tag name(s) are used by more than one tag"), conflicts(valid.copy(tags = valid.tags + TagEntity(id = 0, name = "x") + TagEntity(id = 0, name = "x"))))
        assertEquals(
            listOf("workspace(s) have the same languages and name as another"),
            conflicts(valid.copy(languagePairs = valid.languagePairs + LanguagePairEntity(id = 0, sourceCode = "de", targetCode = "en", createdAt = 1) + LanguagePairEntity(id = 0, sourceCode = "de", targetCode = "en", createdAt = 1)))
        )
        // A negative id is stored as given: an identity.
        assertEquals(listOf("card id(s) appear more than once"), conflicts(valid.copy(cards = valid.cards + card(-1) + card(-1))))
    }

    /**
     * **Historical identity semantics stay accepted** (BACKUP_IDENTITY_VALIDATION.md §2). These are:
     * * tag names that differ only in letter case (binary comparison since Lexico v1);
     * * workspaces with the same languages but different names (allowed since the workspace modes, `697a24d`);
     * * the unnamed default workspace (`name = ""`) next to a named one;
     * * a format-1 backup without workspaces, links or reading data;
     * * records whose generated ids were never set.
     */
    @Test
    fun historicalIdentitySemanticsAreAccepted() {
        val b = valid.copy(
            languagePairs = listOf(
                LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1),
                LanguagePairEntity(id = 2, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Work", mode = "GENERAL")
            ),
            tags = listOf(TagEntity(id = 5, name = "verb"), TagEntity(id = 6, name = "Verb"), TagEntity(id = 7, name = "VERB"))
        )
        assertEquals(emptyList<IdentityConflict>(), b.identityConflicts())
        val v1 = """{"version":1,"exportedAt":5,"decks":[{"id":1,"name":"D","createdAt":1}],"cards":[{"id":0,"deckId":1,"word":"a","meaning":"m","createdAt":1,"updatedAt":1},{"id":0,"deckId":1,"word":"b","meaning":"m","createdAt":1,"updatedAt":1}],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        assertTrue(checkFullBackup(v1, json) is FullBackupCheck.Valid)
        assertTrue(readFullBackup(BackupSource.of(v1), json, null) is FullBackupCheck.Valid)
    }

    @Test
    fun compositeKeysBeyond31BitsAreCheckedToo() {
        val big = 1L shl 40
        val b = valid.copy(cardLinks = listOf(CardLinkCrossRef(big, big + 1), CardLinkCrossRef(big, big + 1), CardLinkCrossRef(big + 1, big)))
        val c = b.identityConflicts().single()
        assertEquals("card link(s) appear more than once", c.what)
        assertEquals(listOf("card $big → card ${big + 1}"), c.examples)
    }

    @Test
    fun genuineHistoricalBackupsPass() {
        val v1a = javaClass.classLoader!!.getResource("legacy/lexico-v1a/full-backup.json")!!.readText()
        val read = readFullBackup(BackupSource.of(v1a), json, v1a.toByteArray().size.toLong())
        assertTrue("Lexico 1a", read is FullBackupCheck.Valid)
        assertEquals(emptyList<IdentityConflict>(), (read as FullBackupCheck.Valid).backup.identityConflicts())
        val v1 = """{"version":1,"exportedAt":5,"decks":[{"id":1,"name":"D","createdAt":1}],"cards":[],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        val v2 = """{"version":2,"exportedAt":5,"languagePairs":[],"decks":[],"cards":[],"schedules":[],"tags":[],"cardTags":[],"cardLinks":[],"reviewLogs":[]}"""
        for (t in listOf(v1, v2)) assertTrue(t, readFullBackup(BackupSource.of(t), json, null) is FullBackupCheck.Valid)
    }

    /** Time on a large backup (printed); the extra memory is one LongArray per table (8 bytes per row). */
    @Test
    fun theCheckStaysCheapOnALargeBackup() {
        val cards = 200_000
        val logs = 1_000_000
        val large = BackupData(
            version = 3,
            decks = (1L..2_000L).map { DeckEntity(id = it, name = "D$it", createdAt = 1) },
            cards = (1L..cards).map { CardEntity(id = it, deckId = 1 + it % 2_000, word = "w", meaning = "m", createdAt = 1, updatedAt = 1) },
            schedules = (1L..cards).map { CardScheduleEntity(cardId = it, dueAt = 1) },
            tags = (1L..500L).map { TagEntity(id = it, name = "t$it") },
            cardTags = (1L..cards).flatMap { listOf(CardTagCrossRef(it, 1 + it % 500), CardTagCrossRef(it, 1 + (it + 1) % 500)) },
            cardLinks = (1L until cards).map { CardLinkCrossRef(it, it + 1) },
            reviewLogs = (1L..logs).map { log(it, 1 + it % cards) }
        )
        large.identityConflicts() // warm up
        val start = System.nanoTime()
        assertEquals(emptyList<IdentityConflict>(), large.identityConflicts())
        val ms = (System.nanoTime() - start) / 1_000_000
        println("BackupIdentityMetrics: identities of $cards cards, $cards schedules, ${2 * cards} tag links, ${cards - 1} card links, $logs review logs: $ms ms; peak extra ${logs * 8L / (1024 * 1024)} MB (the review-log LongArray)")
        assertTrue("$ms ms", ms < 10_000)
    }
}
