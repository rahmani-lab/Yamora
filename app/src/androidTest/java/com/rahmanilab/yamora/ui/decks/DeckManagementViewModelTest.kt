package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.testsupport.message
import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Creating and moving decks from the Decks screen (B2.5a, B2.5b)**, through the real [DecksViewModel]: sub-decks at
 * any depth, under leaves and parents alike; Move to… with its searchable picker of valid destinations only (never the
 * deck itself, its subtree, its current parent or another workspace) and its preview; promotion to the top level; the
 * sibling-name warning (decision 1.7); the list, focused views, breadcrumbs and search following every change; and no
 * confirmation prepared before a **Restore** or its **Undo** ever changing the restored data, whose decks reuse the
 * same ids. In-memory databases, isolated preferences.
 */
@RunWith(AndroidJUnit4::class)
class DeckManagementViewModelTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun env(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ctx).use { s ->
            HierarchyTestEnv(s.repository).use { e ->
                try {
                    block(e)
                } finally {
                    cancelViewModels()
                }
            }
        }

    private val models = ArrayList<DecksViewModel>()

    /** A view model whose screen is shown (its state collected, as the screen does), with its first state ready. */
    private fun HierarchyTestEnv.vm(focus: DecksViewModel.DeckFocusRoute? = null): DecksViewModel {
        val vm = decksViewModel(focus).also { models += it }
        vm.viewModelScope.launch { vm.state.collect {} }
        runBlocking { withTimeout(10_000) { vm.state.first { it is DecksUiState.Ready && vm.canOpenDeck(it) } } }
        return vm
    }

    @After
    fun cancelViewModels() {
        models.forEach { it.stopAndWait() }
        models.clear()
    }

    private fun DecksViewModel.ready(until: (DecksUiState.Ready) -> Boolean): DecksUiState.Ready = runBlocking {
        withTimeout(10_000) { state.filterIsInstance<DecksUiState.Ready>().first(until) }
    }

    private fun DecksViewModel.pickerFor(open: DecksViewModel.() -> Unit): DeckPickerUi {
        open()
        return runBlocking { withTimeout(10_000) { picker.first { it != null } } }!!
    }

    private fun DecksViewModel.moveDialog(): DeckMoveUi = runBlocking { withTimeout(10_000) { move.first { it != null } } }!!

    /** Runs [act] and returns the next message, resolved (subscribed first: messages are not replayed). */
    private fun DecksViewModel.messageAfter(act: DecksViewModel.() -> Unit): String = runBlocking {
        val told = async(start = CoroutineStart.UNDISPATCHED) { messages.first() }
        act()
        withTimeout(10_000) { told.await() }.resolve(ctx)
    }

    private fun HierarchyTestEnv.parentOf(id: Long) = allDecks().single { it.id == id }.parentId
    private fun HierarchyTestEnv.idOf(name: String) = allDecks().single { it.name == name }.id
    private fun HierarchyTestEnv.awaitParent(id: Long, parent: Long?) = runBlocking {
        withTimeout(10_000) { while (allDecks().singleOrNull { it.id == id }?.parentId != parent) delay(20) }
    }

    // ---------------------------------------------------------------------------------------- creation (R1)

    @Test
    fun subDecksAreCreatedAtAnyDepthUnderLeavesAndParentsAndTheirParentIsExpanded() = env { e ->
        val ids = e.chain(6) // L5 is a leaf beyond the inline indentation limit
        val vm = e.vm()
        vm.createDeck("Deepest", "", parentId = ids[5])
        runBlocking { withTimeout(10_000) { while (e.deckNames().none { it == "Deepest" }) delay(20) } }
        val deepest = e.idOf("Deepest")
        assertEquals(ids[5], e.parentOf(deepest))
        // The new sub-deck's parent and every deck above it are expanded, so it can be seen where it went.
        vm.ready { s -> ids.all { it in s.expanded } }
        vm.createDeck("Another", "", parentId = ids[2]) // a deck that already has sub-decks
        runBlocking { withTimeout(10_000) { while (e.deckNames().none { it == "Another" }) delay(20) } }
        assertEquals(ids[2], e.parentOf(e.idOf("Another")))
        // Depth 6 under L0: reachable through the focused views (§5.3), with the whole path as breadcrumb.
        val focus = e.vm(focus = e.focusRoute(ids[5]))
        val shown = focus.ready { s -> s.rows.any { it.deckId == deepest } }
        assertEquals((0..5).map { "L$it" }, shown.focus!!.path.map { it.name })
        assertTrue(e.orphanNames().isEmpty())
    }

    @Test
    fun aSubDeckWhoseParentVanishedIsNotCreated() = env { e ->
        val parent = e.deck("Parent")
        val vm = e.vm()
        e.deleteSubtree(parent)
        val told = vm.messageAfter { createDeck("Orphan", "", parentId = parent) }
        assertEquals(ctx.getString(R.string.deck_operation_changed), told)
        assertFalse("Orphan" in e.deckNames())
    }

    // ------------------------------------------------------------------------------------------ moves (R2)

    @Test
    fun movingADeckOffersOnlyValidDestinationsAndCarriesItsSubtree() = env { e ->
        val a = e.deck("A")
        val a1 = e.deck("A1", a)
        val a1x = e.deck("A1x", a1)
        val b = e.deck("B")
        val b1 = e.deck("B1", b)
        val foreign = e.deck("Foreign", pair = e.pair + 1)
        e.fill(a1x)
        val vm = e.vm()
        val picker = vm.pickerFor { requestMove(a1) }
        assertEquals(PickerPurpose.MOVE, picker.purpose)
        assertEquals("A1", picker.deckName)
        assertEquals(a, picker.currentParentId)
        assertTrue("a sub-deck can be promoted", picker.allowTopLevel)
        assertEquals(
            "not itself, its subtree, its current parent or another workspace",
            setOf(b, b1), picker.shown("").toSet()
        )
        assertFalse(foreign in picker.shown("foreign"))
        assertEquals(listOf(b1), picker.shown("b1"))
        assertEquals(listOf("A"), picker.index.fullPath(a))

        vm.pick(DeckPick.Deck(b1))
        val m = vm.moveDialog()
        assertEquals(listOf("B", "B1"), m.destination)
        assertEquals(listOf(a1, a1x), m.preview.subtreeDeckIds)
        assertEquals(5, m.preview.cardCount)
        assertFalse(m.nameTaken)
        val told = vm.messageAfter { confirmMove(m) }
        assertEquals(ctx.getString(R.string.deck_moved, "A1"), told)
        e.awaitParent(a1, b1)
        assertEquals(a1, e.parentOf(a1x))
        // The list follows: B1 is expanded to show the moved deck, and A no longer has sub-decks.
        val s = vm.ready { st -> b1 in st.expanded && st.rows.any { it.deckId == a1 } }
        assertFalse(s.rows.single { it.deckId == a }.hasChildren)
        assertEquals(2, s.rows.single { it.deckId == a1 }.level)
    }

    @Test
    fun aSubDeckIsPromotedToTheTopLevelAndATopLevelDeckIsNotOfferedTheTopLevel() = env { e ->
        val a = e.deck("A")
        val a1 = e.deck("A1", a)
        val vm = e.vm()
        val top = vm.pickerFor { requestMove(a) }
        assertFalse("already top-level", top.allowTopLevel)
        vm.dismissPicker()
        vm.pickerFor { requestMove(a1) }
        vm.pick(DeckPick.TopLevel)
        val m = vm.moveDialog()
        assertNull("to the top level", m.destination)
        vm.confirmMove(m)
        e.awaitParent(a1, null)
        vm.ready { s -> s.rows.any { it.deckId == a1 && it.level == 0 } }
    }

    @Test
    fun aSameNamedSiblingIsAWarningOnlyAndNamesAreComparedAsSearchDoes() = env { e ->
        val a = e.deck("A")
        e.deck("Unit 1", a)
        e.deck("كتاب")
        val other = e.deck("unit 1") // the same name, other case
        val vm = e.vm()
        runBlocking {
            assertTrue(vm.siblingNameTaken(a, " UNIT 1 "))
            assertFalse(vm.siblingNameTaken(a, "Unit 2"))
            assertTrue("Arabic and Persian kaf and yeh are one letter", vm.siblingNameTaken(null, "کتاب"))
            assertFalse("a deck is not its own sibling when renamed", vm.siblingNameTaken(null, "unit 1", ignoreDeckId = other))
        }
        vm.pickerFor { requestMove(other) }
        vm.pick(DeckPick.Deck(a))
        val m = vm.moveDialog()
        assertTrue(m.nameTaken)
        vm.confirmMove(m) // both are kept: nothing is renamed or merged
        e.awaitParent(other, a)
        assertEquals(listOf("Unit 1", "unit 1"), e.allDecks().filter { it.parentId == a }.map { it.name }.sorted())
    }

    @Test
    fun aMoveMadeStaleByAChangeMovesNothing() = env { e ->
        val a = e.deck("A")
        val b = e.deck("B")
        val vm = e.vm()
        vm.pickerFor { requestMove(a) }
        vm.pick(DeckPick.Deck(b))
        val m = vm.moveDialog()
        e.deck("Added meanwhile", a) // the subtree that would move changed
        val told = vm.messageAfter { confirmMove(m) }
        assertEquals(ctx.getString(R.string.deck_operation_changed), told)
        assertNull(e.parentOf(a))
        // Moving B into A's subtree meanwhile: the picker's choice would now close a loop.
        vm.pickerFor { requestMove(a) }
        vm.pick(DeckPick.Deck(b))
        val again = vm.moveDialog()
        runBlocking { e.operations.moveDeck(b, e.idOf("Added meanwhile")) }
        assertEquals(ctx.getString(R.string.deck_operation_changed), vm.messageAfter { confirmMove(again) })
        assertNull(e.parentOf(a))
    }

    @Test
    fun aFocusedViewFollowsAMoveOfItsDeckWithItsBreadcrumbAndSearchFollowsToo() = env { e ->
        val a = e.deck("A")
        val a1 = e.deck("A1", a)
        e.deck("A1 child", a1)
        val b = e.deck("B")
        val list = e.vm()
        val focus = e.vm(focus = e.focusRoute(a1))
        assertEquals(listOf("A", "A1"), focus.ready { true }.focus!!.path.map { it.name })
        list.pickerFor { requestMove(a1) }
        list.pick(DeckPick.Deck(b))
        list.confirmMove(list.moveDialog())
        e.awaitParent(a1, b)
        val moved = focus.ready { s -> s.focus?.path?.map { it.name } == listOf("B", "A1") }
        assertEquals(b, moved.focus!!.parentId)
        // Search shows the new path.
        list.openSearch()
        list.setSearchQuery("A1 child")
        val found = list.ready { s -> s.search?.rows?.any { it.deckId == e.idOf("A1 child") } == true }
        assertEquals(listOf("B", "A1"), found.search!!.rows.single().path)
    }

    @Test
    fun actionsOnAnotherWorkspacesDecksDoNothing() = env { e ->
        val here = e.deck("Here")
        val vm = e.vm()
        val elsewhere = e.pair + 1
        val there = e.deck("There", pair = elsewhere)
        runBlocking { e.settings.setActivePairId(elsewhere) }
        vm.ready { it.workspaceId == elsewhere }
        // The deck of the previous workspace is no longer shown: none of its management actions opens anything.
        vm.requestMove(here)
        vm.requestDelete(here)
        runBlocking { delay(300) }
        assertNull(vm.picker.value)
        assertNull(vm.deletion.value)
        // In this workspace, the picker offers only this workspace's decks.
        e.deck("There too", pair = elsewhere)
        vm.ready { s -> s.rows.size == 2 }
        assertEquals(setOf(e.idOf("There too")), vm.pickerFor { requestMove(there) }.shown("").toSet())
    }

    // ------------------------------------------------- stale-state protection after Restore and Undo (B2.4c/d)

    private val ws = 7L

    private class Rig(val env: HierarchyTestEnv, dir: File) {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-deck-management-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use {
                    try {
                        Rig(it, dir).block()
                    } finally {
                        cancelViewModels()
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Deck 10 holds deck 11, which holds deck 12, and deck 13 stands alone — the same ids and creation times in every dataset. */
    private fun dataset(name: String): String {
        val decks = listOf(
            DeckEntity(id = 10, name = "$name book", description = "", createdAt = 1000, languagePairId = ws, parentId = null),
            DeckEntity(id = 11, name = "$name lesson", description = "", createdAt = 1001, languagePairId = ws, parentId = 10),
            DeckEntity(id = 12, name = "$name part", description = "", createdAt = 1002, languagePairId = ws, parentId = 11),
            DeckEntity(id = 13, name = "$name other", description = "", createdAt = 1003, languagePairId = ws, parentId = null)
        )
        val cards = decks.map { CardEntity(id = it.id * 10, deckId = it.id, word = "$name ${it.id}", meaning = "m", createdAt = 5, updatedAt = 6) }
        val data = BackupData(
            version = 3,
            languagePairs = listOf(LanguagePairEntity(id = ws, sourceCode = "fa", targetCode = "en", createdAt = 1, name = name)),
            decks = decks,
            cards = cards,
            schedules = cards.map { CardScheduleEntity(cardId = it.id, state = "NEW", dueAt = 0) }
        )
        return FullBackupJson.encodeToString(BackupData.serializer(), data)
    }

    private fun Rig.restore(name: String, safety: SafetyBackup = SafetyBackup.SKIP): ImportResult =
        runBlocking { repo.restoreBackupJson(dataset(name), safety) }.also { assertTrue(it.message, it.success) }

    private fun Rig.structure(): List<Triple<Long, String, Long?>> = env.allDecks().map { Triple(it.id, it.name, it.parentId) }.sortedBy { it.first }

    /**
     * A move and two deletions are prepared on dataset [from] and confirmed after [replace] gave the same deck ids to
     * another dataset: none of them changes it.
     */
    private fun Rig.preparedConfirmationsAcross(from: String, replace: suspend () -> ImportResult) {
        val vm = env.vm()
        vm.ready { s -> s.rows.any { it.name == "$from book" } }
        vm.pickerFor { requestMove(11) }
        vm.pick(DeckPick.Deck(13))
        val move = vm.moveDialog()
        vm.dismissMove()
        vm.requestDelete(10)
        // (requestDelete opens the dialog asynchronously: wait for it, then choose.)
        runBlocking { withTimeout(10_000) { vm.deletion.first { it is DeckDeletionUi.Choose } } }
        vm.chooseChildren(ChildChoice.DeleteAll)
        val deleteAll = runBlocking {
            withTimeout(10_000) { vm.deletion.first { (it as? DeckDeletionUi.Choose)?.choices?.preview != null } }
        }.let { (it as DeckDeletionUi.Choose).choices.preview!! }
        vm.dismissDeletion()
        val leaf = runBlocking { withTimeout(10_000) { vm.run { requestDelete(12); deletion.first { it is DeckDeletionUi.ConfirmDeck } } } } as DeckDeletionUi.ConfirmDeck
        vm.dismissDeletion()

        val replaced = runBlocking { replace() }
        assertTrue(replaced.message, replaced.success)
        val after = structure()
        assertTrue("the new data reuses the ids", after.map { it.first }.containsAll(listOf(10L, 11L, 12L, 13L)))
        vm.confirmMove(move)
        vm.confirmDeletion(deleteAll)
        vm.confirmDeletion(leaf.preview)
        runBlocking { delay(500) }
        assertEquals("nothing prepared before the replacement changed the new data", after, structure())
        assertEquals(4, env.cardCount())
        // Nothing of the replaced state can start a new action either: it is never taken for the current one.
        val shown = vm.state.value
        assertFalse(vm.canOpenDeck(shown) && (shown as? DecksUiState.Ready)?.rows?.any { r -> r.name == "$from book" } == true)
    }

    @Test
    fun confirmationsPreparedBeforeARestoreNeverChangeTheRestoredData() = rig {
        restore("A")
        preparedConfirmationsAcross(from = "A") { repo.restoreBackupJson(dataset("B"), SafetyBackup.CREATE) }
        assertEquals(listOf("B book", "B lesson", "B part", "B other"), structure().map { it.second })
    }

    @Test
    fun confirmationsPreparedBeforeAnUndoNeverChangeTheRestoredData() = rig {
        restore("A")
        val restored = restore("B", SafetyBackup.CREATE) // its recovery backup holds dataset A
        preparedConfirmationsAcross(from = "B") { recovery.restore(restored.recoveryBackup!!, SafetyBackup.CREATE) } // Undo
        assertEquals(listOf("A book", "A lesson", "A part", "A other"), structure().map { it.second })
    }

    @Test
    fun afterARestoreANewScreenManagesTheRestoredDecks() = rig {
        restore("A")
        restore("B")
        val vm = env.vm()
        vm.ready { s -> s.rows.any { it.name == "B book" } }
        vm.pickerFor { requestMove(11) }
        vm.pick(DeckPick.TopLevel)
        vm.confirmMove(vm.moveDialog())
        env.awaitParent(11, null)
        assertEquals(11L, structure().single { it.second == "B part" }.third)
        assertNotNull(structure().single { it.first == 11L })
    }
}
