package com.rahmanilab.yamora.hierarchy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Reproductions of the known hierarchy defects (phase B2.0).** Every test here asserts today's *defective*
 * behaviour, so it passes on the current code and documents the defect precisely. Each one names its defect id
 * from `docs/engineering/HIERARCHY_BASELINE.md` and the phase that fixes it, plus the **target** behaviour.
 *
 * When a phase fixes a defect, its reproduction starts failing on purpose. The fixing PR then replaces it with a
 * regression test that asserts the target (and updates the register). That is how a defect cannot be fixed
 * silently, or come back silently.
 *
 * Isolation: in-memory databases only; the app's settings are only read (see [HierarchyTestEnv]), and the Decks
 * screen's state is read with an isolated settings store.
 */
@RunWith(AndroidJUnit4::class)
class KnownHierarchyDefectsTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    /** For the Decks screen's state: expanding writes preferences, so these use an isolated store. */
    private fun isolatedEnv(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    /**
     * HD-01 (fix: B2.4; B2.4b shows every level **inline up to the indentation limit**, B2.4c completes it). Remaining
     * defect: a deck below the limit (L4 of a five-level chain) is not on the screen; its parent L3 carries the drill-in
     * mark, whose focused view arrives with B2.4c. Target: every deck reachable. (Until B2.4b: only L0 and L1.)
     */
    @Test
    fun hd01_decksBelowTheInlineLimitAreNotReachableYet() = isolatedEnv { e ->
        e.chain(5)
        val screen = e.decksScreenAllExpanded()
        assertEquals(listOf("L0", "L1", "L2", "L3"), screen.rows.map { it.name })
        assertEquals(RowLead.DRILL, screen.rows.last().lead)
        assertEquals(5, e.allDecks().size)
    }

    // HD-02 (data part) and HD-03 were fixed in B2.2b; their regression tests are in SubtreeStudyScopeTest.

    // HD-04, HD-05, HD-06 and HD-07 were fixed in B2.2c; their regression tests are in DeckOperationsTest (and the
    // Decks screen's safeguards in DecksDeletionSafeguardTest).

    // HD-08 (no parent foreign key) and HD-09 (restore stored self-parents and loops) were fixed in B2.3; their regression
    // tests are ParentForeignKeyTest.hd08_… and com.rahmanilab.yamora.backup.RestoreHierarchyRepairTest.hd09_….

    // HD-10 (failed restore left an empty database) was fixed in B2.0.1; its regression tests are in
    // com.rahmanilab.yamora.backup.RestoreSafetyTest.

    /**
     * HD-11 (fix: B2.4, completed by B2.4c; import itself stays). A valid selective bundle creates a five-level
     * hierarchy; B2.4b shows four levels inline and marks the fifth, which is not reachable yet. Target: everything
     * imported is reachable. (Until B2.4b: only B1 and B2.)
     */
    @Test
    fun hd11_validBundleImportCreatesDecksBelowTheInlineLimit() = isolatedEnv { e ->
        val decks = (1..5).map { i ->
            BundleDeck(id = i.toLong(), parentId = if (i == 1) null else (i - 1).toLong(), name = "B$i", cards = listOf(BundleCard(word = "w$i", meaning = "m")))
        }
        val report = runBlocking { e.bundle.import(SelectiveBundle(decks = decks), ImportSelection(decks.map { it.id }.toSet(), emptySet(), true)) }
        assertEquals(5, report.decksCreated)
        assertEquals(4, e.integrity().maxDepth)
        val screen = e.decksScreenAllExpanded()
        assertEquals(listOf("B1", "B2", "B3", "B4"), screen.rows.map { it.name })
        assertEquals(RowLead.DRILL, screen.rows.last().lead)
    }

    // HD-12 was fixed in B2.2b (subtree queries use the recursive CTE; exclusions are one text parameter); regression
    // tests: SubtreeStudyScopeTest.
}
