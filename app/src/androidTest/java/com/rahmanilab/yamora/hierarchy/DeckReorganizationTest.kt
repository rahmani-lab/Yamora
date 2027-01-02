package com.rahmanilab.yamora.hierarchy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeckReorganizer
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationOutcome
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.data.repository.ReorganizationPreview
import com.rahmanilab.yamora.data.repository.ReorganizationRequest
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.migration.MigrationTestSupport
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.message
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Merge and Group Decks, end to end on Android's SQLite (M2).** The real repository, transaction and recovery-backup
 * store, with an in-memory database and isolated preferences:
 *
 * * R-7: card identities, contents, schedules, review history, tags and links are preserved, **every row compared**;
 *   only a moved card's deck (Merge) or a moved deck's parent (Group) changes, and other workspaces are untouched;
 * * R-6: any material change between the preview and the confirmation — a deck renamed on a path, a card added, an
 *   exclusion changed, a restore — makes it stale, and nothing changes;
 * * atomicity: a failure at any step rolls everything back; cancellation before the first change changes nothing;
 * * R-5: the recovery backup is the exact pre-operation state (restoring it gives every row back); if it cannot be
 *   made, nothing changes;
 * * R-3: the new deck's daily-review setting is applied; a group keeps every existing exclusion;
 * * the data-operation slot: one bulk operation at a time.
 */
@RunWith(AndroidJUnit4::class)
class DeckReorganizationTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class Rig(val prefs: IsolatedSettings, val env: HierarchyTestEnv, dir: File) {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
        val reorganizer = DeckReorganizer(env.operations, env.settings, repo)
        val ops: DeckOperations get() = env.operations
        val ws: Long get() = env.pair

        // Book › Unit 1 › Vocab, Unit 1 › Grammar, Book › Unit 2; Travel › Airport; Empty. Workspace 2: Other.
        val book = env.deck("Book")
        val unit1 = env.deck("Unit 1", book)
        val vocab = env.deck("Vocab", unit1)
        val grammar = env.deck("Grammar", unit1)
        val unit2 = env.deck("Unit 2", book)
        val travel = env.deck("Travel")
        val airport = env.deck("Airport", travel)
        val empty = env.deck("Empty")
        val otherWs: Long = runBlocking { env.db.languagePairDao().insert(LanguagePairEntity(sourceCode = "de", targetCode = "en", createdAt = 1, name = "Other")) }
        val other = env.deck("Other", pair = otherWs)
        val cards: Map<Long, List<Long>> = listOf(book, unit1, vocab, grammar, unit2, travel, airport, other).associateWith { env.fill(it, due = 1, new = 1, learned = 1) }

        init {
            // History, tags and links on cards that move, and on cards that do not.
            runBlocking {
                val db = env.db
                val all = cards.values.flatten()
                db.reviewLogDao().insertAll(all.map { ReviewLogEntity(cardId = it, rating = 3, reviewedAt = env.now - 1000 * it, previousIntervalDays = 1, nextIntervalDays = 4) })
                val tag = db.tagDao().insertTag(TagEntity(name = "verbs"))
                db.tagDao().insertAllCrossRefs(all.filterIndexed { i, _ -> i % 2 == 0 }.map { CardTagCrossRef(it, tag) })
                db.cardLinkDao().insertAll(listOf(CardLinkCrossRef(cards.getValue(vocab)[0], cards.getValue(travel)[0]), CardLinkCrossRef(cards.getValue(book)[0], cards.getValue(other)[0])))
            }
        }

        fun snapshot(): DatabaseSnapshot = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)

        fun preview(r: ReorganizationRequest): ReorganizationPreview = runBlocking {
            when (val p = reorganizer.preview(r)) {
                is ReorganizationPlan.Ready -> p.preview
                is ReorganizationPlan.Refused -> throw AssertionError("refused: $p")
            }
        }

        fun request(
            kind: ReorganizationKind,
            selections: Map<Long, DeckScope>,
            name: String = "New deck",
            parent: Long? = null,
            deleteEmptied: Boolean = false,
            include: Boolean = true
        ) = ReorganizationRequest(kind, ws, selections, name, parent, deleteEmptied, include)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-reorganize-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs -> HierarchyTestEnv(prefs.repository).use { Rig(prefs, it, dir).block() } }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Every table except `cards` and `decks` is row-for-row identical; those two are returned for the caller. */
    private fun assertOnlyCardsAndDecksChanged(before: DatabaseSnapshot, after: DatabaseSnapshot) {
        for (table in before.tables.keys - setOf("cards", "decks")) {
            assertEquals("table $table must be unchanged", before.tables[table], after.tables[table])
        }
    }

    /** `cards` rows with the deck column replaced by [deckOf] (the card id is the row's `id=` column). */
    private fun cardsWithDecks(rows: List<String>, deckOf: (cardId: Long, deckId: Long) -> Long): List<String> = rows.map { row ->
        val id = Regex("(?:^| \\| )id=i:(\\d+)").find(row)!!.groupValues[1].toLong()
        row.replace(Regex("deckId=i:(\\d+)")) { m -> "deckId=i:" + deckOf(id, m.groupValues[1].toLong()) }
    }.sorted()

    // -------------------------------------------------------------------------------------------- R-7: preservation

    @Test
    fun aMergePreservesEveryCardsIdentityContentsScheduleHistoryTagsAndLinks() = rig {
        val before = snapshot()
        val p = preview(request(ReorganizationKind.MERGE, mapOf(unit1 to DeckScope.SUBTREE, vocab to DeckScope.DIRECT, book to DeckScope.DIRECT), name = "All units", deleteEmptied = true))
        val moved = (cards.getValue(book) + cards.getValue(unit1) + cards.getValue(vocab) + cards.getValue(grammar)).sorted()
        assertEquals(moved, p.movedCardIds)
        assertEquals("Unit 1's subtree, children first; Book keeps Unit 2", listOf(setOf(vocab, grammar), setOf(unit1)), listOf(p.deletedDecks.take(2).map { it.id }.toSet(), setOf(p.deletedDecks[2].id)))

        val r = runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }
        val done = r.outcome as ReorganizationOutcome.Done
        val after = snapshot()
        assertOnlyCardsAndDecksChanged(before, after)
        // Cards: every row identical but for the moved cards' deck.
        assertEquals(cardsWithDecks(before.tables.getValue("cards")) { id, d -> if (id in moved) done.newDeckId else d }, after.tables.getValue("cards"))
        // Decks: the new one added, exactly the planned ones deleted, nothing else touched.
        val decksAfter = env.allDecks()
        assertEquals(setOf(book, unit2, travel, airport, empty, other, done.newDeckId), decksAfter.map { it.id }.toSet())
        val created = decksAfter.single { it.id == done.newDeckId }
        assertEquals("All units", created.name)
        assertEquals(null, created.parentId)
        assertEquals(ws, created.languagePairId)
        assertEquals(0, MigrationTestSupport.foreignKeyViolations(env.db.openHelper.readableDatabase))
        assertEquals(0, runBlocking { env.db.deckDao().countMissingParents() })
    }

    @Test
    fun aGroupChangesOnlyTheMovedDecksParentsAndKeepsEveryExclusion() = rig {
        runBlocking { env.settings.setDecksIncludedInGlobal(listOf(grammar, airport), included = false) }
        val before = snapshot()
        val p = preview(request(ReorganizationKind.GROUP, mapOf(unit1 to DeckScope.SUBTREE, grammar to DeckScope.SUBTREE, travel to DeckScope.SUBTREE), name = "Languages", parent = empty, include = false))
        assertEquals(setOf(unit1, travel), p.movingDecks.map { it.deck.id }.toSet())
        assertEquals(listOf(grammar), p.movingDecks.single { it.deck.id == unit1 }.excludedInSubtree)

        val r = runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }
        val done = r.outcome as ReorganizationOutcome.Done
        assertTrue(r.dailyReviewApplied)
        val after = snapshot()
        assertOnlyCardsAndDecksChanged(before, after)
        assertEquals("no card changes in a group", before.tables["cards"], after.tables["cards"])
        val decksAfter = env.allDecks().associateBy { it.id }
        assertEquals(done.newDeckId, decksAfter.getValue(unit1).parentId)
        assertEquals(done.newDeckId, decksAfter.getValue(travel).parentId)
        assertEquals(empty, decksAfter.getValue(done.newDeckId).parentId)
        assertEquals("Vocab still under Unit 1", unit1, decksAfter.getValue(vocab).parentId)
        assertEquals(book, decksAfter.getValue(unit2).parentId)
        // R-3: every existing exclusion kept; the new deck out of the daily review, as chosen.
        assertEquals(setOf(grammar, airport, done.newDeckId), runBlocking { env.settings.currentExcludedDeckIds() })
    }

    @Test
    fun theNewDeckIsInTheDailyReviewByDefaultAndAFailedSettingIsReported() = rig {
        val merged = runBlocking { reorganizer.reorganize(preview(request(ReorganizationKind.MERGE, mapOf(travel to DeckScope.SUBTREE))), recoveryBackup = false) }
        assertTrue((merged.outcome as ReorganizationOutcome.Done).newDeckId !in runBlocking { env.settings.currentExcludedDeckIds() })
        // The deck is created even if its daily-review setting cannot be written; the result says so.
        val p = preview(request(ReorganizationKind.GROUP, mapOf(book to DeckScope.SUBTREE), include = false))
        prefs.failWrites = true
        val r = runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }
        prefs.failWrites = false
        assertTrue(r.outcome is ReorganizationOutcome.Done)
        assertEquals(false, r.dailyReviewApplied)
    }

    // -------------------------------------------------------------------------------------------- R-6: stale previews

    @Test
    fun anyMaterialChangeAfterThePreviewMakesItStaleAndNothingChanges() = rig {
        val r = request(ReorganizationKind.MERGE, mapOf(unit1 to DeckScope.SUBTREE), deleteEmptied = true)
        fun staleAfter(change: () -> Unit) {
            val p = preview(r)
            change()
            val before = snapshot()
            val outcome = runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }.outcome
            assertTrue("expected Stale, was $outcome", outcome is ReorganizationOutcome.Stale)
            assertEquals("nothing changed", before, snapshot())
        }
        staleAfter { runBlocking { env.db.deckDao().update(env.deckEntity(vocab).copy(name = "Words")) } }       // a path
        staleAfter { env.fill(grammar, due = 0, new = 1, learned = 0) }                                           // a card
        staleAfter { runBlocking { env.settings.setDeckIncludedInGlobal(unit1, included = false) } }             // an exclusion
        staleAfter { runBlocking { env.db.deckDao().setParent(grammar, book) } }                                 // membership
    }

    @Test
    fun aRestoreAfterThePreviewMakesItStale() = rig {
        val p = preview(request(ReorganizationKind.GROUP, mapOf(travel to DeckScope.SUBTREE)))
        val backup = runBlocking { repo.exportBackupJson() }
        val restored = runBlocking { repo.restoreBackupJson(backup, SafetyBackup.SKIP) }
        assertTrue(restored.message, restored.success)
        val before = snapshot()
        val outcome = runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }.outcome
        assertTrue("expected Stale, was $outcome", outcome is ReorganizationOutcome.Stale)
        assertEquals(before, snapshot())
    }

    // -------------------------------------------------------------------------------------------- atomicity

    @Test
    fun aFailureAtAnyStepRollsEverythingBack() = rig {
        val steps = mapOf(
            ReorganizationKind.MERGE to DeckOperations.ReorganizationStep.values().toList(),
            ReorganizationKind.GROUP to DeckOperations.ReorganizationStep.values().filter { it != DeckOperations.ReorganizationStep.DELETED }
        )
        for ((kind, kindSteps) in steps) for (step in kindSteps) {
            val p = preview(request(kind, mapOf(unit1 to DeckScope.SUBTREE, travel to DeckScope.SUBTREE), deleteEmptied = kind == ReorganizationKind.MERGE))
            val before = snapshot()
            ops.reorganizationObserver = { if (it == step) throw IllegalStateException("injected at $it") }
            try {
                runBlocking { reorganizer.reorganize(p, recoveryBackup = false) }
                fail("expected the injected failure at $step ($kind)")
            } catch (e: IllegalStateException) {
                assertEquals("injected at $step", e.message)
            } finally {
                ops.reorganizationObserver = null
            }
            assertEquals("rolled back at $step ($kind)", before, snapshot())
        }
    }

    @Test
    fun cancellingBeforeTheFirstChangeChangesNothing() = rig {
        val p = preview(request(ReorganizationKind.MERGE, mapOf(travel to DeckScope.SUBTREE)))
        val before = snapshot()
        val started = CompletableDeferred<Unit>()
        runBlocking {
            val job = async(Dispatchers.Default) {
                ops.reorganizationObserver = { if (it == DeckOperations.ReorganizationStep.BACKUP_MADE) { started.complete(Unit); kotlinx.coroutines.delay(2_000) } }
                reorganizer.reorganize(p, recoveryBackup = false)
            }
            started.await()
            job.cancel()
            try {
                job.await()
                fail("expected the cancellation")
            } catch (e: kotlinx.coroutines.CancellationException) {
                // expected
            }
        }
        ops.reorganizationObserver = null
        assertEquals(before, snapshot())
    }

    // -------------------------------------------------------------------------------------------- R-5: recovery backup

    @Test
    fun theRecoveryBackupIsTheExactPreOperationStateAndRestoringItUndoesTheOperation() = rig {
        val before = snapshot()
        val p = preview(request(ReorganizationKind.MERGE, mapOf(book to DeckScope.SUBTREE, travel to DeckScope.SUBTREE), deleteEmptied = true))
        val done = runBlocking { reorganizer.reorganize(p, recoveryBackup = true) }.outcome as ReorganizationOutcome.Done
        assertNotNull(done.recoveryBackup)
        val backup = done.recoveryBackup!!
        assertEquals(RecoveryOperation.REORGANIZE, backup.operation)
        // Undo: restoring the backup gives every row back (the restore path recreates ids exactly).
        val restored = runBlocking { recovery.restore(backup, SafetyBackup.SKIP) }
        assertTrue(restored.message, restored.success)
        val undone = snapshot()
        for (table in before.tables.keys) assertEquals("table $table after Undo", before.tables[table], undone.tables[table])
    }

    @Test
    fun whenTheRecoveryBackupFailsNothingChanges() = rig {
        // A store that reports no free space: the backup is refused before anything is written.
        val full = RecoveryBackupStore(File(store.directory.parentFile, store.directory.name + "-full"), CompactBackupJson, AndroidFileSync::syncDirectory, usableSpace = { 0L })
        val noSpace = DeckReorganizer(ops, env.settings, ImportExportRepository(env.db, env.decks, env.cards, env.settings, full))
        val p = preview(request(ReorganizationKind.GROUP, mapOf(travel to DeckScope.SUBTREE)))
        val before = snapshot()
        val outcome = runBlocking { noSpace.reorganize(p, recoveryBackup = true) }.outcome
        assertEquals(ReorganizationOutcome.RecoveryBackupFailed(com.rahmanilab.yamora.data.backup.RecoveryBackupException.Reason.INSUFFICIENT_SPACE), outcome)
        assertEquals("nothing changed", before, snapshot())
        full.directory.deleteRecursively()
    }

    // -------------------------------------------------------------------------------------------- the slot

    @Test
    fun anotherBulkOperationInProgressMakesItBusy() = rig {
        val p = preview(request(ReorganizationKind.GROUP, mapOf(travel to DeckScope.SUBTREE)))
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        runBlocking {
            val other = launch(Dispatchers.Default) {
                DataOperations.runExclusive(DataOperations.Kind.IMPORT, busy = {}) { holding.complete(Unit); release.await() }
            }
            holding.await()
            val before = snapshot()
            assertEquals(ReorganizationOutcome.Busy, reorganizer.reorganize(p, recoveryBackup = false).outcome)
            assertEquals(before, snapshot())
            release.complete(Unit)
            other.join()
        }
        assertNull(DataOperations.running.value)
    }
}
