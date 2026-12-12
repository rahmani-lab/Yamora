package com.rahmanilab.yamora.hierarchy

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.BundleParse
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue
import com.rahmanilab.yamora.testsupport.withForeignKeysSuspended
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.buildStudyDecksTree
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * **One hierarchy semantics in SQL and in the engine (B2.2a).** The recursive subtree query (`SUBTREE_CTE`) must give,
 * for every deck, exactly the subtree the hierarchy engine (`DeckForest`) gives for the same stored rows — on clean
 * data and on the malformed v9 data (missing parent, self-parent, loops, parent in another workspace) — so that what a
 * screen shows, what a study session or a count covers, what an export holds and what a deletion removes can never
 * differ. Also checks that the Study-decks tree and the export scope follow the same semantics, that the queries end on
 * deep, wide and looping data on API 26 and 36, and that a bundle repeating a deck id is refused.
 */
@RunWith(AndroidJUnit4::class)
class SubtreeQueryConsistencyTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    private fun HierarchyTestEnv.forest(): DeckForest = runBlocking { decks.hierarchy() }
    private fun HierarchyTestEnv.sql(id: Long): Set<Long> {
        val ids = runBlocking { decks.subtreeDeckIds(id) }
        assertEquals("no deck twice in the SQL subtree of $id", ids.size, ids.toSet().size)
        return ids.toSet()
    }

    /** Replaces every deck with [rows], malformed links included (written past the v10 parent key, test only). */
    private fun HierarchyTestEnv.load(rows: List<DeckEntity>) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL("DELETE FROM decks")
        raw.withForeignKeysSuspended { runBlocking { db.deckDao().insertAll(rows) } }
    }

    /** For every deck, and for unknown ids: SQL subtree == engine subtree. */
    private fun HierarchyTestEnv.assertSqlMatchesEngine(where: String) {
        val forest = forest()
        for (id in forest.preOrder() + listOf(-1L, 999_999L)) {
            assertEquals("$where: subtree of $id", forest.subtreeOf(id).toSet(), sql(id))
        }
    }

    @Test
    fun theV9FixtureGivesTheSameSubtreesInSqlAndInTheEngine() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase)
        e.assertSqlMatchesEngine("v9 fixture")
        assertEquals("deck 25 (workspace 2) names deck 1 as parent: never followed", setOf(1L, 2L, 3L, 4L, 5L, 6L, 26L), e.sql(1))
        assertEquals(setOf(25L), e.sql(25))
        assertEquals("missing parent", setOf(20L), e.sql(20))
        assertEquals("self-parent", setOf(21L), e.sql(21))
        assertEquals("the loop's lowest id holds the loop and what hangs below it", setOf(22L, 23L, 24L), e.sql(22))
        assertEquals("not round the loop back to 22", setOf(23L, 24L), e.sql(23))
        assertEquals(emptySet<Long>(), e.sql(999))
    }

    /** Hundreds of generated dirty hierarchies (deterministic seeds), every deck compared. */
    @Test
    fun generatedMalformedHierarchiesGiveTheSameSubtreesInSqlAndInTheEngine() = env { e ->
        val kinds = HashMap<String, Int>()
        var longestLoop = 0
        for (seed in 0 until 150) {
            e.load(generate(seed))
            e.assertSqlMatchesEngine("seed $seed")
            for (issue in e.forest().issues) {
                kinds.merge(issue::class.simpleName!!, 1, Int::plus)
                if (issue is HierarchyIssue.Cycle) longestLoop = maxOf(longestLoop, issue.members.size)
            }
        }
        for (kind in listOf("SelfParent", "MissingParent", "CrossWorkspaceParent", "Cycle")) {
            assertTrue("$kind generated ${kinds[kind]} times", (kinds[kind] ?: 0) >= 10)
        }
        assertTrue("longest loop $longestLoop", longestLoop >= 4)
    }

    /** A dirty hierarchy of up to 40 decks over up to three workspaces; the same seed gives the same rows. */
    private fun generate(seed: Int): List<DeckEntity> {
        val rnd = Random(seed)
        val n = rnd.nextInt(41)
        val ids = (1L..(3L * n + 5)).shuffled(rnd).take(n)
        val workspaces = 1 + rnd.nextInt(3)
        return ids.map { id ->
            val parent = when (rnd.nextInt(100)) {
                in 0 until 25 -> null
                in 25 until 30 -> id
                in 30 until 37 -> 10_000L + rnd.nextInt(50)
                else -> ids[rnd.nextInt(ids.size)]
            }
            DeckEntity(id = id, name = listOf("Unit", "unit", "Grammar", "")[rnd.nextInt(4)], createdAt = rnd.nextLong(4),
                languagePairId = 1L + rnd.nextInt(workspaces), parentId = parent)
        }
    }

    private fun <T> timed(label: String, block: () -> T): T {
        val start = System.nanoTime()
        val result = block()
        Log.i("YamoraTestMetrics", "subtree query: $label: ${(System.nanoTime() - start) / 1_000_000} ms")
        return result
    }

    @Test
    fun deepWideAndLoopingHierarchiesEndAndAgree() = env { e ->
        val n = 20_000L
        fun deck(id: Long, parent: Long?) = DeckEntity(id = id, name = "D$id", createdAt = id, languagePairId = 1, parentId = parent)

        e.load((1L..n).map { deck(it, if (it == 1L) null else it - 1) })
        assertEquals(n.toInt(), timed("deep chain of $n, from the top") { e.sql(1) }.size)
        assertEquals((n / 2..n).toSet(), timed("deep chain of $n, from the middle") { e.sql(n / 2) })
        assertEquals(setOf(n), timed("deep chain of $n, from the bottom") { e.sql(n) })
        val chain = e.forest()
        for (id in listOf(1L, 2L, n / 2, n - 1, n)) assertEquals(chain.subtreeOf(id).toSet(), e.sql(id))

        // The parent gets a real id: Room treats id 0 on an auto-generated key as "no id" and would assign another.
        val top = n + 1
        e.load(listOf(deck(top, null)) + (1L..n).map { deck(it, top) })
        assertEquals(n.toInt() + 1, timed("wide tree of $n children") { e.sql(top) }.size)
        assertEquals(setOf(7L), e.sql(7))
        val wide = e.forest()
        assertEquals(wide.subtreeOf(top).toSet(), e.sql(top))

        // One loop of n decks: i → i + 1, n → 1. The view cuts it at 1, so n hangs below 1, n − 1 below n, …, 2 deepest.
        e.load((1L..n).map { deck(it, if (it == n) 1L else it + 1) })
        assertEquals(n.toInt(), timed("one loop of $n, from the lowest id") { e.sql(1) }.size)
        assertEquals((2L..n).toSet(), timed("one loop of $n, from the deck below the cut") { e.sql(n) })
        assertEquals(setOf(2L), timed("one loop of $n, from the deepest deck") { e.sql(2) })
        val loop = e.forest()
        for (id in listOf(1L, 2L, 3L, n / 2, n)) assertEquals(loop.subtreeOf(id).toSet(), e.sql(id))
    }

    /** The Study-decks tree (built from one workspace's rows) shows every deck once, each with the SQL subtree. */
    @Test
    fun theStudyDecksTreeShowsEveryDeckOnceWithTheSqlSubtree() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase)
        for (workspace in listOf(1L, 2L)) {
            val rows = runBlocking { e.db.deckDao().observeByPair(workspace).first() }
            val tree = buildStudyDecksTree(rows.map { DeckLite(it.id, it.name, it.parentId) }, emptySet(), emptySet())
            val shown = tree.regular.flatMap { it.subtreeIds }
            assertEquals("workspace $workspace: every deck exactly once", rows.map { it.id }.sorted(), shown.sorted())
            for (node in tree.regular.flatMap { it.subtree }) assertEquals("deck ${node.id}", e.sql(node.id), node.subtreeIds.toSet())
        }
    }

    /** Exporting a deck exports exactly its subtree, with the parents the hierarchy shows (no loop, no self-link). */
    @Test
    fun theExportScopeIsTheSameSubtree() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase)
        val forest = e.forest()
        for (id in forest.preOrder()) {
            val bundle = runBlocking { e.bundle.export(setOf(id), emptySet(), includeLinkedDecks = false, includeProgress = false) }
            val subtree = forest.subtreeOf(id).toSet()
            assertEquals("export of $id", e.sql(id), bundle.decks.map { it.id }.toSet())
            assertEquals("export of $id", subtree, bundle.decks.map { it.id }.toSet())
            for (d in bundle.decks) {
                assertEquals("export of $id: parent of ${d.id}", forest.parentOf(d.id)?.takeIf { it in subtree }, d.parentId)
            }
            assertTrue("export of $id: no self-link", bundle.decks.none { it.parentId == it.id })
        }
        val loop = runBlocking { e.bundle.export(setOf(22L), emptySet(), false, false) }.decks.associate { it.id to it.parentId }
        assertEquals("the loop is written as the cut tree", mapOf(22L to null, 23L to 22L, 24L to 23L), loop)
    }

    @Test
    fun aBundleOrBackupThatRepeatsADeckIdIsRefused() = env { e ->
        val ok = SelectiveBundle(decks = listOf(BundleDeck(1, null, "A"), BundleDeck(2, 1, "B")))
        assertTrue(e.bundle.parse(e.bundle.encode(ok)) is BundleParse.Success)
        val repeated = ok.copy(decks = ok.decks + BundleDeck(2, null, "B again"))
        assertEquals(BundleParse.Invalid, e.bundle.parse(e.bundle.encode(repeated)))

        fun backup(vararg ids: Long) = Json.encodeToString(
            BackupData.serializer(),
            BackupData(decks = ids.map { DeckEntity(id = it, name = "D$it", createdAt = 0L) })
        )
        assertTrue(e.bundle.parse(backup(1, 2)) is BundleParse.Success)
        assertEquals(BundleParse.Invalid, e.bundle.parse(backup(1, 2, 2)))
    }
}
