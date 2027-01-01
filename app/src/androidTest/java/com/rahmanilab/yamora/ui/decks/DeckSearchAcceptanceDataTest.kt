package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.testsupport.message
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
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
import java.io.File
import java.util.UUID

/**
 * B2.4d physical-device acceptance: the package's synthetic backups (`assets/acceptance/b24d-accept*.json`, the same files
 * as in `yamora-b2.4d-acceptance.zip`) restored through the real restore path, then searched with the real
 * [DecksViewModel]. Every result list, path, ordinal, count and figure the checklist expects is asserted here; if this
 * test passes, the checklist's numbers are the app's.
 *
 * In-memory database, isolated settings, a recovery folder of the test's own; search debounce 0.
 */
@RunWith(AndroidJUnit4::class)
class DeckSearchAcceptanceDataTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/$name").bufferedReader().use { it.readText() }

    private fun rig(block: (HierarchyTestEnv, ImportExportRepository) -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-b24d-acceptance-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { e ->
                    val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings, RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory))
                    val r = runBlocking { repo.restoreBackupJson(asset("b24d-accept.json"), SafetyBackup.SKIP) }
                    assertTrue(r.message, r.success)
                    runBlocking { e.settings.setDailyNewLimit(50); e.settings.setActivePairId(1) }
                    block(e, repo)
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun HierarchyTestEnv.searching(block: suspend (DecksViewModel) -> Unit) = runBlocking {
        val vm = decksViewModel(searchDebounceMillis = 0)
        try {
            withTimeout(20_000) {
                vm.state.first { it is DecksUiState.Ready }
                block(vm)
            }
        } finally {
            vm.stopAndWait()
        }
    }

    private suspend fun DecksViewModel.search(query: String, pages: Int = 1): DeckSearchUi {
        openSearch()
        setSearchQuery(query)
        repeat(pages - 1) { showMoreResults() }
        val want = minOf(pages * 200, Int.MAX_VALUE)
        return state.mapNotNull { (it as? DecksUiState.Ready)?.search }
            .first { it.query == query && !it.pending && (it.rows.size == minOf(want, it.count)) }
    }

    private fun DeckSearchUi.ids() = rows.map { it.deckId }
    private fun counts(total: Int, due: Int, new: Int, learned: Int) = DeckCounts(total = total, newCount = new, dueCount = due, learnedCount = learned)

    @Test
    fun identicalNamesArePathsAndOrdinals() = rig { e, _ ->
        e.searching { vm ->
            val r = vm.search("vocabulary")
            assertEquals(listOf(12L, 15L, 22L, 21L), r.ids()) // pre-order: Go for it first; IELTS's newest sibling first
            fun row(id: Long) = r.rows.single { it.deckId == id }
            assertEquals(listOf("Go for it", "Unit 1"), row(12).path)
            assertEquals(listOf("Go for it", "Unit 2"), row(15).path)
            assertEquals(listOf("IELTS Writing"), row(21).path)
            assertEquals(1 to 2, row(21).ordinal!!.let { it.position to it.of })
            assertEquals(2 to 2, row(22).ordinal!!.let { it.position to it.of })
            assertNull(row(12).ordinal)
            assertEquals(counts(4, 2, 1, 3), row(12).row.subtree)
            assertEquals(counts(6, 2, 2, 4), row(22).row.subtree)

            assertEquals(listOf(12L, 15L, 22L, 21L, 71L), vm.search("vocab").ids()) // Vocabulaire too; not Search B's deck
            assertEquals(listOf(12L), vm.search("unit 1 vocab").ids())
        }
    }

    @Test
    fun deepCollapsedDecksAndPaging() = rig { e, _ ->
        e.searching { vm ->
            val deep = vm.search("level 12").rows.single()
            assertEquals(42L, deep.deckId)
            assertEquals(listOf("Level 1", "Level 10", "Level 11"), deep.path)
            assertTrue(deep.pathElided)
            assertEquals(11, deep.row.level)
            assertEquals(counts(2, 1, 1, 1), deep.row.subtree)
            assertEquals((1..12).map { "Level $it" }, vm.searchFullPath(42))

            val first = vm.search("lesson")
            assertEquals(251, first.count)
            assertEquals(200, first.rows.size)
            assertTrue(first.hasMore)
            vm.showMoreResults()
            val all = vm.state.mapNotNull { (it as? DecksUiState.Ready)?.search }.first { it.rows.size == 251 }
            assertFalse(all.hasMore)
            assertEquals(listOf(50L) + (101L..350L).toList(), all.ids())
        }
    }

    @Test
    fun persianArabicAndAccentedNames() = rig { e, _ ->
        e.searching { vm ->
            assertEquals(listOf(60L), vm.search("کتاب فارسی").ids())
            assertEquals(listOf(61L), vm.search("واژههای").ids())
            assertEquals(listOf(61L), vm.search("فارسی پایه").ids())
            assertEquals(listOf(70L), vm.search("cafe").ids())
            assertEquals(listOf(71L), vm.search("vocabulaire").ids())
        }
    }

    @Test
    fun excludedAndEmptyDecksAndWorkspaceIsolation() = rig { e, _ ->
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(80L), included = false) }
        e.searching { vm ->
            val excluded = vm.search("excluded").rows.single()
            assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, excluded.row.mark)
            assertEquals(counts(4, 2, 1, 3), excluded.row.subtree)
            assertTrue(vm.search("empty").rows.single().row.isEmpty)
            // Search B: only its own deck, and the search of Search A is closed by the switch.
            e.settings.setActivePairId(2)
            vm.state.first { it is DecksUiState.Ready && it.workspaceId == 2L }
            assertNull(vm.searchText.value)
            assertEquals(listOf(90L), vm.search("vocab").ids())
        }
    }

    @Test
    fun theReusedIdRestoreClosesSearchAndShowsTheOtherDataset() = rig { e, repo ->
        e.searching { vm ->
            assertEquals(4, vm.search("vocabulary").count)
            val r = repo.restoreBackupJson(asset("b24d-accept-reused.json"), SafetyBackup.SKIP)
            assertTrue(r.message, r.success)
            e.settings.setActivePairId(1)
            vm.state.first { vm.searchText.value == null }
            vm.search("vocabulary")
            // The results follow the restored data as soon as its snapshot arrives (the list does the same).
            val again = vm.state.mapNotNull { (it as? DecksUiState.Ready)?.search }
                .first { it.query == "vocabulary" && !it.pending && it.rows.isNotEmpty() && it.rows.all { r -> r.row.name == "Vocabulary (B)" } }
            assertEquals(listOf(12L, 15L, 22L, 21L), again.ids()) // same ids, the other dataset's names
        }
    }

    @Test
    fun theChecklistsOtherQueriesAndOverviews() = rig { e, _ ->
        e.searching { vm ->
            val overview = (vm.state.first { it is DecksUiState.Ready && (it as DecksUiState.Ready).overview.deckCount > 0 } as DecksUiState.Ready).overview
            assertEquals(280, overview.deckCount); assertEquals(8, overview.topLevelCount); assertEquals(315, overview.cards)

            val lesson2 = vm.search("lesson 2")
            assertEquals(89, lesson2.count) // the lessons whose number has a 2; not Unit 2 or Level 2
            assertTrue(lesson2.rows.all { it.path == listOf("Lessons") })

            val units = vm.search("unit")
            assertEquals(listOf(11L, 14L), units.ids())
            assertEquals(counts(7, 3, 2, 5), units.rows.first().row.subtree)
            assertTrue(units.rows.first().row.hasChildren)

            val level11 = vm.search("level 11")
            assertEquals(listOf(41L, 42L), level11.ids()) // Level 12 through its ancestor "Level 11"
            assertTrue(level11.rows.first().row.hasChildren)
            assertFalse(level11.rows.last().row.hasChildren)

            e.settings.setActivePairId(2)
            val b = (vm.state.first { it is DecksUiState.Ready && it.workspaceId == 2L } as DecksUiState.Ready).overview
            assertEquals(1, b.deckCount); assertEquals(1, b.topLevelCount); assertEquals(3, b.cards)
        }
    }

    @Test
    fun deletingCafeFrancaisLeavesTheChecklistsOverview() = rig { e, _ ->
        e.deleteSubtree(70L) // "Delete everything" from its focused header
        e.searching { vm ->
            val o = (vm.state.first { it is DecksUiState.Ready && (it as DecksUiState.Ready).overview.deckCount == 278 } as DecksUiState.Ready).overview
            assertEquals(7, o.topLevelCount); assertEquals(311, o.cards) // Café français's 2 cards and Vocabulaire's 2
            assertEquals(0, vm.search("cafe").count)
        }
    }
}
