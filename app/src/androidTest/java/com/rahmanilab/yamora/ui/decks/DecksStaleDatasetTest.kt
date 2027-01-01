package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.testsupport.message
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * B2.4d: after a **Restore** or its **Undo** replaces the data with decks that reuse the same ids, the Decks list, its
 * focused views and its search never open a deck from what they still show of the replaced data.
 *
 * The realistic case: the Decks screen stays in the back stack while the user restores in Settings, long enough for
 * its data to stop being observed. On return it shows the state it kept (the replaced data) until the restored data
 * is read. Here that read is held back deterministically by a transaction that keeps the in-memory database's only
 * connection. Meanwhile nothing kept may be opened; afterwards the restored decks open.
 *
 * B2.4e adds the focused routes end to end (§10 criterion 5): after an Undo, after a recovery restore, and after
 * process death following a restore, each reusing the deck's id and creation time.
 *
 * The real restore and recovery-backup (Undo) paths; in-memory database, isolated preferences, a recovery folder of
 * the test's own.
 */
@RunWith(AndroidJUnit4::class)
class DecksStaleDatasetTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val ws = 7L

    private class Rig(val env: HierarchyTestEnv, dir: File) {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-stale-dataset-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs -> HierarchyTestEnv(prefs.repository).use { Rig(it, dir).block() } }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** One workspace; deck 10 holds the leaf deck 11, with the same ids and creation times in every dataset. */
    private fun dataset(name: String): String {
        val decks = listOf(
            DeckEntity(id = 10, name = "$name book", description = "", createdAt = 1000, languagePairId = ws, parentId = null),
            DeckEntity(id = 11, name = "$name lesson", description = "", createdAt = 1001, languagePairId = ws, parentId = 10)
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

    private fun DecksUiState.names(): List<String> = (this as? DecksUiState.Ready)?.rows?.map { it.name }.orEmpty()

    // ---- DIAGNOSTIC (verify/m3a-stale-diag, never merged): what the state is around the final check.
    private fun DecksViewModel.peek(name: String): String = runCatching {
        val v = DecksViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)
        ((v as? kotlinx.coroutines.flow.StateFlow<*>)?.value ?: v).toString()
    }.getOrElse { "?" }

    private fun d(s: DecksUiState): String = when (s) {
        is DecksUiState.Ready -> "Ready(epoch=${s.epoch} dataset=${s.dataset} names=${s.names()} search=" +
            (s.search?.let { "q='${it.query}' pending=${it.pending} ds=${it.dataset} rows=${it.rows.map { r -> r.deckId }}" } ?: "null") + ")"
        else -> s.javaClass.simpleName
    }

    @Test
    fun afterARestoreTheReplacedDecksNeverOpen() = rig {
        restore("A")
        staleWindow(from = "A", to = "B") { repo.restoreBackupJson(dataset("B"), SafetyBackup.CREATE) }
    }

    @Test
    fun afterAnUndoTheReplacedDecksNeverOpen() = rig {
        restore("A")
        val restored = restore("B", SafetyBackup.CREATE) // its recovery backup holds dataset A
        staleWindow(from = "B", to = "A") { recovery.restore(restored.recoveryBackup!!, SafetyBackup.CREATE) } // Undo
    }

    // ------------------------------------------------- B2.4e: focused routes (§10 criterion 5, end to end)

    /**
     * A focused view of deck 10 is open in the current dataset; [replace] gives deck 10 (same id, same creation time) to
     * another dataset. The view is rejected, and nothing of it opens. Returns [replace]'s result.
     */
    private fun Rig.focusedRouteAcross(replace: suspend () -> ImportResult): ImportResult = runBlocking {
        val vm = env.decksViewModel(focus = env.focusRoute(10))
        try {
            withTimeout(30_000) {
                val shown = vm.state.first { it !is DecksUiState.Loading }
                assertEquals(10L, (shown as DecksUiState.Ready).focus?.header?.deckId)
                val createdAt = env.deckEntity(10).createdAt
                val replaced = replace()
                assertTrue(replaced.message, replaced.success)
                assertEquals("the new data reuses the id and the creation time", createdAt, env.deckEntity(10).createdAt)
                assertEquals(DecksUiState.Rejected, vm.state.first { it is DecksUiState.Rejected })
                assertFalse(vm.canOpenDeck())
                replaced
            }
        } finally {
            vm.stopAndWait()
        }
    }

    @Test
    fun aFocusedRouteIsRejectedAfterAnUndoAndAfterARecoveryRestore() = rig {
        restore("A")
        val restored = restore("B", SafetyBackup.CREATE) // its recovery backup holds dataset A
        val undo = focusedRouteAcross { recovery.restore(restored.recoveryBackup!!, SafetyBackup.CREATE) } // Undo: A
        // A recovery restore of the backup the Undo made (dataset B), from the Recovery backups screen.
        focusedRouteAcross { recovery.restore(undo.recoveryBackup!!, SafetyBackup.SKIP) }
    }

    /**
     * Process death: the focused view's route is kept in the saved Decks tab while the user restores in Settings; the
     * process is then killed, and the reopened app recreates the view from the saved route. Its dataset was replaced
     * meanwhile (the same deck id and creation time), so the recreated view is rejected and never shows the new deck.
     */
    @Test
    fun aRouteRecreatedAfterProcessDeathIsRejectedWhenARestoreReplacedItsData() = rig {
        restore("A")
        val saved = env.focusRoute(10)
        runBlocking {
            val before = env.decksViewModel(focus = saved)
            try {
                withTimeout(30_000) { assertTrue(before.state.first { it !is DecksUiState.Loading } is DecksUiState.Ready) }
            } finally {
                before.stopAndWait() // the process dies with the route saved
            }
        }
        restore("B", SafetyBackup.CREATE)
        runBlocking {
            val recreated = env.decksViewModel(focus = saved)
            try {
                withTimeout(30_000) {
                    assertEquals(DecksUiState.Rejected, recreated.state.first { it !is DecksUiState.Loading })
                    assertFalse(recreated.canOpenDeck())
                }
            } finally {
                recreated.stopAndWait()
            }
        }
    }

    /**
     * Shows dataset [from] on the list (deck 10 expanded, so its leaf 11 shows too), leaves the screen until its data is
     * no longer observed, runs [replace] (to dataset [to], the same ids), and returns to the screen while the restored
     * data cannot be read yet.
     */
    private fun Rig.staleWindow(from: String, to: String, replace: suspend () -> ImportResult) = runBlocking {
        val vm = env.decksViewModel(searchDebounceMillis = 0)
        try {
            withTimeout(60_000) {
                // On screen: dataset [from]; its decks open.
                var shown = launch(Dispatchers.Default) { vm.state.collect {} }
                vm.state.first { it.names() == listOf("$from book") }
                vm.toggleExpanded(10)
                vm.state.first { it.names() == listOf("$from book", "$from lesson") }
                assertTrue(vm.canOpenDeck())

                // The user leaves for Settings: the screen stops observing (every stage stops after 5 s).
                shown.cancel()
                delay(16_000)
                val replaced = replace()
                assertTrue(replaced.message, replaced.success)

                // Back on the Decks screen before the restored data could be read.
                val held = CountDownLatch(1)
                val release = CountDownLatch(1)
                val holder = thread(name = "db-holder") {
                    env.db.runInTransaction {
                        held.countDown()
                        release.await()
                    }
                }
                try {
                    assertTrue(held.await(10, TimeUnit.SECONDS))
                    shown = launch(Dispatchers.Default) { vm.state.collect {} }
                    vm.openSearch()
                    vm.setSearchQuery("book")
                    delay(1_500)
                    val during = vm.state.value
                    // The window is real: the replaced data's rows are still what the screen shows ...
                    assertTrue(during.names().toString(), during.names().isNotEmpty() && during.names().all { it.startsWith("$from ") })
                    // ... but none of them opens (cards, focused view, Study, breadcrumb, Up), nor does any result.
                    assertFalse("a deck of the replaced data must not open", vm.canOpenDeck(during))
                    assertNull((during as DecksUiState.Ready).search)
                    assertFalse(vm.canOpenSearchResult(during, 10))
                    assertFalse(vm.canOpenSearchResult(during, 11))
                } finally {
                    release.countDown()
                    holder.join(10_000)
                }
                val t0 = SystemClock.elapsedRealtimeNanos()
                fun ms() = "%.2f".format((SystemClock.elapsedRealtimeNanos() - t0) / 1e6)
                val timeline = java.util.Collections.synchronizedList(mutableListOf<String>())
                fun note(what: String) { timeline += "${ms()} $what | _search=${vm.peek("_search")} settled=${vm.peek("settledNow")}" }
                val recorder = launch(Dispatchers.Default) {
                    vm.state.collect { s -> note("emit ${d(s)} openDeck=${vm.canOpenDeck(s)} open10=${vm.canOpenSearchResult(s, 10)}") }
                }

                // The restored data is read: its decks show and open.
                val after = vm.state.first { it.names() == listOf("$to book") }
                note("after: ${d(after)}")
                assertTrue(vm.canOpenDeck(after))
                vm.openSearch()
                note("openSearch called")
                vm.setSearchQuery("book")
                note("setSearchQuery called")
                var shownWithResults: DecksUiState? = null
                val results = vm.state.mapNotNull { st -> (st as? DecksUiState.Ready)?.search?.also { shownWithResults = st } }
                    .first { it.query == "book" && !it.pending && it.rows.isNotEmpty() }
                note("results: ${d(shownWithResults!!)} open10(shown)=${vm.canOpenSearchResult(shownWithResults!!, 10)}")
                assertEquals(listOf("$to book"), results.rows.map { it.row.name })
                assertEquals(listOf(10L), results.rows.map { it.deckId })
                val immediate = vm.state.value
                val immediateOk = vm.canOpenSearchResult(immediate, 10)
                note("check: ${d(immediate)} open10=$immediateOk same=${immediate === shownWithResults}")
                // Then, for 3 s: is the current state ever one whose result 10 would not open?
                val bad = mutableListOf<String>()
                val end = SystemClock.elapsedRealtime() + 3_000
                var polls = 0
                while (SystemClock.elapsedRealtime() < end) {
                    val now = vm.state.value
                    polls++
                    if (!vm.canOpenSearchResult(now, 10) && bad.size < 20) bad += "${ms()} ${d(now)} | _search=${vm.peek("_search")} settled=${vm.peek("settledNow")}"
                    Thread.sleep(0, 200_000)
                }
                recorder.cancel()
                val summary = "STALE-DIAG ${if (immediateOk && bad.isEmpty()) "OK" else "BAD"} immediateOk=$immediateOk badPolls=${bad.size} polls=$polls"
                Log.i("StaleDiag", summary)
                if (!immediateOk || bad.isNotEmpty()) {
                    timeline.forEach { Log.i("StaleDiag", "T $it") }
                    bad.forEach { Log.i("StaleDiag", "B $it") }
                }
                assertTrue("$summary\nbad: ${bad.take(5)}\ntimeline: ${timeline.takeLast(25)}", immediateOk && bad.isEmpty())
                shown.cancel()
            }
        } finally {
            vm.stopAndWait()
        }
    }
}
