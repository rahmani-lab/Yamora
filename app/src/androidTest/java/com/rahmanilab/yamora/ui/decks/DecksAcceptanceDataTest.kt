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
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * B2.4b and B2.4c physical-device acceptance: the package's synthetic backups (`assets/acceptance/b24b-accept*.json`, the same
 * files as in `yamora-b2.4b-acceptance.zip`) restored through the real restore path, and the Decks screen's state
 * compared with **the figures the checklist expects**. If this test passes, the checklist's numbers are the app's.
 *
 * In-memory database, isolated settings, a recovery folder of the test's own. Daily limit 50, as the checklist sets it.
 */
@RunWith(AndroidJUnit4::class)
class DecksAcceptanceDataTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/$name").bufferedReader().use { it.readText() }

    private fun rig(block: (HierarchyTestEnv) -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-b24b-acceptance-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { e ->
                    val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings, RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory))
                    val r = runBlocking { repo.restoreBackupJson(asset("b24b-accept.json"), SafetyBackup.SKIP) }
                    assertTrue(r.message, r.success)
                    runBlocking { e.settings.setDailyNewLimit(50); e.settings.setActivePairId(1) }
                    block(e)
                    if (restoreReused) {
                        val r2 = runBlocking { repo.restoreBackupJson(asset("b24b-accept-reused.json"), SafetyBackup.SKIP) }
                        assertTrue(r2.message, r2.success)
                        runBlocking { e.settings.setActivePairId(1) }
                        afterReused(e)
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private var restoreReused = false
    private var afterReused: (HierarchyTestEnv) -> Unit = {}

    private fun counts(total: Int, due: Int, new: Int, learned: Int) = DeckCounts(total = total, newCount = new, dueCount = due, learnedCount = learned)

    private val everyDeckA = listOf(
        "Go for it! B1", "Unit 1", "Vocabulary", "Grammar", "Unit 2", "Level 1", "Level 2", "Level 3", "Level 4", "Level 5",
        "Level 6", "Level 7", "Level 8", "Phrasal verbs", "Fully learned", "Only new", "Empty deck", "Partly excluded",
        "Included part", "Excluded part"
    )

    private val collapsedA = listOf("Go for it! B1", "Level 1", "Phrasal verbs", "Fully learned", "Only new", "Empty deck", "Partly excluded")

    @Test
    fun workspaceA_overviewRowsAndLimits() = rig { e ->
        val s = e.decksScreenState(until = { it.workspaceId == 1L && it.overview.today == TodayReview(21, 22) })
        with(s.overview) {
            assertEquals("Decks A", workspaceName)
            assertEquals(20, deckCount); assertEquals(7, topLevelCount); assertEquals(63, cards); assertEquals(41, learned)
            assertEquals(50, dailyNewLimit); assertEquals(0, decksNotInDailyReview)
        }
        assertEquals(collapsedA, s.rows.map { it.name })
        fun row(n: String) = s.rows.single { it.name == n }
        assertEquals(counts(16, 6, 6, 10), row("Go for it! B1").subtree)
        assertEquals(4, row("Go for it! B1").direct.total)
        assertTrue(row("Go for it! B1").isMixed); assertEquals(2, row("Go for it! B1").childCount)
        assertEquals(counts(24, 8, 8, 16), row("Level 1").subtree)
        assertEquals(counts(7, 3, 2, 5), row("Phrasal verbs").subtree)
        assertEquals(counts(4, 0, 0, 4), row("Fully learned").subtree)
        assertEquals(counts(3, 0, 3, 0), row("Only new").subtree)
        assertTrue(row("Empty deck").isEmpty)
        assertEquals(counts(9, 4, 3, 6), row("Partly excluded").subtree)
        assertFalse(studyAvailable(row("Fully learned"), s.remainingNewToday))
        assertFalse(studyAvailable(row("Empty deck"), s.remainingNewToday))
        assertTrue(studyAvailable(row("Only new"), s.remainingNewToday))
        // The global session agrees.
        assertEquals(21 to 22, runBlocking { e.review.buildQueue(null).let { it.dueCount to it.newCount } })
    }

    @Test
    fun workspaceA_expandAllAtNormalAndLargeFont() = rig { e ->
        val normal = e.decksScreenAllExpanded()
        assertEquals(
            everyDeckA,
            normal.rows.map { it.name }
        )
        // M2 (row 16): the whole chain is inline; the indentation stops at 3 steps and the rows below show their level.
        assertEquals(RowLead.COLLAPSE, normal.rows.single { it.name == "Level 4" }.lead)
        assertEquals(counts(15, 5, 5, 10), normal.rows.single { it.name == "Level 4" }.subtree)
        assertEquals(counts(9, 3, 4, 5), normal.rows.single { it.name == "Unit 1" }.subtree)
        assertEquals(listOf("Level 5", "Level 6", "Level 7", "Level 8"), normal.rows.filter { it.showsDepthMarker }.map { it.name })
        assertEquals(8, normal.rows.single { it.name == "Level 8" }.absoluteLevel)
        assertEquals(3, normal.rows.single { it.name == "Level 8" }.indent)

        // ≥ 130 %: the same rows, one indentation step.
        val large = e.decksScreenAllExpanded(FontClass.LARGE)
        assertEquals(everyDeckA, large.rows.map { it.name })
        assertTrue(large.rows.all { it.indent <= 1 })
        assertEquals(
            listOf("Vocabulary", "Grammar", "Level 3", "Level 4", "Level 5", "Level 6", "Level 7", "Level 8"),
            large.rows.filter { it.showsDepthMarker }.map { it.name }
        )
    }

    @Test
    fun workspaceA_exclusionsAndTheDailyLimit() = rig { e ->
        val ids = runBlocking { e.decks.observeDeckStats(1).first() }.associate { it.name to it.id }
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids.getValue("Excluded part")), included = false) }
        var s = e.decksScreenState(until = { it.overview.today == TodayReview(19, 20) })
        assertEquals(1, s.overview.decksNotInDailyReview)
        assertEquals(EligibilityMark.PARTLY_IN_DAILY_REVIEW, s.rows.single { it.name == "Partly excluded" }.mark)
        assertEquals(counts(9, 4, 3, 6), s.rows.single { it.name == "Partly excluded" }.subtree)

        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids.getValue("Phrasal verbs")), included = false) }
        s = e.decksScreenState(until = { it.overview.today == TodayReview(16, 18) })
        assertEquals(2, s.overview.decksNotInDailyReview)
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, s.rows.single { it.name == "Phrasal verbs" }.mark)
        assertEquals(counts(7, 3, 2, 5), s.rows.single { it.name == "Phrasal verbs" }.subtree)
        assertEquals(16 to 18, runBlocking { e.review.buildQueue(null).let { it.dueCount to it.newCount } })
        // Direct study of excluded decks (and of a parent with an excluded sub-deck) still offers them.
        assertEquals(2 to 2, runBlocking { e.review.buildQueue(ids.getValue("Excluded part")).let { it.dueCount to it.newCount } })
        assertEquals(3 to 2, runBlocking { e.review.buildQueue(ids.getValue("Phrasal verbs")).let { it.dueCount to it.newCount } })
        assertEquals(4 to 3, runBlocking { e.review.buildQueue(ids.getValue("Partly excluded")).let { it.dueCount to it.newCount } })

        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids.getValue("Excluded part"), ids.getValue("Phrasal verbs")), included = true) }
        runBlocking { e.settings.setDailyNewLimit(5) }
        e.decksScreenState(until = { it.overview.today == TodayReview(21, 5) })
        runBlocking { e.settings.setDailyNewLimit(0) }
        s = e.decksScreenState(until = { it.overview.today == TodayReview(21, 0) })
        assertFalse(studyAvailable(s.rows.single { it.name == "Only new" }, s.remainingNewToday))
        assertTrue(studyAvailable(s.rows.single { it.name == "Phrasal verbs" }, s.remainingNewToday))
    }

    @Test
    fun workspacesBAndEmpty() = rig { e ->
        runBlocking { e.settings.setActivePairId(2) }
        val b = e.decksScreenState(until = { it.workspaceId == 2L && it.overview.today == TodayReview(3, 5) })
        assertEquals(listOf("Biology", "Chemistry", "Physics"), b.rows.map { it.name })
        with(b.overview) { assertEquals(3, deckCount); assertEquals(3, topLevelCount); assertEquals(10, cards); assertEquals(5, learned) }
        assertEquals(com.rahmanilab.yamora.domain.model.WorkspaceMode.GENERAL, b.overview.mode)

        runBlocking { e.settings.setActivePairId(3) }
        val empty = e.decksScreenState(until = { it.workspaceId == 3L })
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.overview.deckCount)
    }

    @Test
    fun reusedIdsAfterRestoreDoNotInheritTheExpansion() {
        restoreReused = true
        afterReused = { e ->
            val s = e.decksScreenState(until = { st -> st.rows.any { it.name == "Go for it! B1 (B)" } })
            assertTrue("no expansion carried over to the other dataset", s.expanded.isEmpty())
            assertEquals(collapsedA.map { "$it (B)" }, s.rows.map { it.name })
        }
        rig { e ->
            // expand "Go for it! B1" (id 10) and "Unit 1" (id 11) and let them be stored for this dataset
            e.decksScreenState(act = { toggleExpanded(10) }, until = { 10L in it.expanded })
            e.decksScreenState(act = { toggleExpanded(11) }, until = { 11L in it.expanded })
            assertEquals(setOf(10L, 11L), e.decksScreenState().expanded)
        }
    }

    // ------------------------------------------------------------------------------------------------------- B2.4c
    // The focused views the B2.4c device checklist visits, on the same data (deck ids: Go for it! B1 10, Unit 1 11,
    // Level k 20 + k).

    private fun HierarchyTestEnv.focused(id: Long, font: FontClass = FontClass.NORMAL, expandAll: Boolean = false): DecksUiState.Ready =
        decksScreenState(
            font, act = { if (expandAll) expandAll() }, focus = focusRoute(id),
            until = { s -> s.focus != null && (!expandAll || s.rows.none { it.lead == RowLead.EXPAND }) }
        )

    private fun crumbs(s: DecksUiState.Ready): List<String> = breadcrumb(s.focus!!.path).map { c ->
        when (c) {
            is Crumb.Segment -> c.segment.name
            is Crumb.Collapsed -> "…" + c.hidden.map { it.name }
        }
    }

    @Test
    fun b24c_focusedViewsDirectAndSubtreeFigures() = rig { e ->
        val book = e.focused(10)
        with(book.focus!!) {
            assertEquals(counts(16, 6, 6, 10), header.subtree)
            assertEquals(counts(4, 2, 1, 3), header.direct)
            assertEquals(2, header.childCount)
            assertEquals(null, parentId)
            assertEquals(listOf("Go for it! B1"), path.map { it.name })
        }
        assertEquals(listOf("Unit 1", "Unit 2"), book.rows.map { it.name })
        assertEquals(6 to 6, runBlocking { e.review.buildQueue(10).let { it.dueCount to it.newCount } })

        val unit = e.focused(11)
        with(unit.focus!!) {
            assertEquals(counts(9, 3, 4, 5), header.subtree)
            assertEquals(0, header.direct.total)
            assertEquals(10L, parentId)
            assertEquals(listOf("Go for it! B1", "Unit 1"), path.map { it.name })
        }
        assertEquals(listOf("Vocabulary", "Grammar"), unit.rows.map { it.name })
        assertEquals(3 to 4, runBlocking { e.review.buildQueue(11).let { it.dueCount to it.newCount } })
    }

    @Test
    fun b24c_theChainsFocusedViewsAndBreadcrumbs() = rig { e ->
        val l4 = e.focused(24, expandAll = true)
        assertEquals(listOf("Level 5", "Level 6", "Level 7", "Level 8"), l4.rows.map { it.name })
        assertEquals(RowLead.NONE, l4.rows.last().lead)
        assertEquals(listOf("Level 1", "…[Level 2]", "Level 3", "Level 4"), crumbs(l4))
        assertEquals(23L, l4.focus!!.parentId)
        assertEquals(counts(15, 5, 5, 10), l4.focus!!.header.subtree)
        assertEquals(5 to 5, runBlocking { e.review.buildQueue(24).let { it.dueCount to it.newCount } })

        val l3 = e.focused(23)
        assertEquals(listOf("Level 1", "Level 2", "Level 3"), crumbs(l3))

        // The corrected device checklist's deepest focused view (Level 8 is a leaf: its tap opens its card list).
        val l7 = e.focused(27)
        assertEquals(listOf("Level 8"), l7.rows.map { it.name })
        assertEquals(RowLead.NONE, l7.rows.single().lead)
        assertEquals(listOf("Level 1", "…[Level 2, Level 3, Level 4, Level 5]", "Level 6", "Level 7"), crumbs(l7))
        assertEquals(counts(6, 2, 2, 4), l7.focus!!.header.subtree)
        assertEquals(counts(3, 1, 1, 2), l7.focus!!.header.direct)
        assertEquals(1, l7.focus!!.header.childCount)
        assertEquals(26L, l7.focus!!.parentId)
        assertEquals(2 to 2, runBlocking { e.review.buildQueue(27).let { it.dueCount to it.newCount } })
        assertFalse("Level 8 has no sub-decks: the list and focused views open its cards", l7.rows.single().hasChildren)

        val l8 = e.focused(28)
        assertTrue(l8.rows.isEmpty())
        assertEquals(listOf("Level 1", "…[Level 2, Level 3, Level 4, Level 5, Level 6]", "Level 7", "Level 8"), crumbs(l8))
        assertEquals(counts(3, 1, 1, 2), l8.focus!!.header.direct)
        assertEquals(27L, l8.focus!!.parentId)
        assertEquals(1 to 1, runBlocking { e.review.buildQueue(28).let { it.dueCount to it.newCount } })

        // At ≥ 130 % inside a focused view: every level inline, one indentation step, the absolute level shown (R-8).
        val large = e.focused(21, FontClass.LARGE, expandAll = true)
        assertEquals(listOf("Level 2", "Level 3", "Level 4", "Level 5", "Level 6", "Level 7", "Level 8"), large.rows.map { it.name })
        assertEquals(listOf(0, 1, 1, 1, 1, 1, 1), large.rows.map { it.indent })
        assertEquals(listOf(2, 3, 4, 5, 6, 7, 8), large.rows.map { it.absoluteLevel })
        assertEquals(RowLead.NONE, large.rows.last().lead)
    }

    @Test
    fun b24c_aRouteOfTheReplacedDatasetIsRejectedAfterTheReusedRestore() {
        var before: DecksViewModel.DeckFocusRoute? = null
        restoreReused = true
        afterReused = { e ->
            val vm = e.decksViewModel(before!!)
            try {
                val first = runBlocking { kotlinx.coroutines.withTimeout(10_000) { vm.state.first { it !is DecksUiState.Loading } } }
                assertEquals("same deck id and creation time, other dataset", DecksUiState.Rejected, first)
            } finally {
                vm.stopAndWait()
            }
            assertEquals("Go for it! B1 (B)", e.focused(10).focus!!.header.name)
        }
        rig { e ->
            assertEquals("Go for it! B1", e.focused(10).focus!!.header.name)
            before = e.focusRoute(10)
        }
    }
}
