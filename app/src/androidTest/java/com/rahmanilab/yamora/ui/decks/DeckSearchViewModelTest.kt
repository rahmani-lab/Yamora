package com.rahmanilab.yamora.ui.decks

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4d: the Decks list's search mode, from the real [DecksViewModel] over an in-memory database and **isolated**
 * settings (`B2.4D_PLAN.md` §3, §6):
 * * every deck at every depth is found, whatever is expanded, with B2.4a's rule (own name + ancestors);
 * * paths and ordinals tell identical names apart; result figures are the list's;
 * * more than 200 matches are all reachable through "Show more";
 * * search closes on a workspace switch and on a dataset replacement, and a saved search is only restored for its own
 *   workspace and dataset;
 * * outdated results are dropped while typing, and results of a replaced dataset are never shown or opened.
 */
@RunWith(AndroidJUnit4::class)
class DeckSearchViewModelTest {

    private fun rig(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    private fun HierarchyTestEnv.searching(
        savedState: SavedStateHandle? = null,
        debounce: Long = 0L,
        block: suspend (DecksViewModel) -> Unit
    ) = runBlocking {
        val vm = decksViewModel(savedState = savedState, searchDebounceMillis = debounce)
        try {
            withTimeout(20_000) {
                vm.state.first { it is DecksUiState.Ready }
                block(vm)
            }
        } finally {
            vm.stopAndWait()
        }
    }

    private suspend fun DecksViewModel.results(until: (DeckSearchUi) -> Boolean = { !it.pending }): DeckSearchUi =
        state.mapNotNull { (it as? DecksUiState.Ready)?.search }.first { until(it) }

    private suspend fun DecksViewModel.search(query: String): DeckSearchUi {
        openSearch()
        setSearchQuery(query)
        return results { it.query == query && !it.pending }
    }

    private fun DeckSearchUi.names() = rows.map { it.row.name }

    // ---------------------------------------------------------------------------------------------------- matching

    @Test
    fun everyDeckAtEveryDepthIsFoundWithNothingExpanded() = rig { e ->
        e.chain(9) // L0 › … › L8, all collapsed
        e.searching { vm ->
            val r = vm.search("l8")
            assertEquals(listOf("L8"), r.names())
            assertEquals(1, r.count)
            val row = r.rows.single()
            assertEquals(listOf("L0", "L6", "L7"), row.path) // first › … › grandparent › parent
            assertTrue(row.pathElided)
            assertEquals(8, row.row.level)
            assertEquals(9, vm.search("l").count) // every level
            assertEquals(listOf("L0", "L1", "L2", "L3", "L4", "L5", "L6", "L7"), vm.searchFullPath(row.deckId).dropLast(1))
        }
    }

    @Test
    fun multiTermQueriesMatchThePathAndIdenticalNamesAreToldApart() = rig { e ->
        val book = e.deck("Go for it") // no digit: "1" must come from "Unit 1"
        val unit1 = e.deck("Unit 1", book)
        val vocab1 = e.deck("Vocabulary", unit1)
        val unit2 = e.deck("Unit 2", book)
        val vocab2 = e.deck("Vocabulary", unit2)
        val ielts = e.deck("IELTS")
        val dupA = e.deck("Vocabulary", ielts)
        val dupB = e.deck("Vocabulary", ielts)
        e.searching { vm ->
            // "unit 1 vocab": only the Vocabulary under Unit 1 (B2.4a's rule: every word in its own name or an ancestor's).
            assertEquals(listOf(vocab1), vm.search("unit 1 vocab").rows.map { it.deckId })

            val all = vm.search("vocabulary")
            assertEquals(setOf(vocab1, vocab2, dupA, dupB), all.rows.map { it.deckId }.toSet())
            fun row(id: Long) = all.rows.single { it.deckId == id }
            // Different parents: the paths differ.
            assertEquals(listOf("Go for it", "Unit 1"), row(vocab1).path)
            assertEquals(listOf("Go for it", "Unit 2"), row(vocab2).path)
            assertNull(row(vocab1).ordinal)
            // Identical siblings: identical paths, told apart by the ordinal, (createdAt, id) order.
            assertEquals(row(dupA).path, row(dupB).path)
            assertEquals(1 to 2, row(dupA).ordinal!!.let { it.position to it.of })
            assertEquals(2 to 2, row(dupB).ordinal!!.let { it.position to it.of })
            // The highlights cover the matched name.
            assertEquals(listOf(0..9), row(vocab1).highlights)
        }
    }

    @Test
    fun persianAndArabicLetterFormsMatchAlike() = rig { e ->
        val book = e.deck("كتاب فارسي")       // Arabic kaf and yeh
        val words = e.deck("واژه‌های پایه", book) // zero-width non-joiner
        e.searching { vm ->
            assertEquals(listOf(book), vm.search("کتاب فارسی").rows.map { it.deckId })
            assertEquals(listOf(words), vm.search("واژههای").rows.map { it.deckId })
            assertEquals(listOf(words), vm.search("فارسی پایه").rows.map { it.deckId }) // path match, Persian forms
        }
    }

    @Test
    fun resultFiguresAreTheListsAndExcludedOrEmptyDecksAreFound() = rig { e ->
        val top = e.deck("Biology"); e.fill(top)
        val cells = e.deck("Cells", top); e.fill(cells, due = 1, new = 3, learned = 2)
        val empty = e.deck("Empty biology")
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(cells), included = false) }
        e.searching { vm ->
            val list = vm.state.first { s -> s is DecksUiState.Ready && s.rows.any { it.deckId == top && it.mark == EligibilityMark.PARTLY_IN_DAILY_REVIEW } } as DecksUiState.Ready
            val r = vm.search("bio")
            assertEquals(setOf(top, empty), r.rows.map { it.deckId }.toSet())
            assertEquals(list.rows.single { it.deckId == top }.subtree, r.rows.single { it.deckId == top }.row.subtree)
            assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, r.rows.single { it.deckId == top }.row.mark)
            val c = vm.search("cells").rows.single()
            assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, c.row.mark)
            assertEquals(6, c.row.subtree.total)
            assertTrue(vm.search("empty").rows.single().row.isEmpty)
        }
    }

    @Test
    fun moreThan200MatchesAreAllReachableThroughShowMore() = rig { e ->
        val parent = e.deck("Lessons")
        val ids = (1..450).map { e.deck("Lesson %03d".format(it), parent) }
        e.searching { vm ->
            var r = vm.search("lesson ")
            assertEquals(451, r.count) // the 450 lessons and "Lessons"
            assertEquals(200, r.rows.size)
            assertTrue(r.hasMore)
            vm.showMoreResults()
            r = vm.results { it.rows.size == 400 }
            assertTrue(r.hasMore)
            vm.showMoreResults()
            r = vm.results { it.rows.size == 451 }
            assertFalse(r.hasMore)
            assertTrue(r.rows.map { it.deckId }.containsAll(ids))
            // A new query starts again at the first page.
            vm.setSearchQuery("lesson 4")
            assertEquals(127, vm.results { it.query == "lesson 4" && !it.pending }.count) // the lessons whose number has a 4
        }
    }

    // --------------------------------------------------------------------------------- staleness and isolation

    @Test
    fun outdatedResultsAreDroppedWhileTyping() = rig { e ->
        e.deck("Alpha"); e.deck("Alphabet"); e.deck("Beta")
        e.searching(debounce = 120) { vm ->
            vm.openSearch()
            for (q in listOf("a", "al", "alp", "alph", "alphab")) vm.setSearchQuery(q)
            val r = vm.results { it.query == "alphab" && !it.pending }
            assertEquals(listOf("Alphabet"), r.names())
            delay(400) // nothing older arrives afterwards
            assertEquals("alphab", (vm.state.value as DecksUiState.Ready).search!!.query)
        }
    }

    @Test
    fun aWorkspaceSwitchClosesSearchAndResultsNeverMixWorkspaces() = rig { e ->
        e.deck("Vocabulary A")
        val other = e.pair + 1
        e.deck("Vocabulary B", pair = other)
        e.searching { vm ->
            assertEquals(listOf("Vocabulary A"), vm.search("vocab").names())
            e.settings.setActivePairId(other)
            vm.state.first { it is DecksUiState.Ready && it.workspaceId == other }
            assertNull(vm.searchText.value)
            assertNull((vm.state.first { it is DecksUiState.Ready && it.workspaceId == other } as DecksUiState.Ready).search)
            assertEquals(listOf("Vocabulary B"), vm.search("vocab").names())
        }
    }

    @Test
    fun aDatasetReplacementClosesSearch() = rig { e ->
        e.deck("Vocabulary")
        e.searching { vm ->
            vm.search("vocab")
            e.settings.beginFullRestore()
            vm.state.first { vm.searchText.value == null }
            assertNull(vm.searchText.value)
            e.settings.completeFullRestore(e.pair)
            val s = vm.state.first { it is DecksUiState.Ready } as DecksUiState.Ready
            assertNull(s.search)
            assertEquals(listOf("Vocabulary"), vm.search("vocab").names()) // a new search works
        }
    }

    /**
     * Right after a restore (or its Undo) settles, the screen's snapshot can still be the replaced data's for a moment,
     * while the restored data may give the same deck ids to other decks. A search opened in that window must show
     * neither results nor anything to open until the restored data is read, and its results never open another deck.
     *
     * The window is held open deterministically: the "restored" data is written in a transaction that keeps the
     * in-memory database's only connection, so the snapshot of the new dataset cannot be read until it is released.
     */
    @Test
    fun staleResultsAfterADatasetReplacementAreNeitherShownNorOpenable() = rig { e ->
        val vocabulary = e.deck("Vocabulary")
        val grammar = e.deck("Grammar")
        e.searching { vm ->
            assertEquals(listOf(vocabulary), vm.search("vocab").rows.map { it.deckId })
            assertTrue(vm.canOpenSearchResult(vocabulary))

            // The replacement: in the restored data, the two ids name each other's deck.
            val inTransaction = CountDownLatch(1)
            val release = CountDownLatch(1)
            val writer = thread(name = "restore-writer") {
                e.db.runInTransaction {
                    e.db.openHelper.writableDatabase.execSQL(
                        "UPDATE decks SET name = CASE id WHEN $vocabulary THEN 'Grammar' ELSE 'Vocabulary' END " +
                            "WHERE id IN ($vocabulary, $grammar)"
                    )
                    inTransaction.countDown()
                    release.await()
                }
            }
            try {
                assertTrue(inTransaction.await(10, TimeUnit.SECONDS))
                e.settings.beginFullRestore()
                vm.state.first { vm.searchText.value == null } // the old search closes at once
                e.settings.completeFullRestore(e.pair)

                // The window: search reopened before the restored data could be read.
                vm.state.first { (it as? DecksUiState.Ready)?.epoch == e.settings.settledDatasetEpoch.first() }
                vm.openSearch()
                vm.setSearchQuery("vocab")
                delay(800) // well past the debounce and an index build
                val during = vm.state.value as DecksUiState.Ready
                assertEquals("vocab", vm.searchText.value)
                assertNull("results of the replaced data must not be shown", during.search)
                assertFalse("a result of the replaced data must not open", vm.canOpenSearchResult(vocabulary))
                assertFalse(vm.canOpenSearchResult(grammar))
            } finally {
                release.countDown()
                writer.join(10_000)
            }

            // The restored data is read: the result is the deck that is called "Vocabulary" now, and only it opens.
            val after = vm.results { it.query == "vocab" && !it.pending }
            assertEquals(listOf("Vocabulary"), after.names())
            assertEquals(listOf(grammar), after.rows.map { it.deckId })
            assertTrue(vm.canOpenSearchResult(grammar))
            assertFalse(vm.canOpenSearchResult(vocabulary))
        }
    }

    @Test
    fun aSavedSearchIsRestoredOnlyForItsWorkspaceAndDataset() = rig { e ->
        e.deck("Vocabulary")
        val saved = SavedStateHandle()
        e.searching(savedState = saved) { vm ->
            vm.search("vocab")
            vm.showMoreResults()
            delay(200) // the saved state is written on the main thread
        }
        assertEquals("vocab", saved.get<String>("decks.search.query"))
        // Process death, same dataset: the search comes back.
        e.searching(savedState = saved) { vm ->
            assertEquals("vocab", vm.searchText.value)
            assertEquals(listOf("Vocabulary"), vm.results { it.query == "vocab" && !it.pending }.names())
        }
        // A restore happened in between: the saved search is discarded.
        runBlocking { e.settings.beginFullRestore(); e.settings.completeFullRestore(e.pair) }
        e.searching(savedState = saved) { vm ->
            vm.state.first { vm.searchText.value == null }
            assertNull(vm.searchText.value)
        }
    }

    @Test
    fun aFocusedViewHasNoSearch() = rig { e ->
        val parent = e.deck("Parent"); e.deck("Child", parent)
        runBlocking {
            val vm = e.decksViewModel(focus = e.focusRoute(parent))
            try {
                withTimeout(10_000) { vm.state.first { it is DecksUiState.Ready } }
                vm.openSearch()
                assertNull(vm.searchText.value)
                assertNull((vm.state.value as DecksUiState.Ready).search)
            } finally {
                vm.stopAndWait()
            }
        }
    }
}
