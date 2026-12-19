package com.rahmanilab.yamora.ui.decks

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.preferences.DeckExpansionSession
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4c: a focused deck view's route (`B2.4C_PLAN.md` §1.5, decision P-3), from the real [DecksViewModel] over an
 * in-memory database and **isolated** settings.
 *
 * A route carries its deck, workspace and dataset epoch. It is valid only while the epoch is the current one with no
 * restore pending, the workspace is the active one, and the deck is a deck of that workspace. Otherwise the screen
 * publishes [DecksUiState.Rejected] — before showing anything, or as soon as the route stops being valid — and stays
 * rejected. A deck id (with its creation time) that a restore brings back is a different dataset's deck: rejected.
 *
 * Also: the expanded decks are **one** shared set per workspace (P-2), and a focused deck's Study covers its whole
 * subtree.
 */
@RunWith(AndroidJUnit4::class)
class DeckFocusRouteTest {

    private fun rig(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    /** Runs [block] with a focused view's ViewModel for [route], stopped afterwards. */
    private fun HierarchyTestEnv.focused(
        route: DecksViewModel.DeckFocusRoute,
        session: DeckExpansionSession? = null,
        block: suspend (DecksViewModel) -> Unit
    ) = runBlocking {
        val vm = decksViewModel(route, session)
        try {
            withTimeout(15_000) { block(vm) }
        } finally {
            vm.flushPendingExpansion()
            vm.stopAndWait()
        }
    }

    private suspend fun DecksViewModel.ready(until: (DecksUiState.Ready) -> Boolean = { true }): DecksUiState.Ready =
        state.first { it is DecksUiState.Ready && until(it) } as DecksUiState.Ready

    /** The first state that is not Loading. */
    private suspend fun DecksViewModel.settled(): DecksUiState = state.first { it !is DecksUiState.Loading }

    private suspend fun DecksViewModel.rejected() {
        state.first { it is DecksUiState.Rejected }
    }

    /** After a moment of further changes the route is still rejected (final, §6.3). */
    private suspend fun DecksViewModel.staysRejected() {
        delay(600)
        assertEquals(DecksUiState.Rejected, state.first())
    }

    // ------------------------------------------------------------------------------------------------ valid route

    @Test
    fun aValidRouteShowsTheDeckItsPathAndItsSubDecks() = rig { e ->
        val ids = e.chain(4) // L0 › L1 › L2 › L3
        e.focused(e.focusRoute(ids[1])) { vm ->
            val s = vm.ready()
            val f = s.focus!!
            assertEquals(ids[1], f.header.deckId)
            assertEquals(listOf("L0", "L1"), f.path.map { it.name })
            assertEquals(ids[0], f.parentId)
            assertEquals(listOf("L2"), s.rows.map { it.name })
            // The header counts the whole subtree: L1, L2 and L3 (5 cards each, 2 due and 2 new each).
            assertEquals(15, f.header.subtree.total)
            assertEquals(5, f.header.direct.total)
        }
    }

    @Test
    fun aTopLevelDeckGoesUpToTheList() = rig { e ->
        val ids = e.chain(2)
        e.focused(e.focusRoute(ids[0])) { vm ->
            val f = vm.ready().focus!!
            assertEquals(null, f.parentId)
            assertEquals(listOf(ids[0]), f.path.map { it.deckId })
        }
    }

    @Test
    fun aFocusedDecksStudyCoversItsWholeSubtree() = rig { e ->
        val ids = e.chain(5)
        for (id in ids) {
            e.focused(e.focusRoute(id)) { vm ->
                val h = vm.ready().focus!!.header
                // What Study starts: the explicit deck queue of the subtree (B2.2b), unchanged in B2.4c.
                val (due, new) = e.queue(id)
                assertEquals(h.subtree.dueCount, due)
                assertEquals(h.subtree.newCount, new)
                assertEquals(e.queueCardIds(id).size, due + new)
            }
        }
    }

    // ------------------------------------------------------------------------------------- rejected before showing

    @Test
    fun anUnknownDeckIsRejected() = rig { e ->
        e.chain(2)
        e.focused(e.focusRoute(9_999_999L)) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
    }

    @Test
    fun anotherWorkspacesDeckIsRejected() = rig { e ->
        e.chain(2)
        val elsewhere = e.deck("Elsewhere", pair = e.pair + 1)
        e.focused(e.focusRoute(elsewhere)) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
    }

    @Test
    fun aRouteOfAnotherDatasetEpochIsRejected() = rig { e ->
        val ids = e.chain(2)
        val route = e.focusRoute(ids[0])
        e.focused(route.copy(epoch = route.epoch + 1)) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
        e.focused(route.copy(workspaceId = route.workspaceId + 1)) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
    }

    @Test
    fun aRouteOpenedWhileARestoreIsPendingIsRejected() = rig { e ->
        val ids = e.chain(2)
        runBlocking { e.settings.beginFullRestore() }
        // Even with the new epoch: nothing is shown until the restore has settled.
        e.focused(e.focusRoute(ids[0])) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
    }

    // ----------------------------------------------------------------------------- rejected while shown, and final

    @Test
    fun aDeletedDeckIsRejectedWhileShown() = rig { e ->
        val ids = e.chain(3)
        e.focused(e.focusRoute(ids[1])) { vm ->
            vm.ready()
            e.deleteSubtree(ids[1])
            vm.rejected()
            e.deck("Afterwards") // later data changes do not bring the route back
            vm.staysRejected()
        }
    }

    @Test
    fun aWorkspaceSwitchRejectsTheRouteAndSwitchingBackDoesNotRestoreIt() = rig { e ->
        val ids = e.chain(2)
        e.focused(e.focusRoute(ids[0])) { vm ->
            vm.ready()
            e.settings.setActivePairId(e.pair + 1)
            vm.rejected()
            e.settings.setActivePairId(e.pair)
            vm.staysRejected()
        }
    }

    @Test
    fun aRestoreRejectsTheRouteEvenWhenTheSameDeckIdComesBack() = rig { e ->
        val ids = e.chain(2)
        val before = e.deckEntity(ids[0])
        val route = e.focusRoute(ids[0])
        e.focused(route) { vm ->
            vm.ready()
            e.settings.beginFullRestore()
            vm.rejected()
            // The restore commits; the restored data has a deck with the same id and creation time, under another name.
            e.settings.completeFullRestore(e.pair)
            e.decks.updateDeck(before.copy(name = "Another dataset's deck"))
            assertEquals(before.createdAt, e.deckEntity(ids[0]).createdAt)
            vm.staysRejected()
        }
        // The old route stays invalid after the restore …
        e.focused(route) { vm -> assertEquals(DecksUiState.Rejected, vm.settled()) }
        // … while a route opened now, in the restored dataset, is valid.
        e.focused(e.focusRoute(ids[0])) { vm -> assertEquals("Another dataset's deck", vm.ready().focus!!.header.name) }
    }

    @Test
    fun anAbortedRestoreStillRejectsTheRoute() = rig { e ->
        val ids = e.chain(2)
        e.focused(e.focusRoute(ids[0])) { vm ->
            vm.ready()
            e.settings.beginFullRestore()
            vm.rejected()
            e.settings.abortFullRestore() // the epoch advanced and never goes back
            vm.staysRejected()
        }
    }

    // ------------------------------------------------------------------------------- shared expansion state (P-2)

    @Test
    fun theListAndAFocusedViewShareOneExpansionStateAndNeitherOverwritesTheOther() = rig { e ->
        val ids = e.chain(6)
        val session = e.expansionSession()
        runBlocking {
            val list = e.decksViewModel(session = session)
            try {
                withTimeout(15_000) {
                    list.ready()
                    e.focused(e.focusRoute(ids[1]), session) { focus ->
                        focus.ready()
                        // Both toggles land at once: neither screen's copy has seen the other's change yet.
                        focus.toggleExpanded(ids[2])
                        list.toggleExpanded(ids[0])
                        val both = setOf(ids[0], ids[2])
                        assertEquals(both, focus.ready { it.expanded == both }.expanded)
                        assertEquals(both, list.ready { it.expanded == both }.expanded)
                        // The focused view shows the shared state for its subtree: L2 and L3 under L1.
                        assertEquals(listOf("L2", "L3"), focus.ready { it.rows.size == 2 }.rows.map { it.name })
                        // Collapsing in the list collapses in the focused view.
                        list.toggleExpanded(ids[2])
                        assertEquals(setOf(ids[0]), focus.ready { it.expanded == setOf(ids[0]) }.expanded)
                    }
                    list.flushPendingExpansion()
                    assertEquals(listOf(ids[0]), e.settings.deckExpansion(e.pair).first().ids)
                }
            } finally {
                list.stopAndWait()
            }
        }
    }

    @Test
    fun aSharedChangeOfAnEarlierDatasetIsNeverShownOrWritten() = rig { e ->
        val ids = e.chain(3)
        val session = e.expansionSession()
        val old = runBlocking { e.settings.currentDatasetEpoch() }
        runBlocking {
            e.settings.beginFullRestore()
            e.settings.completeFullRestore(e.pair)
            // A change prepared for the replaced dataset (e.g. by a screen that had not seen the restore yet).
            session.set(e.pair, old, setOf(ids[0], ids[1]))
            session.flush()
            assertEquals(emptyList<Long>(), session.observe(e.pair).first().ids)
            assertEquals(emptyList<Long>(), e.settings.deckExpansion(e.pair).first().ids)
        }
    }
}
