package com.rahmanilab.yamora.ui.decks

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import com.rahmanilab.yamora.util.DateUtils
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4b: the recursive Decks screen's state, from the real [DecksViewModel] over an in-memory database and **isolated**
 * settings (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §9, §10):
 * * inline reachability **up to the indentation limit** (complete deep reachability is B2.4c's, §5.3);
 * * rows show the raw subtree counts, which the explicit deck queue confirms;
 * * the overview's today figures equal the global session (`buildQueue(null)`), with exclusions and the daily limit;
 * * expansion is remembered per workspace across a restart and never applied across a dataset replacement;
 * * the B2.2c deletion safeguards are reached from the new rows unchanged.
 *
 * Each `fill` adds 2 due, 2 new and 1 learned card: 5 cards, 3 of them learned (the due ones are reviewed cards).
 */
@RunWith(AndroidJUnit4::class)
class DecksScreenStateTest {

    private fun rig(block: (HierarchyTestEnv, IsolatedSettings) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use { block(it, s) } }

    private val DecksUiState.Ready.names: List<String> get() = rows.map { it.name }
    private fun DecksUiState.Ready.row(name: String): DeckRowUi = rows.single { it.name == name }

    /** What "Start review" (the global session) builds now: (due, new) after the daily cap. */
    private fun HierarchyTestEnv.session(): TodayReview = runBlocking {
        val q = review.buildQueue(null, includeNew = true, respectDailyLimit = true)
        TodayReview(q.dueCount, q.newCount)
    }

    /** The overview once its today figures are known and equal [expected] (they follow the data asynchronously). */
    private fun HierarchyTestEnv.overviewWhen(expected: TodayReview): DecksOverviewUi =
        decksScreenState(until = { it.overview.today == expected }).overview

    // --------------------------------------------------------------------------------------------- reachability

    @Test
    fun everyLevelExpandsInlineWithTheIndentationCappedAndTheLevelShown() = rig { e, _ ->
        e.chain(8)

        val collapsed = e.decksScreenState()
        assertEquals(listOf("L0"), collapsed.names)
        assertEquals(RowLead.EXPAND, collapsed.row("L0").lead)

        // M2 (row 16), normal font: all eight levels inline; indentation 0–3, then capped; L4–L7 show their level.
        val normal = e.decksScreenAllExpanded()
        assertEquals((0..7).map { "L$it" }, normal.names)
        assertEquals(List(7) { RowLead.COLLAPSE } + RowLead.NONE, normal.rows.map { it.lead })
        assertEquals(listOf(0, 1, 2, 3, 3, 3, 3, 3), normal.rows.map { it.indent })
        assertEquals(listOf("L4", "L5", "L6", "L7"), normal.rows.filter { it.showsDepthMarker }.map { it.name })
        assertEquals((1..8).toList(), normal.rows.map { it.absoluteLevel })
        assertTrue(normal.rows.all { it.groupId == normal.rows[0].deckId })

        // ≥ 130 %: the same rows, one indentation step; L2–L7 show their level.
        val large = e.decksScreenAllExpanded(FontClass.LARGE)
        assertEquals((0..7).map { "L$it" }, large.names)
        assertEquals(listOf(0, 1, 1, 1, 1, 1, 1, 1), large.rows.map { it.indent })
        assertEquals((2..7).map { "L$it" }, large.rows.filter { it.showsDepthMarker }.map { it.name })
        // The hierarchy itself is not limited: every deck is still in the overview.
        assertEquals(8, large.overview.deckCount)
        assertEquals(1, large.overview.topLevelCount)
    }

    @Test
    fun aDeepImportIsReachableInline() = rig { e, _ ->
        // HD-11's shape: a five-level chain. B2.2 showed two levels, B2.4b four; M2 shows all five inline.
        e.chain(5, prefix = "B")
        assertEquals(listOf("B0", "B1", "B2", "B3", "B4"), e.decksScreenAllExpanded().names)
        assertEquals(RowLead.NONE, e.decksScreenAllExpanded().row("B4").lead)
    }

    // ------------------------------------------------------------------------------------------------- raw counts

    @Test
    fun rowsShowRawSubtreeCountsAndTheDirectCardsOfMixedDecks() = rig { e, _ ->
        val book = e.deck("Book"); e.fill(book)
        val unit = e.deck("Unit", book); e.fill(unit)
        val vocab = e.deck("Vocab", unit); e.fill(vocab)
        val grammar = e.deck("Grammar", book); e.fill(grammar)
        val empty = e.deck("Empty")

        val s = e.decksScreenAllExpanded()
        assertEquals(listOf("Empty", "Book", "Grammar", "Unit", "Vocab"), s.names) // newest first (O-6)
        assertEquals(DeckCounts(total = 20, newCount = 8, dueCount = 8, learnedCount = 12), s.row("Book").subtree)
        assertEquals(DeckCounts(total = 10, newCount = 4, dueCount = 4, learnedCount = 6), s.row("Unit").subtree)
        assertEquals(DeckCounts(total = 5, newCount = 2, dueCount = 2, learnedCount = 3), s.row("Book").direct)
        assertTrue(s.row("Book").isMixed)
        assertEquals(2, s.row("Book").childCount)
        assertFalse(s.row("Vocab").isMixed)
        assertTrue(s.row("Empty").isEmpty)

        // The explicit deck queue (exclusions ignored, no daily cap) covers exactly what each row shows.
        for (id in listOf(book, unit, vocab, grammar, empty)) {
            val row = s.rows.single { it.deckId == id }
            assertEquals(row.name, row.subtree.dueCount to row.subtree.newCount, e.queue(id))
        }
        // Study is offered where the queue would not be empty, and not for an empty deck.
        assertTrue(studyAvailable(s.row("Book"), s.remainingNewToday))
        assertFalse(studyAvailable(s.row("Empty"), s.remainingNewToday))
    }

    // ------------------------------------------------------------------------------------------------- overview

    @Test
    fun theOverviewEqualsTheGlobalSessionWithExclusionsAndTheDailyLimit() = rig { e, _ ->
        val book = e.deck("Book"); e.fill(book)
        val unit = e.deck("Unit", book); e.fill(unit)
        val other = e.deck("Other"); e.fill(other, due = 3, new = 4, learned = 0)

        // No exclusions.
        assertEquals(TodayReview(7, 8), e.session())
        // The rows' raw subtree counts, for comparison once the daily limit is reached (§10 criterion 1).
        val rawRows = e.decksScreenState().rows.associate { it.name to it.subtree }
        val all = e.overviewWhen(e.session())
        assertEquals(3, all.deckCount)
        assertEquals(2, all.topLevelCount)
        assertEquals(17, all.cards)
        assertEquals(9, all.learned)
        assertEquals(0, all.decksNotInDailyReview)

        // A partly excluded subtree: the overview leaves out exactly Unit's own cards; raw totals are unchanged.
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(unit), included = false) }
        assertEquals(TodayReview(5, 6), e.session())
        val partly = e.overviewWhen(e.session())
        assertEquals(1, partly.decksNotInDailyReview)
        assertEquals(17, partly.cards)

        // A fully excluded subtree.
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(book, unit), included = false) }
        assertEquals(TodayReview(3, 4), e.session())
        assertEquals(2, e.overviewWhen(e.session()).decksNotInDailyReview)

        // The remaining daily allowance caps new cards; reached, it leaves only due cards.
        runBlocking { e.settings.setDailyNewLimit(5) }
        runBlocking { e.settings.recordNewCardsStudied(3, DateUtils.todayEpochDay()) }
        assertEquals(TodayReview(3, 2), e.session())
        assertEquals(5, e.overviewWhen(e.session()).dailyNewLimit)
        runBlocking { e.settings.recordNewCardsStudied(2, DateUtils.todayEpochDay()) }
        assertEquals(TodayReview(3, 0), e.session())
        val reached = e.decksScreenState(until = { it.overview.today == TodayReview(3, 0) })
        assertEquals(0, reached.remainingNewToday)
        // B2.4e (§10 criterion 1): the daily limit changes no raw figure: the rows' subtree counts and the overview's
        // decks, cards and learned cards are those of before.
        assertEquals(rawRows, reached.rows.associate { it.name to it.subtree })
        assertEquals(listOf(3, 2, 17, 9), reached.overview.let { listOf(it.deckCount, it.topLevelCount, it.cards, it.learned) })
        // With the allowance used up, Study is still offered for a deck with due cards, not for one with only new cards.
        val onlyNew = e.deck("Only new"); e.fill(onlyNew, due = 0, new = 3, learned = 0)
        val withOnlyNew = e.decksScreenState(until = { s -> s.rows.any { it.name == "Only new" } && s.remainingNewToday == 0 })
        assertFalse(studyAvailable(withOnlyNew.row("Only new"), withOnlyNew.remainingNewToday))
        assertTrue(studyAvailable(withOnlyNew.row("Other"), withOnlyNew.remainingNewToday))
    }

    @Test
    fun theOverviewFollowsAWorkspaceSwitch() = rig { e, _ ->
        e.chain(2)
        val second = e.pair + 1
        val other = e.deck("Other", pair = second); e.fill(other, due = 3, new = 1)
        assertEquals(listOf("L0"), e.decksScreenState().names)

        runBlocking { e.settings.setActivePairId(second) }
        assertEquals(TodayReview(3, 1), e.session())
        val s = e.decksScreenState(until = { it.workspaceId == second && it.overview.today == TodayReview(3, 1) })
        assertEquals(listOf("Other"), s.names)
        assertEquals(1, s.overview.deckCount)
    }

    // ------------------------------------------------------------------------------------- eligibility indicators

    @Test
    fun indicatorsFollowTheStoredPerDeckExclusionsAndNoRawCountChanges() = rig { e, _ ->
        val parent = e.deck("Parent"); e.fill(parent)
        val child = e.deck("Child", parent); e.fill(child)
        val grandchild = e.deck("Grandchild", child); e.fill(grandchild)
        val before = e.decksScreenAllExpanded()
        assertTrue(before.rows.all { it.mark == EligibilityMark.NONE })

        // Excluding the middle deck: it is "not in daily review"; its included parent is "partly"; the deck below it is
        // included (exclusion is per deck, not inherited: B2.4 unchanged) and shows nothing.
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(child), included = false) }
        val after = e.decksScreenState(act = { expandAll() }, until = { s -> s.rows.any { it.mark != EligibilityMark.NONE } && s.rows.none { it.lead == RowLead.EXPAND } })
        assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, after.row("Parent").mark)
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, after.row("Child").mark)
        assertEquals(EligibilityMark.NONE, after.row("Grandchild").mark)

        // Raw counts and learned figures are unchanged by the exclusion (StudyExclusionInvarianceTest, extended).
        assertEquals(before.rows.map { it.name to it.subtree }, after.rows.map { it.name to it.subtree })
        assertEquals(before.rows.map { it.name to it.direct }, after.rows.map { it.name to it.direct })
        assertEquals(before.overview.copy(today = null, decksNotInDailyReview = 0), after.overview.copy(today = null, decksNotInDailyReview = 0))
        // Studying the excluded deck itself still offers its whole subtree.
        assertEquals(4 to 4, e.queue(child))
    }

    // ------------------------------------------------------------------------------------------------- expansion

    @Test
    fun expansionIsRememberedAcrossARestartAndNotAcrossADatasetReplacement() = rig { e, s ->
        val book = e.deck("Book")
        e.deck("Lesson", book)
        e.decksScreenAllExpanded()

        // A ViewModel over a settings repository reopened on the same stored preferences (a restarted process: only
        // what was persisted is shared) shows the deck expanded.
        val reopened = s.reopened()
        val vm = DecksViewModel(
            e.decks, reopened, e.bundle, e.operations, LanguagePairRepository(e.db, reopened), DailyReviewEligibility(e.db, reopened)
        )
        try {
            val again = runBlocking { withTimeout(10_000) { vm.state.filterIsInstance<DecksUiState.Ready>().first { it.expanded.isNotEmpty() } } }
            assertEquals(setOf(book), again.expanded)
            assertEquals(listOf("Book", "Lesson"), again.names)
        } finally {
            vm.stopAndWait()
        }

        // A dataset replacement starts (the epoch advances with the restore marker): the expansion is not applied.
        runBlocking { e.settings.beginFullRestore() }
        val during = e.decksScreenState(until = { it.expanded.isEmpty() })
        assertEquals(listOf("Book"), during.names)
        runBlocking { e.settings.completeFullRestore(e.pair) }
        assertTrue(e.decksScreenState().expanded.isEmpty())
    }

    @Test
    fun aToggleIsWrittenForTheEpochItWasMadeIn() = rig { e, _ ->
        val book = e.deck("Book")
        e.deck("Lesson", book)
        val vm = e.decksViewModel()
        try {
            runBlocking {
                withTimeout(10_000) {
                    vm.state.filterIsInstance<DecksUiState.Ready>().first()
                    vm.toggleExpanded(book)
                    vm.state.filterIsInstance<DecksUiState.Ready>().first { book in it.expanded }
                    // A restore begins before the debounced write runs: the write is dropped, never applied.
                    e.settings.beginFullRestore()
                    assertFalse(vm.flushPendingExpansion())
                    e.settings.completeFullRestore(e.pair)
                    assertTrue(e.settings.deckExpansion(e.pair).first().ids.isEmpty())
                }
            }
        } finally {
            vm.stopAndWait()
        }
    }

    // -------------------------------------------------------------------------------------------------- deletion

    @Test
    fun theDeletionDialogsAreReachedFromTheRowsAtEveryLevel() = rig { e, _ ->
        val book = e.deck("Book")
        val unit = e.deck("Unit", book)
        e.deck("Vocab", unit)
        val leaf = e.deck("Leaf"); e.fill(leaf)
        val vm = e.decksViewModel()
        try {
            runBlocking {
                // Shown, as the screen shows it: the management actions act on what is on screen (B2.5b).
                vm.viewModelScope.launch { vm.state.collect {} }
                withTimeout(10_000) { vm.state.first { it is DecksUiState.Ready && vm.canOpenDeck(it) } }
            }
            fun dialog(id: Long): DeckDeletionUi = runBlocking {
                vm.requestDelete(id)
                withTimeout(10_000) { vm.deletion.first { it != null } }!!.also { vm.dismissDeletion() }
            }
            // A sub-deck with sub-decks of its own: the R3 choices, nothing chosen (B2.5b).
            val sub = (dialog(unit) as DeckDeletionUi.Choose).choices
            assertEquals("Book", sub.parentName)
            assertEquals(1, sub.subDeckCount)
            assertNull(sub.children)
            // A top-level deck with a deeper subtree: the same choices, every count shown.
            val top = (dialog(book) as DeckDeletionUi.Choose).choices
            assertNull(top.parentName)
            assertEquals(2, top.subDeckCount)
            assertTrue(top.deleteAllAvailable && top.keepAvailable)
            // A deck without sub-decks: its precise preview, as before.
            assertEquals(5, (dialog(leaf) as DeckDeletionUi.ConfirmDeck).preview.deletedCardIds.size)
        } finally {
            vm.stopAndWait()
        }
    }
}
