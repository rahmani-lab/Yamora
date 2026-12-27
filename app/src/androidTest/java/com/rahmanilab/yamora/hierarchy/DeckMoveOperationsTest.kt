package com.rahmanilab.yamora.hierarchy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.repository.ChildDestination
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.MoveOutcome
import com.rahmanilab.yamora.data.repository.MovePlan
import com.rahmanilab.yamora.data.repository.MovePreview
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Previewed moves and the deletion choices of R3 at the repository level (B2.5).** A move takes the deck's whole
 * subtree along, atomically, keeping every id, card, schedule, review, tag and link; it is refused into the deck itself,
 * its own subtree, another workspace or a missing deck; it runs only if its preview, recomputed inside the write
 * transaction, is unchanged. Deleting a deck while keeping its sub-decks sends them, each whole, to the deleted deck's
 * parent, the top level or another valid deck. Deep chains work without any depth limit. In-memory databases only.
 */
@RunWith(AndroidJUnit4::class)
class DeckMoveOperationsTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    private fun HierarchyTestEnv.plan(id: Long, to: Long?): MovePlan = runBlocking { operations.previewMove(id, to) }
    private fun HierarchyTestEnv.ready(id: Long, to: Long?): MovePreview =
        (plan(id, to) as? MovePlan.Ready)?.preview ?: throw AssertionError("expected a move plan, got ${plan(id, to)}")
    private fun HierarchyTestEnv.move(p: MovePreview): MoveOutcome = runBlocking { operations.move(p) }
    private fun HierarchyTestEnv.parentOf(id: Long) = allDecks().single { it.id == id }.parentId
    private fun HierarchyTestEnv.forest() = DeckForest.build(allDecks().map { DeckRecord(it.id, it.parentId, it.languagePairId, it.name, it.createdAt) })
    private fun HierarchyTestEnv.snapshot() = DatabaseSnapshot.take(db.openHelper.readableDatabase)
    private fun HierarchyTestEnv.assertUnchangedSince(before: DatabaseSnapshot, what: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$what: $t", before.tables[t], after.tables[t])
    }

    /** Everything a move must keep: the cards (but their deck), schedules, history, tags, links, and every deck row but the mover's parent. */
    private fun HierarchyTestEnv.learningState() = runBlocking {
        listOf(
            db.cardDao().getAllCards().sortedBy { it.id },
            db.cardScheduleDao().getAll().sortedBy { it.cardId },
            db.reviewLogDao().getAll().sortedBy { it.id },
            db.tagDao().getAllCrossRefs().sortedBy { it.cardId },
            db.cardLinkDao().getAll().sortedBy { it.cardId }
        )
    }

    // ------------------------------------------------------------------------------------------------- moves

    @Test
    fun aDeckMovesUnderAnotherParentWithItsWholeSubtreeAndAllItsLearningData() = env { e ->
        val from = e.deck("From")
        val to = e.deck("To")
        val ids = e.chain(4, prefix = "M") // M0 › M1 › M2 › M3
        assertEquals(MoveCheck.Allowed, runBlocking { e.operations.moveDeck(ids[0], from) })
        val own = e.fill(ids[1], due = 1, new = 1, learned = 1)
        runBlocking {
            val tag = e.db.tagDao().insertTag(TagEntity(name = "kept"))
            own.forEach { e.db.tagDao().insertCrossRef(CardTagCrossRef(cardId = it, tagId = tag)) }
            own.forEach { e.db.reviewLogDao().insert(ReviewLogEntity(cardId = it, rating = 3, reviewedAt = e.now, previousIntervalDays = 1, nextIntervalDays = 3)) }
            e.db.cardLinkDao().insertAll(listOf(CardLinkCrossRef(cardId = own[0], linkedCardId = own[1])))
        }
        val before = e.learningState()
        val decksBefore = e.allDecks().associateBy { it.id }

        val p = e.ready(ids[0], to)
        assertEquals(from, p.fromParentId)
        assertEquals(to, p.toParentId)
        assertEquals(ids, p.subtreeDeckIds)
        assertEquals(3, p.subDeckCount)
        assertEquals(4 * 5 + 3, p.cardCount)
        assertEquals(MoveOutcome.Moved, e.move(p))

        assertEquals(to, e.parentOf(ids[0]))
        assertEquals("cards, schedules, history, tags and links are untouched", before, e.learningState())
        for (d in e.allDecks()) {
            val was = decksBefore.getValue(d.id)
            if (d.id == ids[0]) assertEquals("only the parent link changes", was.copy(parentId = to), d)
            else assertEquals("${d.name} is untouched", was, d)
        }
        assertEquals(listOf(to) + ids, e.forest().subtreeOf(to))
        assertTrue(e.forest().isWellFormed)
        assertTrue(e.orphanNames().isEmpty())
    }

    @Test
    fun anIndependentDeckMovesUnderAnotherAndASubDeckIsPromoted() = env { e ->
        val a = e.deck("A")
        val b = e.deck("B")
        val b1 = e.deck("B1", b)
        assertEquals(MoveOutcome.Moved, e.move(e.ready(b, a)))
        assertEquals(a, e.parentOf(b))
        assertEquals(b, e.parentOf(b1))
        // Promotion: a sub-deck becomes a top-level deck, keeping its own sub-decks.
        assertEquals(MoveOutcome.Moved, e.move(e.ready(b, null)))
        assertNull(e.parentOf(b))
        assertEquals(b, e.parentOf(b1))
        assertEquals(MovePlan.Unchanged, e.plan(b, null))
        assertEquals(MovePlan.Unchanged, e.plan(b1, b))
    }

    @Test
    fun invalidDestinationsAreRefusedAndNothingChanges() = env { e ->
        val top = e.deck("Top")
        val mid = e.deck("Mid", top)
        val leaf = e.deck("Leaf", mid)
        val other = e.deck("Other", pair = e.pair + 1)
        val before = e.snapshot()
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), e.plan(top, leaf))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), e.plan(top, mid))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.ONTO_ITSELF), e.plan(mid, mid))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.OTHER_WORKSPACE), e.plan(mid, other))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.OTHER_WORKSPACE), e.plan(other, top))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.UNKNOWN_PARENT), e.plan(mid, 999_999L))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.UNKNOWN_DECK), e.plan(999_998L, top))
        e.assertUnchangedSince(before, "refused moves")
    }

    @Test
    fun aMoveWhoseSubtreeOrDestinationChangedAfterThePreviewIsStaleAndMovesNothing() = env { e ->
        val a = e.deck("A")
        val b = e.deck("B")
        val b1 = e.deck("B1", b)
        // A deck added to the moving subtree after the preview.
        val p = e.ready(b, a)
        e.deck("B2", b1)
        var before = e.snapshot()
        val stale = e.move(p)
        assertTrue(stale is MoveOutcome.Stale)
        assertTrue("the fresh plan is offered", (stale as MoveOutcome.Stale).now is MovePlan.Ready)
        e.assertUnchangedSince(before, "a stale move")
        // The destination moved into the moving subtree meanwhile: the move would now close a loop.
        val q = e.ready(b, a)
        assertEquals(MoveCheck.Allowed, runBlocking { e.operations.moveDeck(a, b1) })
        before = e.snapshot()
        assertEquals(MoveOutcome.Stale(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE)), e.move(q))
        e.assertUnchangedSince(before, "a move that would close a loop")
        // The destination was deleted meanwhile.
        val c = e.deck("C")
        val r = e.ready(c, b1)
        e.deleteSubtree(b)
        assertEquals(MoveOutcome.Stale(MovePlan.Refused(MoveCheck.Reason.UNKNOWN_PARENT)), e.move(r))
        assertNull(e.parentOf(c))
    }

    /** Two previewed moves racing to put A under B and B under A: the write lock serialises them; one is stale. */
    @Test
    fun concurrentPreviewedMovesNeverCreateALoop() = env { e ->
        repeat(20) { round ->
            val a = e.deck("A$round")
            val b = e.deck("B$round")
            val pa = e.ready(a, b)
            val pb = e.ready(b, a)
            val results = runBlocking {
                listOf(async(Dispatchers.IO) { e.operations.move(pa) }, async(Dispatchers.IO) { e.operations.move(pb) }).awaitAll()
            }
            assertEquals("round $round: $results", 1, results.count { it == MoveOutcome.Moved })
        }
        assertTrue(e.forest().isWellFormed)
        assertTrue(e.orphanNames().isEmpty())
    }

    /** No depth limit, and nothing recursive: a 400-level chain moves, promotes and is deleted keeping its descendants. */
    @Test
    fun deepHierarchiesMoveAndAreRestructuredAtAnyDepth() = env { e ->
        val depth = 400
        val ids = ArrayList<Long>()
        for (i in 0 until depth) ids += e.deck("D$i", ids.lastOrNull())
        e.fill(ids.last(), due = 1, new = 1, learned = 0)
        val target = e.deck("Target")
        // Move the deepest half under another top-level deck, then into the deepest deck that remains, then promote it.
        val p = e.ready(ids[200], target)
        assertEquals(200, p.subtreeDeckIds.size)
        assertEquals(2, p.cardCount)
        assertEquals(MoveOutcome.Moved, e.move(p))
        assertEquals(MoveOutcome.Moved, e.move(e.ready(ids[200], ids[199])))
        assertEquals(MovePlan.Refused(MoveCheck.Reason.INTO_OWN_SUBTREE), e.plan(ids[0], ids.last()))
        assertEquals(MoveOutcome.Moved, e.move(e.ready(ids[300], null)))
        assertEquals(299, e.forest().depthOf(ids[299]))
        assertEquals(0, e.forest().depthOf(ids[300]))
        assertEquals(99, e.forest().depthOf(ids.last()))
        // Delete a deck in the middle, keeping its descendants under its parent.
        val keep = runBlocking { e.operations.previewDeletionKeepingDescendants(ids[100], ChildDestination.DeletedDecksParent, DirectCards.NoneExpected) }
        assertEquals(DeletionOutcome.Done, runBlocking { e.operations.delete((keep as DeletionPlan.Ready).preview) })
        assertEquals(ids[99], e.parentOf(ids[101]))
        assertEquals(298, e.forest().depthOf(ids[299]))
        assertEquals(depth, e.allDecks().size) // 400 + Target - 1
        assertEquals(2, e.cardCount())
        assertTrue(e.forest().isWellFormed)
        assertTrue(e.orphanNames().isEmpty())
    }

    // ------------------------------------------------------------------------------- deletion choices (R3)

    @Test
    fun theSubDecksOfADeletedDeckCanGoToItsParentTheTopLevelOrAnotherDeckEachWhole() = env { e ->
        fun setUp(tag: String): List<Long> {
            val root = e.deck("${tag}Root")
            val doomed = e.deck("${tag}Doomed", root)
            val c1 = e.deck("${tag}C1", doomed)
            val c1a = e.deck("${tag}C1a", c1)
            val c2 = e.deck("${tag}C2", doomed)
            e.fill(c1a)
            e.fill(c2)
            return listOf(root, doomed, c1, c1a, c2)
        }
        fun keep(doomed: Long, to: ChildDestination) = runBlocking {
            val p = (e.operations.previewDeletionKeepingDescendants(doomed, to, DirectCards.NoneExpected) as DeletionPlan.Ready).preview
            assertEquals(to, p.childDestination)
            assertEquals(DeletionOutcome.Done, e.operations.delete(p))
        }
        val cards = e.cardCount()

        val (root1, doomed1, c1, c1a, c2) = setUp("P")
        keep(doomed1, ChildDestination.DeletedDecksParent)
        assertEquals(root1, e.parentOf(c1)); assertEquals(root1, e.parentOf(c2)); assertEquals(c1, e.parentOf(c1a))

        val (_, doomed2, d1, d1a, d2) = setUp("T")
        keep(doomed2, ChildDestination.TopLevel)
        assertNull(e.parentOf(d1)); assertNull(e.parentOf(d2)); assertEquals(d1, e.parentOf(d1a))

        val elsewhere = e.deck("Elsewhere")
        val (_, doomed3, f1, f1a, f2) = setUp("D")
        keep(doomed3, ChildDestination.Deck(elsewhere))
        assertEquals(elsewhere, e.parentOf(f1)); assertEquals(elsewhere, e.parentOf(f2)); assertEquals(f1, e.parentOf(f1a))

        assertEquals("every card of every kept sub-deck is kept", cards + 3 * 10, e.cardCount())
        assertTrue(e.orphanNames().isEmpty())
        assertTrue(e.forest().isWellFormed)
    }

    @Test
    fun invalidDestinationsForTheSubDecksAreRefusedAndNothingChanges() = env { e ->
        val root = e.deck("Root")
        val doomed = e.deck("Doomed", root)
        val child = e.deck("Child", doomed)
        val grandchild = e.deck("Grandchild", child)
        val other = e.deck("Other", pair = e.pair + 1)
        val before = e.snapshot()
        fun keep(to: ChildDestination) = runBlocking { e.operations.previewDeletionKeepingDescendants(doomed, to, DirectCards.NoneExpected) }
        for ((what, to) in listOf(
            "the deleted deck itself" to doomed,
            "inside the deleted subtree" to child,
            "deeper inside the deleted subtree" to grandchild,
            "another workspace" to other,
            "a missing deck" to 999_999L
        )) {
            val plan = keep(ChildDestination.Deck(to))
            assertTrue("$what: $plan", plan is DeletionPlan.Refused && plan.reason == DeletionPlan.Reason.INVALID_CHILD_DESTINATION)
        }
        e.assertUnchangedSince(before, "refused destinations")
    }

    @Test
    fun aDestinationForTheSubDecksThatChangedAfterThePreviewMakesItStale() = env { e ->
        val doomed = e.deck("Doomed")
        e.deck("Child", doomed)
        val target = e.deck("Target")
        val p = (runBlocking { e.operations.previewDeletionKeepingDescendants(doomed, ChildDestination.Deck(target), DirectCards.NoneExpected) } as DeletionPlan.Ready).preview
        e.deleteSubtree(target)
        val before = e.snapshot()
        val outcome = runBlocking { e.operations.delete(p) }
        assertEquals(DeletionOutcome.Stale(DeletionPlan.Refused(DeletionPlan.Reason.INVALID_CHILD_DESTINATION, listOf(target))), outcome)
        e.assertUnchangedSince(before, "a stale deletion")
    }
}
