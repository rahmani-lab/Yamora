package com.rahmanilab.yamora.ui.decks.tree

import com.rahmanilab.yamora.testsupport.message
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.preferences.DeckExpansionWriter
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * B2.4a: the remembered expanded decks are fenced by the persisted **dataset epoch** (`B2.4_RECURSIVE_DECKS_PROPOSAL.md`
 * §6). A full backup can restore deck ids **and** creation times exactly, so neither identifies a dataset; the epoch,
 * advanced together with the existing restore marker before every replacement, does.
 *
 * Isolation: in-memory databases, isolated preferences, a recovery folder of the test's own.
 */
@RunWith(AndroidJUnit4::class)
class DeckExpansionStateTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val ws = 7L

    private inner class Rig(val prefs: IsolatedSettings, val env: HierarchyTestEnv, dir: File) {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
        val settings: SettingsRepository get() = env.settings
        fun epoch() = runBlocking { settings.currentDatasetEpoch() }
        fun expanded() = runBlocking { settings.deckExpansion(ws).first() }
        fun save(epoch: Long, vararg ids: Long) = runBlocking { settings.saveDeckExpansion(ws, epoch, ids.toList()) }
        fun restore(b: BackupData, safety: SafetyBackup = SafetyBackup.SKIP) =
            runBlocking { repo.restoreBackupJson(FullBackupJson.encodeToString(BackupData.serializer(), b), safety) }
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-expansion-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs -> HierarchyTestEnv(prefs.repository).use { Rig(prefs, it, dir).block() } }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** One workspace; deck 10 (created at 1000) holds deck 11; [name] tells the datasets apart. */
    private fun dataset(name: String): BackupData {
        val decks = listOf(
            DeckEntity(id = 10, name = "$name book", description = "", createdAt = 1000, languagePairId = ws, parentId = null),
            DeckEntity(id = 11, name = "$name lesson", description = "", createdAt = 1001, languagePairId = ws, parentId = 10)
        )
        val cards = decks.map { CardEntity(id = it.id * 10, deckId = it.id, word = "$name ${it.id}", meaning = "m", createdAt = 5, updatedAt = 6) }
        return BackupData(
            version = 3,
            languagePairs = listOf(LanguagePairEntity(id = ws, sourceCode = "fa", targetCode = "en", createdAt = 1, name = name)),
            decks = decks,
            cards = cards,
            schedules = cards.map { CardScheduleEntity(cardId = it.id, state = "NEW", dueAt = 0) }
        )
    }

    // ---------------------------------------------------------------- full replacement

    @Test
    fun aRestoreWithTheSameIdsAndCreationTimesDoesNotInheritTheExpansion() = rig {
        assertTrue(restore(dataset("A")).success)
        val a = epoch()
        assertTrue(save(a, 10))
        assertEquals(listOf(10L), expanded().ids)

        assertTrue(restore(dataset("B")).success) // deck 10, created at 1000 again — another dataset
        val b = epoch()
        assertTrue("the epoch advanced", b > a)
        assertEquals(emptyList<Long>(), expanded().ids)
        assertFalse(runBlocking { settings.isCurrentDataset(a) })
        assertTrue(runBlocking { settings.isCurrentDataset(b) })
        // a write prepared for dataset A is refused, even with identical ids and creation times
        assertFalse(save(a, 10))
        assertEquals(emptyList<Long>(), expanded().ids)
        assertTrue(save(b, 10))
        assertEquals(DeckExpansionStateExpect(b, listOf(10L)), DeckExpansionStateExpect(expanded().epoch, expanded().ids))
    }

    @Test
    fun aDelayedWriteFromThePreviousDatasetIsDropped() = rig {
        assertTrue(restore(dataset("A")).success)
        val a = epoch()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val writer = DeckExpansionWriter(settings, scope, debounceMillis = 400)
            writer.update(ws, a, listOf(10L))            // scheduled while dataset A is shown
            assertTrue(restore(dataset("B")).success)    // the restore commits before the debounce elapses
            runBlocking { delay(900) }                    // the delayed write has now run
            assertEquals(emptyList<Long>(), expanded().ids)
            // the same writer, flushed explicitly, reports the drop
            writer.update(ws, a, listOf(10L, 11L))
            assertFalse(runBlocking { writer.flush() })
            assertEquals(emptyList<Long>(), expanded().ids)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun undoAndRecoveryRestoreAdvanceTheEpochAndKeepEveryBackup() = rig {
        assertTrue(restore(dataset("A")).success)
        val beforeRestore = snapshot()
        val restored = restore(dataset("B"), SafetyBackup.CREATE)
        assertTrue(restored.message, restored.success)
        val e1 = epoch()
        assertTrue(save(e1, 10))

        val undo = runBlocking { recovery.restore(restored.recoveryBackup!!, SafetyBackup.CREATE) } // Undo
        assertTrue(undo.message, undo.success)
        assertTrue(epoch() > e1)
        assertEquals(emptyList<Long>(), expanded().ids)
        assertFalse(save(e1, 10))
        assertEquals(beforeRestore, snapshot())          // the data is dataset A again
        assertEquals("both recovery backups kept", 2, store.list().size)

        // a recovery restore of the backup Undo made (dataset B), also a replacement
        val e2 = epoch()
        assertTrue(save(e2, 10))
        val again = runBlocking { recovery.restore(undo.recoveryBackup!!, SafetyBackup.SKIP) }
        assertTrue(again.message, again.success)
        assertTrue(epoch() > e2)
        assertEquals(emptyList<Long>(), expanded().ids)
        assertEquals(2, store.list().size)
    }

    @Test
    fun aMergeKeepsTheExpansionAndTheEpoch() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(save(e, 10))
        val merge = runBlocking { repo.mergeBackupJson(FullBackupJson.encodeToString(BackupData.serializer(), dataset("C")), SafetyBackup.CREATE) }
        assertTrue(merge.message, merge.success)
        assertEquals(e, epoch())
        assertEquals(listOf(10L), expanded().ids)
    }

    // ---------------------------------------------------------------- interrupted, failed, rolled back

    @Test
    fun anInterruptedRestoreHidesTheExpansionUntilItIsSettled() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(save(e, 10))
        runBlocking { settings.beginFullRestore() } // the process dies before the restore commits or aborts
        assertEquals(emptyList<Long>(), expanded().ids)
        assertFalse(save(e, 10))
        assertFalse(save(epoch(), 10))              // nothing is written while the marker is set
        // next launch: the existing recovery settles the marker and drops the remembered state
        val reopened = prefs.reopened()
        assertTrue(runBlocking { reopened.recoverInterruptedFullRestore() })
        assertEquals(emptyList<Long>(), runBlocking { reopened.deckExpansion(ws).first() }.ids)
        assertTrue(runBlocking { reopened.saveDeckExpansion(ws, reopened.currentDatasetEpoch(), listOf(10L)) })
    }

    @Test
    fun aFailedPostCommitPreferenceWriteKeepsTheExpansionHidden() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(save(e, 10))
        // the first preference write of the restore (the marker) succeeds; the post-commit write fails
        var writes = 0
        prefs.beforeWrite = { if (++writes == 2) throw IOException("injected post-commit failure") }
        val result = restore(dataset("B"))
        prefs.beforeWrite = null
        assertTrue(result.message, result.success)            // the data was replaced: the restore committed
        assertTrue(runBlocking { settings.isFullRestorePending() })
        assertEquals(emptyList<Long>(), expanded().ids)
        assertFalse(save(e, 10))
        assertFalse(save(epoch(), 10))
        assertTrue(runBlocking { settings.recoverInterruptedFullRestore() })
        assertTrue(save(epoch(), 10))
    }

    @Test
    fun aRolledBackRestoreOnlyCostsTheRememberedState() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(save(e, 10))
        val before = snapshot()
        repo.restoreObserver = { if (it == RestoreStage.DECKS) throw IllegalStateException("injected failure") }
        val result = restore(dataset("B"), SafetyBackup.SKIP)
        repo.restoreObserver = null
        assertFalse(result.success)
        assertEquals("the data is unchanged", before, snapshot())
        assertFalse(runBlocking { settings.isFullRestorePending() })
        // conservative: the epoch advanced, so the expansion of the unchanged dataset is reset (documented)
        assertTrue(epoch() > e)
        assertEquals(emptyList<Long>(), expanded().ids)
        assertTrue(save(epoch(), 10))
    }

    // ---------------------------------------------------------------- restart, workspaces, pruning

    @Test
    fun theExpansionSurvivesARestartPerWorkspace() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(runBlocking { settings.saveDeckExpansion(ws, e, listOf(10L)) })
        assertTrue(runBlocking { settings.saveDeckExpansion(99L, e, listOf(500L, 501L)) })
        runBlocking { settings.setActivePairId(99L) }
        val reopened = prefs.reopened()                        // as after a process restart
        assertEquals(e, runBlocking { reopened.currentDatasetEpoch() })
        assertEquals(listOf(10L), runBlocking { reopened.deckExpansion(ws).first() }.ids)
        assertEquals(listOf(500L, 501L), runBlocking { reopened.deckExpansion(99L).first() }.ids)
        // a workspace that no longer exists is dropped
        runBlocking { reopened.pruneDeckExpansionWorkspaces(setOf(ws)) }
        assertEquals(emptyList<Long>(), runBlocking { reopened.deckExpansion(99L).first() }.ids)
        assertEquals(listOf(10L), runBlocking { reopened.deckExpansion(ws).first() }.ids)
    }

    @Test
    fun deletedDecksArePrunedOnLoad() = rig {
        assertTrue(restore(dataset("A")).success)
        val e = epoch()
        assertTrue(save(e, 10, 11, 12345))
        val stats = runBlocking { env.decks.observeDeckStats(ws).first() }
        // 11 has no sub-decks and 12345 does not exist: neither can be expanded
        assertEquals(setOf(10L), DeckTreeModel.build(stats, ws, emptySet()).prune(expanded().ids.toSet()))
        env.deleteSubtree(10)
        val after = runBlocking { env.decks.observeDeckStats(ws).first() }
        assertEquals(emptySet<Long>(), DeckTreeModel.build(after, ws, emptySet()).prune(expanded().ids.toSet()))
    }

    private data class DeckExpansionStateExpect(val epoch: Long, val ids: List<Long>)
}
