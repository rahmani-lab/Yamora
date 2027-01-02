package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The outcome of confirming a [DeckDeletionPreview]. */
sealed interface DeletionOutcome {
    /** Everything in the preview happened, atomically. */
    data object Done : DeletionOutcome

    /**
     * Nothing happened: the data changed since the preview — other decks or cards, other relationships, another
     * dataset — so the confirmation no longer describes what would be deleted. [now] is the fresh plan, to show again.
     */
    data class Stale(val now: DeletionPlan) : DeletionOutcome
}

/**
 * **Hierarchy-aware deck operations (B2.2c, B2.5a)**: deletion of a whole subtree, deletion that keeps the descendants
 * (with explicit choices for where its children and its own cards go), and previewed moves of a deck with its subtree. Each runs in **one** write transaction that starts with
 * the dataset check ([DatasetGeneration.checkCaller]) and recomputes the operation from fresh rows, so a stale screen,
 * a concurrent change or a restore can never make it do something other than what was previewed and confirmed. A
 * failure part-way rolls everything back.
 *
 * Operations are serialised by the database's write lock; they are not bulk operations, so they do not take the
 * [com.rahmanilab.yamora.data.DataOperations] slot — a deletion that waited behind an import or a merge revalidates
 * against what that operation committed, and is reported [DeletionOutcome.Stale] if it changed anything relevant.
 * Waiting suspends the caller (Room runs the transaction on its own thread): the main thread is never blocked. Each
 * operation takes no lock but the database's, so it cannot deadlock with a bulk operation.
 *
 * **Datasets.** A preview is stamped with [DatasetGeneration.inTransaction] — the generation as seen inside its read
 * transaction — and the write transaction compares it with the same value, so an operation queued behind a restore can
 * never run on the restored data, with or without a screen session, even before the restore's generation is published.
 *
 * **Cancellation** (as for restore and merge): a caller cancelled before the write transaction has made a change —
 * also while it waited for the database — gets a CancellationException and nothing happens. Once the first change is
 * made the transaction runs to its end, so a committed operation is always reported as done.
 */
class DeckOperations(private val db: YamoraDatabase) {

    private val deckDao get() = db.deckDao()
    private val cardDao get() = db.cardDao()

    /** Plans on the rows as they are now; call inside a transaction (one snapshot). */
    private suspend fun planNow(
        deckId: Long,
        kind: DeletionKind,
        directCards: DirectCards,
        generation: Long,
        childDestination: ChildDestination?
    ): DeletionPlan {
        // Every deck (all workspaces: the safety rules look at every stored link pointing in) and the cards of the
        // deck's subtree — the recursive query gives the same subtree as the planner's engine.
        val decks = deckDao.getAll().map { it.toDeckRecord() }
        val cards = cardDao.cardsInSubtree(deckId).groupBy({ it.deckId }, { it.id })
        return DeckDeletionPlanner.plan(decks, cards, deckId, kind, directCards, generation, childDestination)
    }

    /** The preview of deleting [deckId] and its whole subtree, at any depth (read as one snapshot). */
    suspend fun previewSubtreeDeletion(deckId: Long): DeletionPlan = db.withTransaction {
        planNow(deckId, DeletionKind.SUBTREE, DirectCards.NoneExpected, DatasetGeneration.inTransaction(), childDestination = null)
    }

    /**
     * The preview of deleting [deckId] only: its children, each with its whole subtree, go to [children] (an explicit
     * choice with no default, R3: the deleted deck's parent, the top level, or another valid deck), and its own cards
     * are handled as [directCards] says — refused when it has cards and the choice is [DirectCards.NoneExpected].
     */
    suspend fun previewDeletionKeepingDescendants(deckId: Long, children: ChildDestination, directCards: DirectCards): DeletionPlan =
        db.withTransaction {
            planNow(deckId, DeletionKind.KEEP_DESCENDANTS, directCards, DatasetGeneration.inTransaction(), children)
        }

    /**
     * Test seam (as `ImportExportRepository.restoreObserver`): called inside the write transaction once the operation is
     * past its last cancellation point, right before its first change.
     */
    internal var pointOfNoReturnObserver: (suspend () -> Unit)? = null

    /**
     * Runs [block] in one write transaction that ends exactly as reported: the caller's cancellation is honoured until
     * [block] signals, through `beforeChanges`, that it is about to make its first change; after that the transaction
     * runs to its end and its outcome is returned — also to a caller cancelled meanwhile. (Room finishes the transaction
     * in a child coroutine; the result can then reach a cancelled caller as a CancellationException although the
     * transaction committed. The outcome is therefore kept here and returned in that case.)
     */
    private suspend fun <T> writeTransaction(block: suspend (beforeChanges: suspend () -> Unit) -> T): T {
        val caller = currentCoroutineContext()[Job]
        caller?.ensureActive()
        var outcome: Result<T>? = null
        try {
            withContext(NonCancellable) {
                outcome = runCatching {
                    db.withTransaction {
                        DatasetGeneration.checkCaller()
                        caller?.ensureActive() // cancelled while waiting for the database: nothing happens
                        block {
                            caller?.ensureActive()
                            pointOfNoReturnObserver?.invoke()
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            // The caller was cancelled while the result came back: what counts is how the transaction itself ended.
            if (outcome == null) throw e
        }
        return outcome!!.getOrThrow()
    }

    /**
     * Carries out exactly [preview], atomically, or nothing. Inside the write transaction: the dataset check, then the
     * same plan recomputed from fresh rows must equal [preview] (decks, cards, links, destination — not just counts);
     * otherwise [DeletionOutcome.Stale] and nothing is written. Afterwards no more decks may point at a missing parent
     * than before (checked before the commit; a violation rolls back). Since schema v10 the parent key (`NO ACTION`)
     * also refuses, statement by statement, any delete that would leave a deck pointing at a deleted one; that failure
     * rolls the whole deletion back too.
     */
    suspend fun delete(preview: DeckDeletionPreview): DeletionOutcome = writeTransaction { beforeChanges ->
        val fresh = planNow(preview.deckId, preview.kind, preview.directCards, DatasetGeneration.inTransaction(), preview.childDestination)
        if (fresh !is DeletionPlan.Ready || fresh.preview != preview) return@writeTransaction DeletionOutcome.Stale(fresh)

        val missingBefore = deckDao.countMissingParents()
        beforeChanges() // the last point at which cancellation is honoured: nothing has been changed yet
        when (preview.kind) {
            DeletionKind.SUBTREE -> {
                // A loop cut at this deck (malformed older data only): its stored parent lies below it and is deleted
                // first. That one link is cleared first, so every delete satisfies the parent key (B2.3). No other deck
                // of the subtree can point at a deck deleted before it: their stored parents are their parents in the view.
                val root = preview.deletedDecks.first()
                val storedParent = root.storedParentId
                if (storedParent != null && storedParent != root.id && preview.deletedDecks.any { it.id == storedParent }) {
                    check(deckDao.setParent(root.id, null) == 1) { "deck ${root.id} vanished inside the transaction" }
                }
                // Children before parents, each row once; cards, schedules, history and links cascade.
                for (deck in preview.deletedDecks.asReversed()) {
                    check(deckDao.deleteById(deck.id) == 1) { "deck ${deck.id} vanished inside the transaction" }
                }
            }
            DeletionKind.KEEP_DESCENDANTS -> {
                preview.destinationDeckId?.let { to ->
                    check(cardDao.moveAllCards(preview.deckId, to) == preview.movedCardIds.size) { "the cards to move changed" }
                }
                val parent = preview.reparented.firstOrNull()?.toParentId
                check(deckDao.reparentChildren(preview.deckId, parent, preview.workspaceId) == preview.reparented.size) { "the children changed" }
                // The own cards left (only with DirectCards.Delete) cascade with the deck row.
                check(deckDao.deleteById(preview.deckId) == 1) { "deck ${preview.deckId} vanished inside the transaction" }
            }
        }
        check(deckDao.countMissingParents() <= missingBefore) { "a deletion must never leave a deck pointing at a missing parent" }
        DeletionOutcome.Done
    }

    /** Plans on the rows as they are now; call inside a transaction (one snapshot). */
    private suspend fun movePlanNow(deckId: Long, newParentId: Long?, generation: Long): MovePlan =
        DeckMovePlanner.plan(deckDao.getAll().map { it.toDeckRecord() }, cardDao.cardsInSubtree(deckId).size, deckId, newParentId, generation)

    /**
     * The preview of moving [deckId], with its whole subtree, under [newParentId] (null: the top level), read as one
     * snapshot (B2.5a, R2).
     */
    suspend fun previewMove(deckId: Long, newParentId: Long?): MovePlan = db.withTransaction {
        movePlanNow(deckId, newParentId, DatasetGeneration.inTransaction())
    }

    /**
     * Carries out exactly [preview], atomically, or nothing (B2.5a, R2). Inside the write transaction: the dataset check,
     * then the same move recomputed from fresh rows must equal [preview] (the deck, its old and new parent, every deck
     * moving with it, their card count, the dataset); otherwise [MoveOutcome.Stale] and nothing changes. Only the moving
     * deck's own parent link changes: the subtree comes along, every id, card, schedule, review and preference is kept.
     * Afterwards no more decks may point at a missing parent than before (a violation rolls back).
     */
    suspend fun move(preview: MovePreview): MoveOutcome = writeTransaction { beforeChanges ->
        val fresh = movePlanNow(preview.deckId, preview.toParentId, DatasetGeneration.inTransaction())
        if (fresh !is MovePlan.Ready || fresh.preview != preview) return@writeTransaction MoveOutcome.Stale(fresh)
        val missingBefore = deckDao.countMissingParents()
        beforeChanges() // the last point at which cancellation is honoured: nothing has been changed yet
        check(deckDao.setParent(preview.deckId, preview.toParentId) == 1) { "deck ${preview.deckId} vanished inside the transaction" }
        check(deckDao.countMissingParents() <= missingBefore) { "a move must never leave a deck pointing at a missing parent" }
        MoveOutcome.Moved
    }

    // ------------------------------------------------------------------------------ Merge and Group (M2, B2.7)

    /** Plans on the rows as they are now with [excluded]; call inside a transaction (one snapshot). */
    private suspend fun reorganizationPlanNow(request: ReorganizationRequest, excluded: Set<Long>, generation: Long): ReorganizationPlan {
        val decks = deckDao.getAll().map { it.toDeckRecord() }
        val cards = cardDao.cardsInWorkspace(request.workspaceId).groupBy({ it.deckId }, { it.id })
        return DeckReorganizationPlanner.plan(decks, cards, excluded, request, generation)
    }

    /** The preview of a merge or a group, read as one snapshot, with the daily-review exclusions [excluded]. */
    suspend fun previewReorganization(request: ReorganizationRequest, excluded: Set<Long>): ReorganizationPlan =
        db.withTransaction { reorganizationPlanNow(request, excluded, DatasetGeneration.inTransaction()) }

    /** Where a reorganization has got to inside its write transaction (the test seam below). */
    enum class ReorganizationStep { BACKUP_MADE, NEW_DECK_CREATED, MOVED, DELETED }

    /** Test seam: called inside the write transaction after each step (failure injection, M2). */
    internal var reorganizationObserver: (suspend (ReorganizationStep) -> Unit)? = null

    /**
     * Carries out exactly [preview], atomically, or nothing (M2). Inside **one** write transaction:
     * 1. the dataset check, then the same request planned again from fresh rows and the exclusions as they are now
     *    ([excludedNow]) must give an **equal** preview (R-6), else [ReorganizationOutcome.Stale] and nothing is written;
     * 2. [recoveryBackup], if given, saves the recovery backup **here**, under the write lock, so it is exactly the state
     *    the operation starts from (R-5). If it fails, nothing changes: [ReorganizationOutcome.RecoveryBackupFailed];
     * 3. the new deck is created where the preview says;
     * 4. Merge: the planned cards move into it (only their deck changes), then the planned empty decks are deleted,
     *    children before parents, each checked empty first. Group: each moving deck gets the new deck as its parent;
     * 5. before the commit: no card left the workspace, every moved card is in the new deck, no loop through the new
     *    deck, and no more decks point at a missing parent than before. A violation rolls everything back.
     *
     * Cancellation is honoured until the first change, as for the other operations.
     */
    suspend fun reorganize(
        preview: ReorganizationPreview,
        excludedNow: suspend () -> Set<Long>,
        recoveryBackup: (suspend () -> RecoveryBackup)?
    ): ReorganizationOutcome = try {
        writeTransaction { beforeChanges ->
            val observe = reorganizationObserver
            val fresh = reorganizationPlanNow(preview.toRequest(), excludedNow(), DatasetGeneration.inTransaction())
            if (fresh !is ReorganizationPlan.Ready || fresh.preview != preview) return@writeTransaction ReorganizationOutcome.Stale(fresh)
            val backup = recoveryBackup?.invoke()
            observe?.invoke(ReorganizationStep.BACKUP_MADE)
            val missingBefore = deckDao.countMissingParents()
            val cardsBefore = cardDao.countInWorkspace(preview.workspaceId)
            beforeChanges() // the last point at which cancellation is honoured: nothing has been changed yet
            val newId = deckDao.insert(
                DeckEntity(name = preview.name, createdAt = System.currentTimeMillis(), languagePairId = preview.workspaceId, parentId = preview.parentId)
            )
            observe?.invoke(ReorganizationStep.NEW_DECK_CREATED)
            when (preview.kind) {
                ReorganizationKind.MERGE -> {
                    var moved = 0
                    for (chunk in preview.movedCardIds.chunked(MOVE_CHUNK)) moved += cardDao.moveCards(chunk, newId)
                    check(moved == preview.movedCardIds.size) { "the cards to move changed" }
                    observe?.invoke(ReorganizationStep.MOVED)
                    for (deck in preview.deletedDecks) {
                        check(cardDao.countInDeck(deck.id) == 0 && deckDao.getChildren(deck.id).isEmpty()) { "deck ${deck.id} is not empty" }
                        check(deckDao.deleteById(deck.id) == 1) { "deck ${deck.id} vanished inside the transaction" }
                    }
                    observe?.invoke(ReorganizationStep.DELETED)
                    check(cardDao.countInDeck(newId) == preview.movedCardIds.size) { "every moved card must be in the new deck" }
                }
                ReorganizationKind.GROUP -> {
                    for (m in preview.movingDecks) check(deckDao.setParent(m.deck.id, newId) == 1) { "deck ${m.deck.id} vanished inside the transaction" }
                    observe?.invoke(ReorganizationStep.MOVED)
                    val after = DeckForest.build(deckDao.getAll().map { it.toDeckRecord() })
                    check(after.issues.none { it is HierarchyIssue.Cycle && newId in it.members }) { "a group must never form a loop" }
                    check(preview.movingDecks.all { after.parentOf(it.deck.id) == newId }) { "every moving deck must be below the new deck" }
                }
            }
            check(cardDao.countInWorkspace(preview.workspaceId) == cardsBefore) { "no card may leave the workspace" }
            check(deckDao.countMissingParents() <= missingBefore) { "a reorganization must never leave a deck pointing at a missing parent" }
            ReorganizationOutcome.Done(newId, backup)
        }
    } catch (e: RecoveryBackupException) {
        ReorganizationOutcome.RecoveryBackupFailed(e.reason) // thrown inside the transaction: rolled back, nothing changed
    }

    /**
     * Moves [deckId] under [newParentId] (null: the top level), validated against the **stored** links read inside the
     * write transaction ([DeckForest.checkMove]): never into its own subtree, never onto itself, never into another
     * workspace, never under a missing deck. Two moves racing to form a loop are serialised by the write lock, so the
     * second sees the first and is rejected. The primitive under [move]; the UI uses the previewed [move] (B2.5).
     */
    suspend fun moveDeck(deckId: Long, newParentId: Long?): MoveCheck = writeTransaction { beforeChanges ->
        val check = DeckForest.build(deckDao.getAll().map { it.toDeckRecord() }).checkMove(deckId, newParentId)
        if (check == MoveCheck.Allowed) {
            beforeChanges()
            check(deckDao.setParent(deckId, newParentId) == 1) { "deck $deckId vanished" }
        }
        check
    }
}

/** Cards moved per statement (below SQLite's variable limit). */
private const val MOVE_CHUNK = 500

/** The request [this] preview answers: planned again inside the write transaction (R-6). */
internal fun ReorganizationPreview.toRequest() = ReorganizationRequest(
    kind = kind,
    workspaceId = workspaceId,
    selections = selections.associate { it.deck.id to it.scope },
    name = name,
    parentId = parentId,
    deleteEmptied = deleteEmptied,
    includeInDailyReview = includeInDailyReview
)
