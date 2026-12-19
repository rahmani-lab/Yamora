package com.rahmanilab.yamora.hierarchy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.Crumb
import com.rahmanilab.yamora.ui.decks.DecksUiState
import com.rahmanilab.yamora.ui.decks.breadcrumb
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Regression tests for HD-01 and HD-11 (fixed in B2.4: inline levels in B2.4b, focused deck views in B2.4c).**
 *
 * Every deck is reachable on the Decks screen **by taps alone**, at any depth and at normal and large font: the walk
 * starts on the list, expands what can be expanded ("Expand all"), and opens the focused view of every deck that
 * carries the drill-in mark — the decks whose sub-decks are below the inline limit (`B2.4C_PLAN.md` §1.3, P-1). Every
 * focused view must name its deck, its full path (the breadcrumb, with collapsed segments listed in its menu) and its
 * parent (Back, one level up), so every level is also reachable upwards.
 *
 * Real [com.rahmanilab.yamora.ui.decks.DecksViewModel], in-memory database, **isolated** settings (expanding writes them).
 */
@RunWith(AndroidJUnit4::class)
class DeepReachabilityTest {

    private fun isolatedEnv(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    /** The result of a walk: every deck seen on a screen, and how many focused views were opened. */
    private data class Walk(val reached: Set<Long>, val focusedViews: Int)

    private fun HierarchyTestEnv.walk(font: FontClass): Walk {
        val all = allDecks().associateBy { it.id }
        fun pathOf(id: Long): List<Long> = generateSequence(id) { all[it]?.parentId }.toList().reversed()

        val reached = LinkedHashSet<Long>()
        val toOpen = ArrayDeque<Long?>(listOf(null))
        val opened = HashSet<Long>()
        while (toOpen.isNotEmpty()) {
            val focus = toOpen.removeFirst()
            val screen: DecksUiState.Ready = decksScreenState(
                font, act = { expandAll() }, focus = focus?.let { focusRoute(it) },
                until = { s -> s.rows.none { it.lead == RowLead.EXPAND } }
            )
            if (focus != null) {
                val f = screen.focus ?: error("focused view of $focus without its deck")
                assertEquals(focus, f.header.deckId)
                val path = pathOf(focus)
                assertEquals("path of ${f.header.name}", path, f.path.map { it.deckId })
                assertEquals("parent of ${f.header.name}", all.getValue(focus).parentId, f.parentId)
                // The breadcrumb leads to every ancestor: shown segments plus the collapsed ones in its menu.
                val crumbs = breadcrumb(f.path).flatMap { c ->
                    when (c) {
                        is Crumb.Segment -> listOf(c.segment.deckId)
                        is Crumb.Collapsed -> c.hidden.map { it.deckId }
                    }
                }
                assertEquals(path, crumbs)
                reached += focus
            }
            for (row in screen.rows) {
                reached += row.deckId
                if (row.lead == RowLead.DRILL && opened.add(row.deckId)) toOpen += row.deckId
            }
        }
        return Walk(reached, opened.size)
    }

    private fun HierarchyTestEnv.assertEverythingReachable(font: FontClass): Walk {
        val walk = walk(font)
        val all = allDecks().map { it.id }.toSet()
        assertEquals("unreachable at $font: ${(all - walk.reached).map { deckEntity(it).name }}", all, walk.reached)
        return walk
    }

    /** HD-01: a 50-level chain is reachable to its last deck at both font classes. */
    @Test
    fun hd01_everyDeckOfAFiftyLevelChainIsReachableByTaps() = isolatedEnv { e ->
        e.chain(50)
        val normal = e.assertEverythingReachable(FontClass.NORMAL)
        val large = e.assertEverythingReachable(FontClass.LARGE)
        // Fewer levels inline at large font means more focused views on the way down; neither caps the depth.
        assertTrue("normal ${normal.focusedViews}", normal.focusedViews >= 10)
        assertTrue("normal ${normal.focusedViews}, large ${large.focusedViews}", large.focusedViews > normal.focusedViews)
    }

    /** HD-01 with branching: siblings and cousins at several depths (not just one chain). */
    @Test
    fun hd01_aBranchingDeepHierarchyIsReachableByTaps() = isolatedEnv { e ->
        val trunk = e.chain(9, prefix = "T")
        for ((i, at) in trunk.withIndex()) if (i % 2 == 0) {
            val side = e.deck("S$i", at)
            e.deck("S$i-leaf", side)
            e.deck("S$i-b", side).also { e.deck("S$i-b-leaf", it) }
        }
        e.deck("Second root").also { e.deck("Second root's child", it) }
        e.assertEverythingReachable(FontClass.NORMAL)
        e.assertEverythingReachable(FontClass.LARGE)
    }

    /** HD-11: everything a valid five-level selective bundle imports is reachable (import itself is unchanged). */
    @Test
    fun hd11_aValidFiveLevelBundleImportIsReachableByTaps() = isolatedEnv { e ->
        val decks = (1..5).map { i ->
            BundleDeck(id = i.toLong(), parentId = if (i == 1) null else (i - 1).toLong(), name = "B$i", cards = listOf(BundleCard(word = "w$i", meaning = "m")))
        }
        val report = runBlocking { e.bundle.import(SelectiveBundle(decks = decks), ImportSelection(decks.map { it.id }.toSet(), emptySet(), true)) }
        assertEquals(5, report.decksCreated)
        assertEquals(4, e.integrity().maxDepth)
        e.assertEverythingReachable(FontClass.NORMAL)
        e.assertEverythingReachable(FontClass.LARGE)
    }
}
