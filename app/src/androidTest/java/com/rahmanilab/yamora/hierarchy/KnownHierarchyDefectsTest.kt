package com.rahmanilab.yamora.hierarchy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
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
 * Isolation: in-memory databases only; the app's settings are only read (see [HierarchyTestEnv]).
 */
@RunWith(AndroidJUnit4::class)
class KnownHierarchyDefectsTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    /** HD-01 (fix: B2.4). Target: all five decks of a five-level chain are visible on the Decks screen. */
    @Test
    fun hd01_decksScreenShowsOnlyTwoLevels() = env { e ->
        e.chain(5)
        assertEquals(setOf("L0", "L1"), e.visibleOnDecksScreen())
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
     * HD-11 (fix: B2.4; import itself stays). A valid selective bundle creates a five-level hierarchy that the Decks
     * screen cannot show. Target: everything imported is visible.
     */
    @Test
    fun hd11_validBundleImportCreatesDecksTheDecksScreenCannotShow() = env { e ->
        val decks = (1..5).map { i ->
            BundleDeck(id = i.toLong(), parentId = if (i == 1) null else (i - 1).toLong(), name = "B$i", cards = listOf(BundleCard(word = "w$i", meaning = "m")))
        }
        val report = runBlocking { e.bundle.import(SelectiveBundle(decks = decks), ImportSelection(decks.map { it.id }.toSet(), emptySet(), true)) }
        assertEquals(5, report.decksCreated)
        assertEquals(4, e.integrity().maxDepth)
        assertEquals(setOf("B1", "B2"), e.visibleOnDecksScreen())
    }

    // HD-12 was fixed in B2.2b (subtree queries use the recursive CTE; exclusions are one text parameter); regression
    // tests: SubtreeStudyScopeTest.
}
