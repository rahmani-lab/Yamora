package com.rahmanilab.yamora.hierarchy

import com.rahmanilab.yamora.data.repository.ChildDestination
import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.InvalidDeckParentException
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Hierarchy-aware deck operations at the repository level (B2.2c).** Whole-subtree deletion, deletion keeping the
 * descendants (children to the parent or the top level; own cards moved to a chosen deck or deleted on explicit
 * request), moves and creation — each atomic, revalidated against fresh rows inside its write transaction, and refused
 * when stored links (another workspace, part of a loop) would be left pointing at a deleted deck. Regression tests of
 * HD-04, HD-05, HD-06 and HD-07. In-memory databases only.
 */
@RunWith(AndroidJUnit4::class)
class DeckOperationsTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    private fun HierarchyTestEnv.snapshot() = DatabaseSnapshot.take(db.openHelper.readableDatabase)
    private fun HierarchyTestEnv.subtree(id: Long): DeletionPlan = runBlocking { operations.previewSubtreeDeletion(id) }
    private fun HierarchyTestEnv.keep(id: Long, cards: DirectCards): DeletionPlan = runBlocking { operations.previewDeletionKeepingDescendants(id, ChildDestination.DeletedDecksParent, cards) }
    private fun HierarchyTestEnv.run(p: DeletionPlan): DeletionOutcome = runBlocking { operations.delete(ready(p)) }
    private fun HierarchyTestEnv.run(p: DeckDeletionPreview): DeletionOutcome = runBlocking { operations.delete(p) }
    private fun ready(p: DeletionPlan) = (p as? DeletionPlan.Ready)?.preview ?: throw AssertionError("expected a plan, got $p")
    private fun HierarchyTestEnv.missingParents() = runBlocking { db.deckDao().countMissingParents() }
    private fun HierarchyTestEnv.parentOf(id: Long) = allDecks().single { it.id == id }.parentId
    private fun HierarchyTestEnv.forest() = DeckForest.build(allDecks().map { com.rahmanilab.yamora.domain.hierarchy.DeckRecord(it.id, it.parentId, it.languagePairId) })

    private fun HierarchyTestEnv.assertUnchangedSince(before: DatabaseSnapshot, what: String) {
        val after = snapshot()
        for (t in before.tables.keys + after.tables.keys) assertEquals("$what: $t", before.tables[t], after.tables[t])
    }

    // ---------------------------------------------------------------- regressions of the fixed defects

    /** HD-04 (fixed in B2.2c). Deleting a deck with its sub-decks removes the whole subtree, at any depth, and its cards. */
    @Test
    fun hd04_deletingADeckWithItsSubDecksRemovesTheWholeSubtree() = env { e ->
        val ids = e.chain(5)
        val p = ready(e.subtree(ids[0]))
        assertEquals(ids, p.deletedDecks.map { it.id })
        assertEquals(25, p.deletedCardIds.size)
        assertEquals(DeletionOutcome.Done, e.run(p))
        assertTrue(e.allDecks().isEmpty())
        assertEquals(0, e.cardCount())
        val rows = e.integrity().rows
        assertEquals("schedules go with their cards", 0, rows.getValue("card_schedule"))
        assertTrue(e.orphanNames().isEmpty())
    }

    /** HD-05 (fixed in B2.2c). No deck operation can leave sub-decks pointing at a missing parent any more. */
    @Test
    fun hd05_noDeletionLeavesOrphans() = env { e ->
        val ids = e.chain(5)
        assertEquals(DeletionOutcome.Done, e.run(e.subtree(ids[1])))
        assertEquals(setOf("L0"), e.deckNames())
        assertEquals(5, e.cardCount())
        assertTrue(e.orphanNames().isEmpty())

        val more = e.chain(4, prefix = "M")
        assertEquals(DeletionOutcome.Done, e.run(e.keep(more[1], DirectCards.Delete)))
        assertTrue(e.orphanNames().isEmpty())
        assertEquals(0, e.missingParents())
    }

    /** HD-06 (fixed in B2.2c). Deleting a deck but keeping its sub-decks re-attaches them to its parent, not the top. */
    @Test
    fun hd06_keepingTheSubDecksReattachesThemToTheDeletedDecksParent() = env { e ->
        val ids = e.chain(5)
        val p = ready(e.keep(ids[1], DirectCards.Delete))
        assertEquals(DeletionOutcome.Done, e.run(p))
        assertEquals(ids[0], e.parentOf(ids[2]))
        assertEquals("deeper levels untouched", ids[2], e.parentOf(ids[3]))
    }

    /** HD-07 (fixed in B2.2c). A new deck's parent must exist and be in the same workspace; nothing is created otherwise. */
    @Test
    fun hd07_createDeckRejectsInvalidParents() = env { e ->
        val root = e.deck("Root")
        val before = e.allDecks()
        assertThrows(InvalidDeckParentException::class.java) { e.deck("Dangling", parent = 999_999L) }
        assertThrows(InvalidDeckParentException::class.java) { e.deck("OtherWorkspace", parent = root, pair = e.pair + 1) }
        assertEquals(before, e.allDecks())
        val child = e.deck("Child", parent = root)
        assertEquals(root, e.parentOf(child))
    }

    // ---------------------------------------------------------------- keeping the descendants

    @Test
    fun descendantsAreKeptAtAnyDepthWithTheirCards() = env { e ->
        val ids = e.chain(12)
        val parentsBefore = e.allDecks().associate { it.id to it.parentId }
        val cardsBelow = runBlocking { e.db.cardDao().getAllCards() }.filter { it.deckId in ids.drop(4) }
        assertEquals(DeletionOutcome.Done, e.run(e.keep(ids[3], DirectCards.MoveTo(ids[2]))))
        assertEquals(ids[2], e.parentOf(ids[4]))
        for (k in 5 until 12) assertEquals(parentsBefore[ids[k]], e.parentOf(ids[k]))
        assertEquals(cardsBelow, runBlocking { e.db.cardDao().getAllCards() }.filter { it.deckId in ids.drop(4) })
    }

    @Test
    fun theChildrenOfATopLevelDeckBecomeTopLevel() = env { e ->
        val book = e.deck("Book")
        val a = e.deck("A", book)
        val b = e.deck("B", book)
        val below = e.deck("Below", a)
        assertEquals(DeletionOutcome.Done, e.run(e.keep(book, DirectCards.NoneExpected)))
        assertNull(e.parentOf(a))
        assertNull(e.parentOf(b))
        assertEquals(a, e.parentOf(below))
    }

    @Test
    fun movedOwnCardsKeepTheirIdentityScheduleHistoryTagsAndLinks() = env { e ->
        val book = e.deck("Book")
        val lesson = e.deck("Lesson", book)
        val sub = e.deck("Sub", lesson)
        val own = e.fill(lesson, due = 1, new = 1, learned = 1)
        val other = e.fill(sub, due = 1, new = 0, learned = 0)
        runBlocking {
            val tag = e.db.tagDao().insertTag(TagEntity(name = "kept"))
            own.forEach { e.db.tagDao().insertCrossRef(CardTagCrossRef(cardId = it, tagId = tag)) }
            own.forEach { e.db.reviewLogDao().insert(ReviewLogEntity(cardId = it, rating = 3, reviewedAt = e.now, previousIntervalDays = 1, nextIntervalDays = 3)) }
            e.db.cardLinkDao().insertAll(listOf(CardLinkCrossRef(cardId = own[0], linkedCardId = other[0])))
        }
        fun state() = runBlocking {
            listOf(
                e.db.cardDao().getAllCards().filter { it.id in own }.map { it.copy(deckId = 0) },
                e.db.cardScheduleDao().getAll().filter { it.cardId in own },
                e.db.reviewLogDao().getAll().filter { it.cardId in own },
                e.db.tagDao().getAllCrossRefs().filter { it.cardId in own },
                e.db.cardLinkDao().getAll()
            )
        }
        val before = state()
        val p = ready(e.keep(lesson, DirectCards.MoveTo(book)))
        assertEquals(own.sorted(), p.movedCardIds)
        assertEquals(DeletionOutcome.Done, e.run(p))
        assertEquals(before, state())
        assertTrue(runBlocking { e.db.cardDao().getAllCards() }.filter { it.id in own }.all { it.deckId == book })
        assertEquals(book, e.parentOf(sub))
    }

    @Test
    fun explicitlyDeletedOwnCardsTakeTheirHistoryWithThemAndNothingElse() = env { e ->
        val book = e.deck("Book")
        val lesson = e.deck("Lesson", book)
        val sub = e.deck("Sub", lesson)
        val own = e.fill(lesson)
        val kept = e.fill(sub)
        val p = ready(e.keep(lesson, DirectCards.Delete))
        assertEquals(own.sorted(), p.deletedCardIds)
        assertEquals(DeletionOutcome.Done, e.run(p))
        val cards = runBlocking { e.db.cardDao().getAllCards() }.map { it.id }.toSet()
        assertTrue(own.none { it in cards })
        assertTrue(kept.all { it in cards })
        assertTrue(runBlocking { e.db.cardScheduleDao().getAll() }.none { it.cardId in own })
    }

    @Test
    fun ownCardsWithoutAChoiceAndInvalidDestinationsAreRefusedAndNothingChanges() = env { e ->
        val book = e.deck("Book")
        val lesson = e.deck("Lesson", book)
        e.fill(lesson)
        val elsewhere = e.deck("Elsewhere", pair = e.pair + 1)
        val before = e.snapshot()
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.DIRECT_CARDS_NEED_A_CHOICE), e.keep(lesson, DirectCards.NoneExpected))
        for (to in listOf(lesson, elsewhere, 999_999L)) {
            assertEquals("destination $to", DeletionPlan.Refused(DeletionPlan.Reason.INVALID_DESTINATION, listOf(to)), e.keep(lesson, DirectCards.MoveTo(to)))
        }
        e.assertUnchangedSince(before, "refused previews")
    }

    // ---------------------------------------------------------------- atomicity and stale confirmations

    /** A failure part-way (injected by a trigger on the last statement) rolls back the moves and re-parenting too. */
    @Test
    fun aFailurePartWayRollsEverythingBack() = env { e ->
        val book = e.deck("Book")
        val lesson = e.deck("Lesson", book)
        val sub = e.deck("Sub", lesson)
        e.fill(lesson)
        e.fill(sub)
        val keep = ready(e.keep(lesson, DirectCards.MoveTo(book)))
        val all = ready(e.subtree(book))
        val sql = e.db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER injected_failure BEFORE DELETE ON decks WHEN old.id IN ($lesson, $book) BEGIN SELECT RAISE(ABORT, 'injected failure'); END")
        try {
            val before = e.snapshot()
            assertThrows(SQLiteException::class.java) { e.run(keep) }
            e.assertUnchangedSince(before, "keep descendants: cards not moved, children not re-attached")
            assertThrows(SQLiteException::class.java) { e.run(all) }
            e.assertUnchangedSince(before, "subtree: the sub-decks deleted first are back")
        } finally {
            sql.execSQL("DROP TRIGGER injected_failure")
        }
        assertEquals("the same previews still run once the failure is gone", DeletionOutcome.Done, e.run(keep))
    }

    /** Another card in place of one previewed — the same count — makes the confirmation stale: nothing is deleted. */
    @Test
    fun aReplacedCardWithTheSameCountMakesTheConfirmationStale() = env { e ->
        val ids = e.chain(3)
        val p = ready(e.subtree(ids[0]))
        runBlocking {
            val dao = e.db.cardDao()
            val victim = dao.getAllCards().first { it.deckId == ids[2] }
            dao.deleteById(victim.id)
            dao.insert(CardEntity(deckId = ids[2], word = "replacement", meaning = "m", createdAt = e.now, updatedAt = e.now))
        }
        assertEquals(p.deletedCardIds.size, ready(e.subtree(ids[0])).deletedCardIds.size)
        val before = e.snapshot()
        val outcome = e.run(p)
        assertTrue(outcome is DeletionOutcome.Stale)
        e.assertUnchangedSince(before, "stale confirmation")
    }

    /** A sub-deck moved within the subtree — the same decks and counts, another relationship — makes it stale too. */
    @Test
    fun aChangedRelationshipWithTheSameCountsMakesTheConfirmationStale() = env { e ->
        val top = e.deck("Top")
        val a = e.deck("A", top)
        val b = e.deck("B", top)
        val c = e.deck("C", b)
        val p = ready(e.subtree(top))
        assertEquals(MoveCheck.Allowed, runBlocking { e.operations.moveDeck(c, a) })
        assertEquals(p.deletedDecks.map { it.id }.toSet(), ready(e.subtree(top)).deletedDecks.map { it.id }.toSet())
        val before = e.snapshot()
        assertTrue(e.run(p) is DeletionOutcome.Stale)
        e.assertUnchangedSince(before, "stale confirmation")

        val k = ready(e.keep(top, DirectCards.NoneExpected))
        e.deck("Late child", top)
        assertTrue("a child added after the preview", e.run(k) is DeletionOutcome.Stale)
    }

    // ---------------------------------------------------------------- malformed v9 data

    @Test
    fun theStoredV9DataFollowsTheSafetyRule() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase)
        val workspace2 = { runBlocking { e.db.deckDao().getAll().filter { it.languagePairId == 2L } to e.db.cardDao().getAllCards().filter { it.deckId in setOf(25L, 30L) } } }
        val ws2Before = workspace2()
        val missingBefore = e.missingParents()
        val before = e.snapshot()

        assertEquals("deck 25 (workspace 2) points at 1", DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(25L)), e.subtree(1))
        assertEquals("22 points at 23: part of a loop", DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(22L)), e.subtree(23))
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.PART_OF_A_LOOP, listOf(22L, 23L)), e.keep(23, DirectCards.Delete))
        assertEquals(DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, listOf(25L)), e.keep(1, DirectCards.Delete))
        e.assertUnchangedSince(before, "refusals change nothing")

        assertEquals("the whole loop", DeletionOutcome.Done, e.run(e.subtree(22)))
        assertEquals("a missing parent", DeletionOutcome.Done, e.run(e.subtree(20)))
        assertEquals("a self-parent", DeletionOutcome.Done, e.run(e.subtree(21)))
        assertEquals("unrelated malformed data never blocks a safe deletion", DeletionOutcome.Done, e.run(e.subtree(10)))
        assertEquals(setOf(1L, 2L, 3L, 4L, 5L, 6L, 25L, 26L, 30L), e.allDecks().map { it.id }.toSet())
        assertEquals("another workspace's data is never touched", ws2Before, workspace2())
        assertTrue("no deck points at a deck deleted here", e.missingParents() <= missingBefore)
    }

    // ---------------------------------------------------------------- moves

    @Test
    fun movesAreValidatedAgainstTheStoredLinks() = env { e ->
        val top = e.deck("Top")
        val mid = e.deck("Mid", top)
        val leaf = e.deck("Leaf", mid)
        val other = e.deck("Other", pair = e.pair + 1)
        fun move(id: Long, to: Long?) = runBlocking { e.operations.moveDeck(id, to) }
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), move(top, leaf))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.ONTO_ITSELF), move(top, top))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE), move(top, other))
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_PARENT), move(top, 999_999L))
        assertEquals(MoveCheck.Unchanged, move(mid, top))
        assertEquals(MoveCheck.Allowed, move(leaf, top))
        assertEquals(top, e.parentOf(leaf))
        assertEquals(MoveCheck.Allowed, move(mid, null))
        assertNull(e.parentOf(mid))
    }

    /** Two moves racing to put A under B and B under A: the write lock serialises them, so the second is rejected. */
    @Test
    fun concurrentMovesNeverCreateALoop() = env { e ->
        repeat(25) { round ->
            val a = e.deck("A$round")
            val b = e.deck("B$round")
            val results = runBlocking {
                listOf(
                    async(Dispatchers.IO) { e.operations.moveDeck(a, b) },
                    async(Dispatchers.IO) { e.operations.moveDeck(b, a) }
                ).awaitAll()
            }
            assertEquals("round $round: $results", 1, results.count { it == MoveCheck.Allowed })
            assertTrue("round $round: $results", results.contains(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE)))
        }
        assertTrue(e.forest().isWellFormed)
    }

    /** A rename keeps the stored place in the hierarchy: a deck moves only through the validated move. */
    @Test
    fun aRenameNeverChangesTheHierarchy() = env { e ->
        val top = e.deck("Top")
        val child = e.deck("Child", top)
        runBlocking { e.decks.updateDeck(e.deckEntity(child).copy(name = "Renamed", parentId = 999_999L, languagePairId = e.pair + 1)) }
        val stored = e.deckEntity(child)
        assertEquals("Renamed", stored.name)
        assertEquals(top, stored.parentId)
        assertEquals(e.pair, stored.languagePairId)
    }
}
