package com.rahmanilab.yamora.hierarchy

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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

    /** HD-02 (fix: B2.1/B2.4). Target: L0 shows its whole subtree, total 25, due 10, new 10. */
    @Test
    fun hd02_ancestorCountsIncludeOnlyDirectChildren() = env { e ->
        e.chain(5)
        val g = e.decksScreen().single()
        assertEquals("L0", g.parent.name)
        assertEquals(10, g.totalCards)
        assertEquals(4, g.dueCount)
        assertEquals(4, g.newCount)
    }

    /** HD-03 (fix: B2.2). Target: studying L0 queues its whole subtree (10 due, 10 new); L1 queues 8 / 8. */
    @Test
    fun hd03_studyingADeckIncludesOnlyDirectChildren() = env { e ->
        val ids = e.chain(5)
        assertEquals(4 to 4, e.queue(ids[0]))
        assertEquals(4 to 4, e.queue(ids[1]))
        assertEquals(2 to 2, e.queue(ids[4]))
    }

    /** HD-04 (fix: B2.2). Target: deleting L0 "and its sub-decks" removes all five decks and all 25 cards, no orphans. */
    @Test
    fun hd04_deleteWithChildrenLeavesGrandchildrenOrphaned() = env { e ->
        val ids = e.chain(5)
        runBlocking { e.decks.deleteDeckAndChildren(e.deckEntity(ids[0])) }
        assertEquals(setOf("L2", "L3", "L4"), e.deckNames())
        assertEquals(15, e.cardCount())
        assertEquals(setOf("L2"), e.orphanNames())
        assertTrue("orphaned decks are visible nowhere", e.visibleOnDecksScreen().isEmpty())
    }

    /**
     * HD-05 (fix: B2.2 / B2.3). Target: a deck with sub-decks can't be deleted in a way that leaves them pointing at a
     * missing parent; the new delete operations either remove or re-parent the subtree.
     */
    @Test
    fun hd05_deletingAMiddleDeckOrphansItsChildrenWhoseCardsAreStillReviewed() = env { e ->
        assumeTrue("needs no decks excluded from global review in this test device's settings",
            runBlocking { e.settings.currentExcludedDeckIds() }.isEmpty())
        val ids = e.chain(5)
        runBlocking { e.decks.deleteDeck(e.deckEntity(ids[1])) }
        assertEquals(setOf("L2"), e.orphanNames())
        assertEquals(setOf("L0"), e.visibleOnDecksScreen())
        // L2..L4 are invisible, yet their cards stay in the global review queue.
        assertEquals(8 to 8, e.queue(null))
    }

    /** HD-06 (fix: B2.2). Target: "delete, keep sub-decks" re-parents L2 to L0 (the deleted deck's parent), not to root. */
    @Test
    fun hd06_deleteKeepingChildrenPromotesThemToRootInsteadOfTheGrandparent() = env { e ->
        val ids = e.chain(5)
        runBlocking { e.decks.deleteDeckPromotingChildren(e.deckEntity(ids[1])) }
        assertEquals(null, e.allDecks().single { it.name == "L2" }.parentId)
    }

    /** HD-07 (fix: B2.2). Target: createDeck rejects a missing parent and a parent from another workspace. */
    @Test
    fun hd07_createDeckAcceptsInvalidParents() = env { e ->
        val dangling = e.deck("Dangling", parent = 999_999L)
        val root = e.deck("Root")
        val cross = e.deck("OtherWorkspace", parent = root, pair = e.pair + 1)
        val report = e.integrity()
        assertEquals(setOf(dangling), report.danglingParent)
        assertEquals(setOf(cross), report.crossWorkspaceParent)
        assertTrue("a deck with a missing parent is invisible on the Decks screen", "Dangling" !in e.visibleOnDecksScreen())
    }

    /** HD-08 (fix: B2.3). Target: `decks.parentId` has a self-referencing foreign key (no deck-level cascade). */
    @Test
    fun hd08_parentIdHasNoForeignKey() = env { e ->
        val fks = e.db.openHelper.readableDatabase.query("PRAGMA foreign_key_list(`decks`)").use { it.count }
        assertEquals(0, fks)
    }

    /**
     * HD-09 (fix: B2.3). The full-backup restore inserts `decks` verbatim through `DeckDao.insertAll`; that step accepts
     * a self-parent and a parent cycle, and such decks are invisible everywhere. (This reproduces the insert step only:
     * the restore itself is covered by HD-10.) Target: restore validates and repairs before inserting.
     */
    @Test
    fun hd09_restoreInsertStepAcceptsSelfParentsAndCycles() = env { e ->
        runBlocking {
            e.db.deckDao().insertAll(
                listOf(
                    DeckEntity(id = 101, name = "Self", createdAt = e.now, languagePairId = e.pair, parentId = 101),
                    DeckEntity(id = 102, name = "A", createdAt = e.now, languagePairId = e.pair, parentId = 103),
                    DeckEntity(id = 103, name = "B", createdAt = e.now, languagePairId = e.pair, parentId = 102),
                    DeckEntity(id = 104, name = "BelowCycle", createdAt = e.now, languagePairId = e.pair, parentId = 103)
                )
            )
        }
        val r = e.integrity()
        assertEquals(setOf(101L), r.selfParent)
        assertEquals(setOf(102L, 103L), r.inCycle)
        assertEquals(setOf(101L, 102L, 103L, 104L), r.unreachableFromRoot)
        e.deck("Visible")
        assertEquals(setOf("Visible"), e.visibleOnDecksScreen())
    }

    /**
     * HD-10 (fix: B2.3). `ImportExportRepository.restoreBackupJson` wipes every table (`clearAllTables`) **before** its
     * insert transaction, so a backup that fails to insert leaves an **empty** database. Today a backup with a card in a
     * missing deck triggers it; once `parentId` gets a foreign key, a backup holding an orphaned deck (which HD-04/HD-05
     * can produce today) would too. Target: the restore is atomic and validates first; on failure the existing data is
     * untouched.
     *
     * Safety: the backup's workspace id equals the active one, and the restore only writes settings after a successful
     * insert, which this backup never reaches.
     */
    @Test
    fun hd10_failedRestoreLeavesAnEmptyDatabase() = env { e ->
        val ids = e.chain(2)
        val before = e.cardCount()
        val backup = BackupData(
            languagePairs = listOf(LanguagePairEntity(id = e.pair, sourceCode = "fa", targetCode = "en", createdAt = e.now)),
            decks = listOf(DeckEntity(id = 1, name = "Restored", createdAt = e.now, languagePairId = e.pair)),
            cards = listOf(CardEntity(id = 1, deckId = 42, word = "w", meaning = "m", createdAt = e.now, updatedAt = e.now))
        )
        val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings)
        val failure = runCatching { runBlocking { repo.restoreBackupJson(Json.encodeToString(BackupData.serializer(), backup)) } }.exceptionOrNull()
        assertTrue("the restore fails", failure is SQLiteException)
        assertEquals(10, before)
        assertEquals(0, e.cardCount())
        assertTrue("the pre-existing decks ${ids.size} are gone", e.allDecks().isEmpty())
    }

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

    /**
     * HD-12 (fix: B2.2). Card queries take deck ids as an `IN (…)` list of bound variables; a large enough list fails
     * (SQLite's variable limit). Target: subtree queries use a recursive CTE and never bind one variable per deck.
     */
    @Test
    fun hd12_cardQueriesFailForVeryLargeDeckIdLists() = env { e ->
        val ids = (1L..40_000L).toList()
        val failure = runCatching { runBlocking { e.db.cardDao().getDueCardsIn(e.now, ids, e.pair) } }.exceptionOrNull()
        assertTrue("expected SQLite's too-many-variables error, got $failure", failure is SQLiteException)
    }
}
