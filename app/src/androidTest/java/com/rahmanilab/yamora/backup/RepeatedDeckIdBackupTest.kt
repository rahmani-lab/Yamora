package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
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
 * **HD-16: a full backup that names one deck id twice is refused everywhere (fix before B2.2c).** The confirmation
 * preview, a restore, a merge and a recovery restore all refuse it with the same actionable reason, **before** anything
 * is written: the database is unchanged row for row, no safety backup is taken, and the exclusions and workspace stay as
 * they were. A file is never deduplicated. Isolated database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class RepeatedDeckIdBackupTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, val dir: File) {
        val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-hd16-${UUID.randomUUID()}")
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

    /** Deck 501 twice, with different contents (as a hand-edited file could hold); every other relationship is valid. */
    private fun repeated(): BackupData = BackupData(
        version = 3,
        decks = listOf(
            DeckEntity(id = 501, name = "First", createdAt = 1),
            DeckEntity(id = 502, name = "Other", createdAt = 1),
            DeckEntity(id = 501, name = "Second", createdAt = 1, parentId = 502)
        ),
        cards = listOf(CardEntity(id = 9001, deckId = 501, word = "Haus", meaning = "house", createdAt = 1, updatedAt = 1))
    )

    private fun encoded(b: BackupData) = FullBackupJson.encodeToString(BackupData.serializer(), b)

    private fun Rig.assertNothingChanged(before: DatabaseSnapshot, context: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$context: $t", before.tables[t], after.tables[t])
        assertEquals("$context: no safety backup was taken", 0, store.list().size)
        assertEquals("$context: exclusions kept", setOf(4L), runBlocking { env.settings.currentExcludedDeckIds() })
        assertEquals("$context: workspace kept", 1L, runBlocking { env.settings.currentActivePairId() })
        assertFalse("$context: no restore marked pending", runBlocking { env.settings.isFullRestorePending() })
    }

    private fun assertActionable(message: String, context: String) {
        assertTrue("$context: names the problem: $message", "deck id(s) appear more than once" in message)
        assertTrue("$context: names the id: $message", "501" in message)
        assertTrue("$context: says what to do: $message", "use another backup" in message)
    }

    @Test
    fun thePreviewRefusesIt() = rig {
        val check = runBlocking { repo.inspectBackup(BackupSource.of(encoded(repeated())), null) }
        assertTrue(check is FullBackupCheck.Invalid)
        assertActionable((check as FullBackupCheck.Invalid).reason, "preview")
    }

    @Test
    fun aRestoreRefusesItBeforeTouchingAnything() = rig {
        val before = snapshot()
        val result = runBlocking { repo.restoreBackupJson(encoded(repeated()), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertActionable(result.message, "restore")
        assertTrue("restore: says the data is unchanged", "Your current data was not changed." in result.message)
        assertNothingChanged(before, "restore")
    }

    @Test
    fun aMergeRefusesItBeforeTouchingAnything() = rig {
        val before = snapshot()
        val result = runBlocking { repo.mergeBackupJson(encoded(repeated()), SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertActionable(result.message, "merge")
        assertNothingChanged(before, "merge")
    }

    @Test
    fun aRecoveryRestoreRefusesIt() = rig {
        // A recovery file can only hold this if it was edited outside the app (with its checksum recorded afresh, or
        // without one): the reader still refuses it.
        val file = File(dir.apply { mkdirs() }, "edited.json").apply { writeText(encoded(repeated())) }
        val edited = RecoveryBackup(file, createdAt = 1, operation = RecoveryOperation.RESTORE, sizeBytes = file.length(), sha256 = null, summary = null)
        val before = snapshot()
        val result = runBlocking { repo.restoreRecoveryBackup(edited, SafetyBackup.CREATE) }
        assertFalse(result.success)
        assertActionable(result.message, "recovery restore")
        assertTrue("the edited file is not a published recovery backup", store.list().none { it.file == file })
        assertNothingChanged(before, "recovery restore")
    }

    @Test
    fun exactlyRepeatedRecordsAreRefusedTooNeverDeduplicated() = rig {
        val deck = DeckEntity(id = 501, name = "Same", createdAt = 1)
        val before = snapshot()
        val result = runBlocking { repo.restoreBackupJson(encoded(BackupData(version = 3, decks = listOf(deck, deck))), SafetyBackup.SKIP) }
        assertFalse(result.success)
        assertActionable(result.message, "identical repeat")
        assertNothingChanged(before, "identical repeat")
    }

    @Test
    fun theSameBackupWithUniqueIdsStillRestores() = rig {
        val unique = repeated().let { it.copy(decks = it.decks.take(2)) }
        val result = runBlocking { repo.restoreBackupJson(encoded(unique), SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        assertEquals(setOf(501L, 502L), env.allDecks().map { it.id }.toSet())
    }
}
