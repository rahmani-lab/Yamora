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
 * Every deck is reachable on the Decks screen **by taps alone**, at any depth and at normal and large font.
 * **M2 (row 16):** the list itself shows every level inline once expanded ("Expand all"), with the indentation capped
 * (3 steps, 1 at ≥ 130 %) and the level shown beyond the cap; no focused view is needed to reach a deck. A deck's
 * focused view still opens by explicit selection (its name): every one must name its deck, its full path (the
 * breadcrumb, with collapsed segments listed in its menu), its parent (Back, one level up), and show its whole subtree
 * inline once expanded, so every level is also reachable through focused views and upwards.
 *
 * Real [com.rahmanilab.yamora.ui.decks.DecksViewModel], in-memory database, **isolated** settings (expanding writes them).
 */
@RunWith(AndroidJUnit4::class)
class DeepReachabilityTest {

    private fun isolatedEnv(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    private fun HierarchyTestEnv.expanded(font: FontClass, focus: Long? = null): DecksUiState.Ready = decksScreenState(
        font, act = { expandAll() }, focus = focus?.let { focusRoute(it) },
        until = { s -> s.rows.none { it.lead == RowLead.EXPAND } }
    )

    /** The list alone, expanded, reaches every deck; the indentation never exceeds [font]'s cap. */
    private fun HierarchyTestEnv.assertEverythingReachableInline(font: FontClass) {
        val all = allDecks().associateBy { it.id }
        val screen = expanded(font)
        val reached = screen.rows.map { it.deckId }.toSet()
        assertEquals("unreachable at $font: ${(all.keys - reached).map { all.getValue(it).name }}", all.keys, reached)
        assertTrue("indentation capped at $font", screen.rows.all { it.indent <= font.indentCap })
        for (row in screen.rows) {
            val depth = generateSequence(row.deckId) { all[it]?.parentId }.count() - 1
            assertEquals("level of ${row.name}", depth + 1, row.absoluteLevel)
            assertEquals("a row below the cap shows its level: ${row.name}", depth > font.indentCap, row.showsDepthMarker)
        }
    }

    /** Every deck with sub-decks opens its focused view, which names its path and parent and shows its whole subtree. */
    private fun HierarchyTestEnv.assertEveryFocusedViewComplete(font: FontClass = FontClass.NORMAL): Int {
        val all = allDecks().associateBy { it.id }
        fun pathOf(id: Long): List<Long> = generateSequence(id) { all[it]?.parentId }.toList().reversed()
        val parents = all.values.mapNotNull { it.parentId }.toSet()
        for (focus in parents) {
            val screen = expanded(font, focus)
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
            val subtree = all.keys.filter { it != focus && focus in pathOf(it) }.toSet()
            assertEquals("the focused view of ${f.header.name} shows its whole subtree", subtree, screen.rows.map { it.deckId }.toSet())
            // The level counts on from the focused deck's (R-8), in the chip and for TalkBack.
            assertTrue(screen.rows.all { it.absoluteLevel == pathOf(it.deckId).size })
        }
        return parents.size
    }

    /** HD-01: a 50-level chain is reachable to its last deck at both font classes, inline and through focused views. */
    @Test
    fun hd01_everyDeckOfAFiftyLevelChainIsReachableByTaps() = isolatedEnv { e ->
        e.chain(50)
        e.assertEverythingReachableInline(FontClass.NORMAL)
        e.assertEverythingReachableInline(FontClass.LARGE)
        assertEquals(49, e.assertEveryFocusedViewComplete())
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
        e.assertEverythingReachableInline(FontClass.NORMAL)
        e.assertEverythingReachableInline(FontClass.LARGE)
        e.assertEveryFocusedViewComplete(FontClass.LARGE)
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
        e.assertEverythingReachableInline(FontClass.NORMAL)
        e.assertEverythingReachableInline(FontClass.LARGE)
        e.assertEveryFocusedViewComplete()
    }
}
