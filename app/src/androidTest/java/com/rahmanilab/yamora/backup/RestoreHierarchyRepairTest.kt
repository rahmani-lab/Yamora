package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.IdentityKind
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.repeats
import com.rahmanilab.yamora.testsupport.restored
import com.rahmanilab.yamora.testsupport.unchanged
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.hierarchy.HierarchyIntegrityProbe
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The minimum restore validation of B2.3:** a full backup — any historical format, a recovery backup made before the
 * upgrade included — is restored into schema v10, whose parent key (`NO ACTION`) is checked after every insert.
 *
 * * **Repairable** malformed links (missing, self, other-workspace parent; loops) are repaired exactly as the v9 → v10
 *   migration repairs a database, and the result says how many (HD-09's regression).
 * * **Invalid or ambiguous identities** (repeated deck ids) are still refused before anything is written.
 * * **Valid deep hierarchies** are restored exactly, whatever order the file lists the decks in.
 *
 * Every other record arrives exactly as it is in the file. Isolation: in-memory databases and isolated settings.
 */
@RunWith(AndroidJUnit4::class)
class RestoreHierarchyRepairTest {

    private class Rig(val env: HierarchyTestEnv) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun restore(b: BackupData) = runBlocking { repo.restoreBackupJson(FullBackupJson.encodeToString(BackupData.serializer(), b), SafetyBackup.SKIP) }
        fun decks(): Map<Long, DeckEntity> = runBlocking { env.db.deckDao().getAll() }.associateBy { it.id }
        fun parents(): Map<Long, Long?> = decks().mapValues { it.value.parentId }
        fun violations(): Int = sql.query("PRAGMA foreign_key_check").use { it.count }
    }

    private fun rig(block: Rig.() -> Unit) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        IsolatedSettings(ctx).use { prefs -> HierarchyTestEnv(prefs.repository).use { Rig(it).block() } }
    }

    private val pairs = listOf(
        LanguagePairEntity(id = 7, sourceCode = "en", targetCode = "de", createdAt = 1, name = "A"),
        LanguagePairEntity(id = 8, sourceCode = "en", targetCode = "fr", createdAt = 1, name = "B")
    )

    private fun deck(id: Long, parent: Long?, ws: Long = 7, name: String = "D$id") =
        DeckEntity(id = id, name = name, description = "about $id", createdAt = 100 + id, languagePairId = ws, parentId = parent)

    private fun backupOf(decks: List<DeckEntity>): BackupData {
        val cards = decks.map { CardEntity(id = it.id * 10, deckId = it.id, word = "w${it.id}", meaning = "m${it.id}", createdAt = 5, updatedAt = 6) }
        return BackupData(
            version = 3,
            languagePairs = pairs,
            decks = decks,
            cards = cards,
            schedules = cards.map { CardScheduleEntity(cardId = it.id, state = "REVIEW", dueAt = 9, repetitions = 2, intervalDays = 4, difficulty = 3.0, stability = 7.5) },
            reviewLogs = cards.mapIndexed { i, c -> ReviewLogEntity(id = 1L + i, cardId = c.id, rating = 3, reviewedAt = 8, previousIntervalDays = 1, nextIntervalDays = 4) }
        )
    }

    /** HD-09 (fixed in B2.3): self-parents, loops, missing and other-workspace parents are repaired before inserting. */
    @Test
    fun hd09_malformedLinksAreRepairedAsTheMigrationRepairsThem() = rig {
        val decks = listOf(
            deck(101, 101), // self
            deck(102, 103), deck(103, 102), deck(104, 103), // a loop, and a deck below it
            deck(105, 999), // missing
            deck(106, 101, ws = 8), // other workspace
            deck(107, 101), deck(108, 107) // valid links into a repaired deck
        )
        val backup = backupOf(decks)
        val result = restore(backup)
        assertTrue(result.message, result.success)
        assertEquals(8, result.restored.cards)
        assertEquals("the links repaired", 4, result.restored.repairedLinks)
        assertEquals(
            mapOf(101L to null, 102L to null, 103L to 102L, 104L to 103L, 105L to null, 106L to null, 107L to 101L, 108L to 107L),
            parents()
        )
        val stored = decks()
        for (d in decks) assertEquals("deck ${d.id}: everything but the parent as in the file", d.copy(parentId = stored.getValue(d.id).parentId), stored.getValue(d.id))
        assertTrue("every deck is reachable", HierarchyIntegrityProbe.inspect(sql).clean)
        assertEquals(0, violations())
        runBlocking {
            assertEquals(backup.cards.sortedBy { it.id }, env.db.cardDao().getAllCards().sortedBy { it.id })
            assertEquals(backup.schedules.sortedBy { it.cardId }, backup.cards.map { env.db.cardScheduleDao().getByCardId(it.id)!! })
            assertEquals(backup.reviewLogs.sortedBy { it.id }, env.db.reviewLogDao().getAll().sortedBy { it.id })
        }
    }

    /** The v9 fixture's links, as a pre-upgrade backup holds them, restore exactly as the migration leaves them. */
    @Test
    fun aBackupOfTheLegacyFixtureRestoresAsTheMigratedFixture() = rig {
        V9Fixture.write(sql) // a v9 user's data, written past the key
        val legacyBackup = runBlocking { repo.exportBackupJson() }
        val result = runBlocking { repo.restoreBackupJson(legacyBackup, SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        assertEquals(result.message, V9Fixture.REPAIRS.size, result.restored.repairedLinks)
        assertEquals(V9Fixture.MIGRATED.mapValues { it.value.first }, parents())
        assertEquals(emptyList<String>(), V9Fixture.expectedAfterMigration(HierarchyIntegrityProbe.inspect(sql)))
        assertEquals(0, violations())
    }

    /** A valid hierarchy of any depth and width is restored exactly, even with every child listed before its parent. */
    @Test
    fun aValidDeepHierarchyIsRestoredExactlyWhateverTheOrderInTheFile() = rig {
        val chain = (1L..300L).map { deck(it, if (it == 1L) null else it - 1) }
        val wide = (1_001L..1_500L).map { deck(it, 150, name = "Unit") } // legacy duplicate names, kept
        val other = listOf(deck(2_000, null, ws = 8), deck(2_001, 2_000, ws = 8))
        val backup = backupOf(chain + wide + other)
        val result = restore(backup.copy(decks = backup.decks.reversed()))
        assertTrue(result.message, result.success)
        assertEquals("nothing to repair: ${result.message}", 0, result.restored.repairedLinks)
        assertEquals(backup.decks.associateBy { it.id }, decks())
        assertEquals(299, HierarchyIntegrityProbe.inspect(sql).maxDepth)
        assertEquals(0, violations())
    }

    /** Repeated deck ids are ambiguous: still refused before anything is written, malformed links or not. */
    @Test
    fun repeatedDeckIdsAreStillRefusedBeforeAnyRepair() = rig {
        V9Fixture.writeMigrated(sql)
        val before = snapshot()
        val result = restore(backupOf(listOf(deck(1, 2), deck(2, 1), deck(2, null, name = "again"))))
        assertFalse(result.message, result.success)
        assertTrue(result.message, result.problem.repeats(IdentityKind.DECK_ID) && result.unchanged)
        assertEquals(before, snapshot())
    }

    /**
     * A deck id of 0 means "not set" (`BACKUP_IDENTITY_VALIDATION.md` §2): such a deck is inserted with a new id, as before
     * B2.3, so no deck keeps the id 0 and a link to 0 is a missing parent, repaired like any other.
     */
    @Test
    fun aLinkToADeckWithoutAnIdIsAMissingParent() = rig {
        val backup = BackupData(version = 3, languagePairs = pairs, decks = listOf(deck(0, null, name = "No id"), deck(5, 0), deck(6, 5)))
        val result = restore(backup)
        assertTrue(result.message, result.success)
        assertEquals(result.message, 1, result.restored.repairedLinks)
        val stored = decks().values
        assertEquals(setOf("No id", "D5", "D6"), stored.map { it.name }.toSet())
        assertTrue("no deck has the id 0", stored.none { it.id == 0L })
        assertEquals(null, stored.single { it.id == 5L }.parentId)
        assertEquals(5L, stored.single { it.id == 6L }.parentId)
        assertEquals(0, violations())
    }

    /** A failure after the decks were inserted still rolls everything back (the repair changes nothing about atomicity). */
    @Test
    fun aFailedRestoreOfARepairedBackupChangesNothing() = rig {
        V9Fixture.writeMigrated(sql)
        val before = snapshot()
        repo.restoreObserver = { if (it == RestoreStage.CARDS) throw IllegalStateException("injected") }
        val result = restore(backupOf(listOf(deck(101, 101), deck(102, 999))))
        assertFalse(result.message, result.success)
        assertTrue(result.message, result.outcome is TransferOutcome.Failed && result.unchanged)
        assertEquals(before, snapshot())
    }

    /**
     * Older full-backup formats restore parents first too: format 2 (LingoDo: workspaces, and parents from schema v3 on)
     * listing a sub-deck before its parent and naming a missing parent, and format 1 (Lexico: no workspaces, no
     * hierarchy).
     */
    @Test
    fun olderBackupFormatsRestoreParentsFirst() = rig {
        val format2 = """{"version":2,"exportedAt":1,"languagePairs":[{"id":1,"sourceCode":"fa","targetCode":"en","createdAt":1}],""" +
            """"decks":[{"id":3,"name":"Lesson","description":"","createdAt":3,"languagePairId":1,"parentId":2},""" +
            """{"id":2,"name":"Book","description":"","createdAt":2,"languagePairId":1,"parentId":null},""" +
            """{"id":4,"name":"Lost","description":"","createdAt":4,"languagePairId":1,"parentId":77}],""" +
            """"cards":[{"id":30,"deckId":3,"word":"w","meaning":"m","createdAt":1,"updatedAt":1}],""" +
            """"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        val r2 = runBlocking { repo.restoreBackupJson(format2, SafetyBackup.SKIP) }
        assertTrue(r2.message, r2.success)
        assertEquals(r2.message, 1, r2.restored.repairedLinks)
        assertEquals(mapOf(2L to null, 3L to 2L, 4L to null), parents())
        assertEquals(0, violations())

        val format1 = """{"version":1,"exportedAt":5,"decks":[{"id":1,"name":"D","description":"","createdAt":1}],""" +
            """"cards":[{"id":7,"deckId":1,"word":"a","meaning":"m","createdAt":1,"updatedAt":1}],"schedules":[],"tags":[],"cardTags":[],"reviewLogs":[]}"""
        val r1 = runBlocking { repo.restoreBackupJson(format1, SafetyBackup.SKIP) }
        assertTrue(r1.message, r1.success)
        assertEquals(r1.message, 0, r1.restored.repairedLinks)
        assertEquals(mapOf(1L to null), parents())
        assertEquals(0, violations())
    }
}
