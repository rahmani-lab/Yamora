package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.IdentityKind
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.repeats
import com.rahmanilab.yamora.testsupport.unchanged
import com.rahmanilab.yamora.ui.backup.TransferText
import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.BundleParse
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.identityConflicts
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
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Every repeated identity in a full backup is refused everywhere, before any write** (follow-up to HD-16). For each
 * table's identity — with differing and with identical records — the confirmation preview, a restore, a merge and a
 * recovery restore refuse the file with a reason naming the table: the database is unchanged row for row, no safety
 * backup is taken, the exclusions and workspace stay. A valid backup with repeated references still restores.
 * Isolated database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class BackupIdentityRefusalTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, val dir: File) {
        val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-identity-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                    runBlocking {
                        env.settings.setActivePairId(1L)
                        env.settings.setDecksIncludedInGlobal(setOf(4L), included = false)
                    }
                    Rig(env, dir).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun card(id: Long, deck: Long = 501) = CardEntity(id = id, deckId = deck, word = "w$id", meaning = "m", createdAt = 1, updatedAt = 1)
    private fun log(id: Long, card: Long) = ReviewLogEntity(id = id, cardId = card, rating = 3, reviewedAt = id, previousIntervalDays = 0, nextIntervalDays = 1)

    /** Valid, with repeated references (several logs, tags and links per card, several chapters per book). */
    private val valid = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "en", targetCode = "de", createdAt = 1, name = "Restored")),
        decks = listOf(DeckEntity(id = 501, name = "A", createdAt = 1), DeckEntity(id = 502, name = "B", createdAt = 1, parentId = 501)),
        cards = listOf(card(9001), card(9002), card(9003, deck = 502)),
        schedules = listOf(CardScheduleEntity(cardId = 9001, dueAt = 1, state = "REVIEW"), CardScheduleEntity(cardId = 9002, dueAt = 1)),
        tags = listOf(TagEntity(id = 61, name = "t1"), TagEntity(id = 62, name = "t2")),
        cardTags = listOf(CardTagCrossRef(9001, 61), CardTagCrossRef(9001, 62), CardTagCrossRef(9002, 61)),
        cardLinks = listOf(CardLinkCrossRef(9001, 9002), CardLinkCrossRef(9002, 9001)),
        reviewLogs = listOf(log(71, 9001), log(72, 9001), log(73, 9002)),
        readingBooks = listOf(ReadingBookEntity(id = 81, title = "b", createdAt = 1, updatedAt = 1, deckId = 501)),
        readingChapters = listOf(
            ReadingChapterEntity(id = 91, bookId = 81, title = "c1", orderIndex = 0, content = "x", createdAt = 1, updatedAt = 1),
            ReadingChapterEntity(id = 92, bookId = 81, title = "c2", orderIndex = 1, content = "x", createdAt = 1, updatedAt = 1)
        )
    )

    /** One malformed backup per identity: (the identity the refusal names, the backup). */
    private val malformed: List<Pair<IdentityKind, BackupData>> = listOf(
        IdentityKind.WORKSPACE_ID to valid.copy(languagePairs = valid.languagePairs + LanguagePairEntity(id = 1, sourceCode = "fr", targetCode = "en", createdAt = 1)),
        IdentityKind.WORKSPACE_LANGUAGES_AND_NAME to valid.copy(languagePairs = valid.languagePairs + LanguagePairEntity(id = 2, sourceCode = "en", targetCode = "de", createdAt = 1, name = "Restored")),
        IdentityKind.DECK_ID to valid.copy(decks = valid.decks + DeckEntity(id = 502, name = "Other", createdAt = 1)),
        IdentityKind.CARD_ID to valid.copy(cards = valid.cards + card(9002).copy(word = "other")),
        IdentityKind.CARD_SCHEDULE to valid.copy(schedules = valid.schedules + valid.schedules[0]),
        IdentityKind.TAG_ID to valid.copy(tags = valid.tags + TagEntity(id = 62, name = "t3")),
        IdentityKind.TAG_NAME to valid.copy(tags = valid.tags + TagEntity(id = 63, name = "t1")),
        IdentityKind.TAG_LINK to valid.copy(cardTags = valid.cardTags + valid.cardTags[0]),
        IdentityKind.CARD_LINK to valid.copy(cardLinks = valid.cardLinks + valid.cardLinks[1]),
        IdentityKind.REVIEW_LOG_ID to valid.copy(reviewLogs = valid.reviewLogs + log(72, 9002)),
        IdentityKind.BOOK_ID to valid.copy(readingBooks = valid.readingBooks + ReadingBookEntity(id = 81, title = "other", createdAt = 1, updatedAt = 1)),
        IdentityKind.CHAPTER_ID to valid.copy(readingChapters = valid.readingChapters + valid.readingChapters[0])
    )

    private fun encoded(b: BackupData) = FullBackupJson.encodeToString(BackupData.serializer(), b)

    private fun Rig.assertNothingChanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$context: $t", before.tables[t], after.tables[t])
        assertEquals("$context: no safety backup", 0, store.list().size)
        assertEquals("$context: exclusions kept", setOf(4L), runBlocking { env.settings.currentExcludedDeckIds() })
        assertEquals("$context: workspace kept", 1L, runBlocking { env.settings.currentActivePairId() })
        assertFalse("$context: no restore pending", runBlocking { env.settings.isFullRestorePending() })
    }

    /** The refusal names the repeated [kind]; worded for the user, it says what to do (B2.6: the UI words problems). */
    private fun assertActionable(problem: FileProblem, kind: IdentityKind, context: String) {
        assertTrue("$context: names the table: $problem", problem.repeats(kind))
        val worded = TransferText.problem(problem).resolve(ctx)
        assertTrue("$context: says what to do: $worded", "Use another backup" in worded)
    }

    @Test
    fun everyRepeatedIdentityIsRefusedByThePreviewRestoreAndMerge() = rig {
        for ((what, backup) in malformed) {
            assertTrue("$what: the fixture really repeats an identity", backup.identityConflicts().isNotEmpty())
            val text = encoded(backup)
            val check = runBlocking { repo.inspectBackup(BackupSource.of(text), text.length.toLong()) }
            assertTrue("$what: preview", check is FullBackupCheck.Invalid)
            assertActionable((check as FullBackupCheck.Invalid).problem, what, "$what: preview")

            val before = snapshot()
            val restored = runBlocking { repo.restoreBackupJson(text, SafetyBackup.CREATE) }
            assertFalse("$what: restore", restored.success)
            assertActionable(restored.problem, what, "$what: restore")
            assertTrue(restored.unchanged)
            assertNothingChanged(before, "$what: restore")

            val merged = runBlocking { repo.mergeBackupJson(text, SafetyBackup.CREATE) }
            assertFalse("$what: merge", merged.success)
            assertActionable(merged.problem, what, "$what: merge")
            assertNothingChanged(before, "$what: merge")
        }
    }

    @Test
    fun aRecoveryRestoreRefusesARepeatedIdentityToo() = rig {
        val file = File(dir.apply { mkdirs() }, "edited.json").apply { writeText(encoded(malformed.first { it.first == IdentityKind.CARD_SCHEDULE }.second)) }
        val edited = RecoveryBackup(file, createdAt = 1, operation = RecoveryOperation.RESTORE, sizeBytes = file.length(), sha256 = null, summary = null)
        val before = snapshot()
        val result = runBlocking { repo.restoreRecoveryBackup(edited, SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertActionable(result.problem, IdentityKind.CARD_SCHEDULE, "recovery restore")
        assertNothingChanged(before, "recovery restore")
    }

    /**
     * **Selective import is a different path; the selective bundle is a different format.**
     *
     * "Import selection" also reads a file from "Back up everything". Such a full backup is refused for every repeated
     * identity above, before anything can be selected or written.
     *
     * A **selective bundle** is a separate format. Its ids are local to the file; cards, schedules and tags are nested
     * inside their deck; every record gets a new id on import. It keeps its own check: a repeated deck id (the one id it
     * references) is refused.
     */
    @Test
    fun aSelectiveImportOfAFullBackupRefusesEveryRepeatedIdentity() = rig {
        val before = snapshot()
        for ((what, backup) in malformed) {
            assertEquals("$what: selective import of a full backup", BundleParse.Invalid, env.bundle.parse(encoded(backup)))
        }
        val parsed = env.bundle.parse(encoded(valid))
        assertTrue("a valid full backup is offered for selection", parsed is BundleParse.Success && parsed.fromFullBackup)
        val bundle = (parsed as BundleParse.Success).bundle
        assertTrue("a selective bundle", env.bundle.parse(env.bundle.encode(bundle)).let { it is BundleParse.Success && !it.fromFullBackup })
        val repeatedDeck = bundle.copy(decks = bundle.decks + bundle.decks.first().copy(name = "Other"))
        assertEquals("a selective bundle repeating a deck id", BundleParse.Invalid, env.bundle.parse(env.bundle.encode(repeatedDeck)))
        assertNothingChanged(before, "selective import")
    }

    @Test
    fun aValidBackupWithRepeatedReferencesStillRestores() = rig {
        val result = runBlocking { repo.restoreBackupJson(encoded(valid), SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        val rows = runBlocking { env.db.reviewLogDao().getAll() }
        assertEquals(3, rows.size)
        assertEquals(3, runBlocking { env.db.tagDao().getAllCrossRefs() }.size)
        assertEquals(2, runBlocking { env.db.readingDao().getAllChapters() }.size)
    }

    /** The check's cost on ART for a large backup (logged as YamoraTestMetrics; emulator figures). */
    @Test
    fun theIdentityCheckOnALargeBackupOnArt() {
        val cards = 50_000L
        val large = BackupData(
            version = 3,
            decks = (1L..500L).map { DeckEntity(id = it, name = "D$it", createdAt = 1) },
            cards = (1L..cards).map { CardEntity(id = it, deckId = 1 + it % 500, word = "w", meaning = "m", createdAt = 1, updatedAt = 1) },
            schedules = (1L..cards).map { CardScheduleEntity(cardId = it, dueAt = 1) },
            tags = (1L..200L).map { TagEntity(id = it, name = "t$it") },
            cardTags = (1L..cards).map { CardTagCrossRef(it, 1 + it % 200) },
            cardLinks = (1L until cards).map { CardLinkCrossRef(it, it + 1) },
            reviewLogs = (1L..4 * cards).map { log(it, 1 + it % cards) }
        )
        large.identityConflicts() // warm up
        val start = System.nanoTime()
        assertTrue(large.identityConflicts().isEmpty())
        val ms = (System.nanoTime() - start) / 1_000_000
        Log.i("YamoraTestMetrics", "backup identity check: $cards cards, $cards schedules, $cards tag links, ${cards - 1} card links, ${4 * cards} review logs: $ms ms")
        assertTrue("$ms ms", ms < 10_000)
    }
}
