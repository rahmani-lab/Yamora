package com.rahmanilab.yamora.diag

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.backup.BundleCard
import com.rahmanilab.yamora.data.backup.BundleDeck
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.backup.DeckRef
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.backup.descendantsOf
import com.rahmanilab.yamora.data.backup.planDeckSteps
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.ReviewRepository
import com.rahmanilab.yamora.data.repository.StatsRepository
import com.rahmanilab.yamora.domain.scheduler.FsrsScheduler
import com.rahmanilab.yamora.domain.scheduler.Sm2Scheduler
import com.rahmanilab.yamora.ui.decks.DeckGroup
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.settings.DeckLite
import com.rahmanilab.yamora.ui.settings.buildDeckForest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * EXPERIMENT / DIAGNOSTIC ONLY (never merged). Runs the app's real DAOs, repositories and DecksViewModel against ISOLATED
 * in-memory Room databases (no real user data is read or written; the settings repository is only read) and records
 * how the code behaves for hierarchies deeper than two levels, deletions, cycles, cross-workspace parents, import/export and
 * very deep or malformed data. Never fails: every observation is written to diagnostics.txt.
 */
@RunWith(AndroidJUnit4::class)
class HierarchyDiagnosticsTest {

    private val out = StringBuilder()
    private fun log(s: String) { out.append(s).append('\n') }
    private fun section(name: String, body: () -> Unit) {
        log("\n=== $name")
        try { body() } catch (t: Throwable) { log("!! ${t::class.java.simpleName}: ${t.message?.take(160)}") }
    }

    private val ctx get() = ApplicationProvider.getApplicationContext<YamoraApplication>()
    private fun newDb() = Room.inMemoryDatabaseBuilder(ctx, YamoraDatabase::class.java).allowMainThreadQueries().build()
    private val settings by lazy { SettingsRepository(ctx) }

    private class Env(val db: YamoraDatabase, val settings: SettingsRepository) {
        val decks = DeckRepository(db.deckDao())
        val cards = CardRepository(db)
        val bundle = BundleRepository(db, cards, decks, settings)
        val review = ReviewRepository(db, Sm2Scheduler(), FsrsScheduler(), settings)
        val stats = StatsRepository(db)
        val now = System.currentTimeMillis()

        fun deck(name: String, parent: Long? = null, pair: Long = 1L): Long = runBlocking { decks.createDeck(name, "", pair, parent) }
        /** due = reviewed and overdue, new = never studied, learned = reviewed and not due. */
        fun fill(deckId: Long, due: Int, new: Int, learned: Int) = runBlocking {
            val dao = db.cardDao(); val sd = db.cardScheduleDao()
            var n = 0
            suspend fun card(): Long = dao.insert(CardEntity(deckId = deckId, word = "w$deckId-${n++}", meaning = "m", createdAt = now, updatedAt = now))
            repeat(due) { sd.upsert(CardScheduleEntity(cardId = card(), state = "REVIEW", dueAt = now - 3_600_000, repetitions = 3, intervalDays = 5)) }
            repeat(new) { sd.upsert(CardScheduleEntity(cardId = card(), state = "NEW", dueAt = now)) }
            repeat(learned) { sd.upsert(CardScheduleEntity(cardId = card(), state = "REVIEW", dueAt = now + 3 * 86_400_000L, repetitions = 3, intervalDays = 5)) }
        }
        fun allDecks() = runBlocking { db.deckDao().getAll() }
        fun cardCount() = runBlocking { db.cardDao().getAllCards().size }
        fun orphans(): List<String> { val ids = allDecks().map { it.id }.toSet(); return allDecks().filter { it.parentId != null && it.parentId !in ids }.map { it.name } }
        fun groups(): List<DeckGroup> = runBlocking {
            val vm = DecksViewModel(decks, settings, bundle)
            withTimeoutOrNull(6_000) { vm.groups.first { it.isNotEmpty() } } ?: emptyList()
        }
        fun groupsDescribe(): String = groups().joinToString("; ") { g -> "${g.parent.name}[${g.children.joinToString(",") { it.name }}] total=${g.totalCards} due=${g.dueCount} new=${g.newCount}" }
        fun visibleNames(): Set<String> = groups().flatMap { listOf(it.parent.name) + it.children.map { c -> c.name } }.toSet()
    }

    /** L0 > L1 > L2 > L3 > L4, each with 2 due, 2 new, 1 learned card (5 cards, so 25 in total). */
    private fun chain(e: Env, depth: Int = 5): List<Long> {
        val ids = ArrayList<Long>()
        for (i in 0 until depth) { ids += e.deck("L$i", ids.lastOrNull()); e.fill(ids.last(), 2, 2, 1) }
        return ids
    }

    @Test
    fun diagnose() {
        section("1. How depth > 2 can enter the database (DAO / repository level)") {
            val e = Env(newDb(), settings)
            val ids = chain(e)
            log("createDeck(parentId = <a lesson>) accepted at depth 5: decks=${e.allDecks().map { "${it.name}->${it.parentId}" }}")
            log("DeckRepository has no depth check, no cycle check and no workspace check; DeckDao has no foreign key on parentId.")
        }
        section("2. Decks screen (real DecksViewModel) with a 5-level chain") {
            val e = Env(newDb(), settings); val ids = chain(e)
            log("groups = ${e.groupsDescribe()}")
            log("visible deck names = ${e.visibleNames()}  (L2, L3, L4 present? ${listOf("L2", "L3", "L4").map { it in e.visibleNames() }})")
            log("real totals: all 5 decks = ${e.cardCount()} cards; L0 group reports totalCards above")
        }
        section("3. Review queues (real ReviewRepository) with a 5-level chain; each deck has 2 due, 2 new, 1 learned") {
            val e = Env(newDb(), settings); val ids = chain(e)
            val l0 = runBlocking { e.review.buildQueue(ids[0], includeNew = true, respectDailyLimit = false) }
            val l1 = runBlocking { e.review.buildQueue(ids[1], includeNew = true, respectDailyLimit = false) }
            val l4 = runBlocking { e.review.buildQueue(ids[4], includeNew = true, respectDailyLimit = false) }
            val all = runBlocking { e.review.buildQueue(null, includeNew = true, respectDailyLimit = false) }
            log("study L0 (expected whole subtree = 10 due + 10 new): due=${l0.dueCount} new=${l0.newCount}")
            log("study L1 (expected 8 due + 8 new): due=${l1.dueCount} new=${l1.newCount}")
            log("study L4 (leaf, expected 2 + 2): due=${l4.dueCount} new=${l4.newCount}")
            log("study everything (global): due=${all.dueCount} new=${all.newCount}")
            log("Home counts (StatsRepository, pair 1): due=${runBlocking { e.stats.observeDueCountForPair(1L).first() }} new=${runBlocking { e.stats.observeNewCountForPair(1L).first() }} total=${runBlocking { e.stats.observeTotalCardsForPair(1L).first() }}")
        }
        section("4. Deletion semantics (isolated copies of the 5-level chain)") {
            run {
                val e = Env(newDb(), settings); val ids = chain(e)
                runBlocking { e.decks.deleteDeckAndChildren(e.decks.let { r -> runBlocking { r.getDeck(ids[0]) }!! }) }
                log("deleteDeckAndChildren(L0): decks left=${e.allDecks().map { it.name }}, cards left=${e.cardCount()} of 25, orphans=${e.orphans()}, visible on Decks screen=${e.visibleNames()}")
            }
            run {
                val e = Env(newDb(), settings); val ids = chain(e)
                runBlocking { e.decks.deleteDeck(runBlocking { e.decks.getDeck(ids[1]) }!!) }
                log("deleteDeck(L1, a lesson that has children): decks left=${e.allDecks().map { it.name }}, cards left=${e.cardCount()}, orphans=${e.orphans()}, visible=${e.visibleNames()}")
                val qAll = runBlocking { e.review.buildQueue(null, true, false) }
                log("   orphaned cards still in the global queue: due=${qAll.dueCount} new=${qAll.newCount}")
            }
            run {
                val e = Env(newDb(), settings); val ids = chain(e)
                runBlocking { e.decks.deleteDeckPromotingChildren(runBlocking { e.decks.getDeck(ids[0]) }!!) }
                log("deleteDeckPromotingChildren(L0): decks=${e.allDecks().map { "${it.name}->${it.parentId}" }}, orphans=${e.orphans()}, visible=${e.visibleNames()}")
            }
            log("decks.parentId has no foreign key; only cards.deckId has ON DELETE CASCADE, so deleting a deck removes its own cards but never its descendants.")
        }
        section("5. Cycles, self-parent and cross-workspace parents (what the database accepts)") {
            val e = Env(newDb(), settings)
            val a = e.deck("A"); val b = e.deck("B", a); e.fill(a, 1, 1, 0); e.fill(b, 1, 1, 0)
            runBlocking { e.db.deckDao().update(e.allDecks().first { it.id == a }.copy(parentId = b)) }
            log("A->B and then A.parentId=B accepted: ${e.allDecks().map { "${it.name}->${it.parentId}" }} (a cycle)")
            log("Decks screen with the cycle: visible=${e.visibleNames()} (neither is top-level)")
            val q = runBlocking { e.review.buildQueue(a, true, false) }
            log("study A with the cycle terminates: due=${q.dueCount} new=${q.newCount}")
            val e2 = Env(newDb(), settings); val s = e2.deck("S"); runBlocking { e2.db.deckDao().update(e2.allDecks().first().copy(parentId = s)) }
            log("self-parent accepted: ${e2.allDecks().map { "${it.name}->${it.parentId}" }}; visible=${e2.visibleNames()}")
            val e3 = Env(newDb(), settings); val p1 = e3.deck("PairOneParent", null, 1L); val c2 = e3.deck("PairTwoChild", p1, 2L)
            log("child in workspace 2 with a parent in workspace 1 accepted: ${e3.allDecks().map { "${it.name}(pair ${it.languagePairId})->${it.parentId}" }}")
        }
        section("6. Selective export and import of a 5-level subtree (real BundleRepository, two isolated databases)") {
            val src = Env(newDb(), settings); val ids = chain(src)
            val bundle = runBlocking { src.bundle.export(setOf(ids[0]), emptySet(), false, true) }
            log("export(L0): decks in file=${bundle.decks.map { it.name }}, parents=${bundle.decks.map { "${it.name}->${it.parentId}" }}")
            val dst = Env(newDb(), settings)
            val rep = runBlocking { dst.bundle.import(bundle, ImportSelection(bundle.decks.map { it.id }.toSet(), emptySet(), false)) }
            log("import into an empty database: $rep")
            log("imported hierarchy: ${dst.allDecks().map { "${it.name}->${dst.allDecks().firstOrNull { p -> p.id == it.parentId }?.name}" }}, cards=${dst.cardCount()}")
            val rep2 = runBlocking { dst.bundle.import(bundle, ImportSelection(bundle.decks.map { it.id }.toSet(), emptySet(), false)) }
            log("second import (re-import dedupes by parent + name): $rep2; decks now=${dst.allDecks().size}, cards=${dst.cardCount()}")
            log("Decks screen on the imported copy shows: ${dst.groupsDescribe()}")
        }
        section("7. Malformed and very deep imported hierarchies (isolated)") {
            fun bundleOf(decks: List<BundleDeck>) = SelectiveBundle(decks = decks)
            fun card(i: Int) = BundleCard(word = "w$i", meaning = "m")
            for (depth in listOf(500, 3000)) {
                val decks = (1..depth).map { BundleDeck(id = it.toLong(), parentId = if (it == 1) null else (it - 1).toLong(), name = "D$it", cards = listOf(card(it))) }
                val dst = Env(newDb(), settings)
                val t0 = System.nanoTime()
                try {
                    val rep = runBlocking { dst.bundle.import(bundleOf(decks), ImportSelection(decks.map { it.id }.toSet(), emptySet(), true)) }
                    log("import of a chain $depth levels deep: ${rep.decksCreated} decks, ${rep.cardsImported} cards in ${(System.nanoTime() - t0) / 1_000_000} ms")
                    val g = dst.groups()
                    log("   Decks screen groups=${g.size}; deepest visible level=${g.firstOrNull()?.let { 1 + (if (it.children.isNotEmpty()) 1 else 0) }}; decks stored=${dst.allDecks().size}")
                } catch (t: Throwable) { log("import of a chain $depth levels deep THROWS ${t::class.java.simpleName} after ${(System.nanoTime() - t0) / 1_000_000} ms") }
            }
            val cyc = listOf(BundleDeck(1, 2, "A", cards = listOf(card(1))), BundleDeck(2, 1, "B", cards = listOf(card(2))), BundleDeck(3, 3, "SelfParent", cards = listOf(card(3))))
            val d2 = Env(newDb(), settings)
            val rep = runBlocking { d2.bundle.import(bundleOf(cyc), ImportSelection(setOf(1L, 2L, 3L), emptySet(), true)) }
            log("import with a parent cycle and a self-parent: $rep; stored=${d2.allDecks().map { "${it.name}->${it.parentId}" }} (the importer breaks cycles)")
        }
        section("8. Recursion depth of the pure hierarchy helpers (stack safety), measured on threads with a stated stack size") {
            fun maxDepth(stackBytes: Long, attempt: (Int) -> Unit): String {
                var lo = 0; var hi = 400_000
                // largest n for which attempt(n) does not overflow (binary search on a fresh thread per probe)
                fun ok(n: Int): Boolean { var r = true; val t = Thread(null, { try { attempt(n) } catch (e: StackOverflowError) { r = false } }, "probe", stackBytes); t.start(); t.join(); return r }
                if (ok(hi)) return ">= $hi"
                while (lo < hi) { val mid = (lo + hi + 1) / 2; if (ok(mid)) lo = mid else hi = mid - 1 }
                return lo.toString()
            }
            val descendants = { n: Int -> descendantsOf((1..n).map { DeckRef(it.toLong(), if (it == 1) null else (it - 1).toLong()) }, setOf(1L)).size }
            val forest = { n: Int -> buildDeckForest((1..n).map { DeckLite(it.toLong(), "D$it", if (it == 1) null else (it - 1).toLong()) }, emptySet()).size }
            val subtree = { n: Int -> buildDeckForest((1..n).map { DeckLite(it.toLong(), "D$it", if (it == 1) null else (it - 1).toLong()) }, emptySet()).first().subtree.size }
            for (stack in listOf(256L * 1024, 1024L * 1024, 8L * 1024 * 1024)) {
                log("stack ${stack / 1024} KB: max chain depth before StackOverflowError: descendantsOf=${maxDepth(stack) { descendants(it) }}, buildDeckForest=${maxDepth(stack) { forest(it) }}, DeckNode.subtree=${maxDepth(stack) { subtree(it.coerceAtMost(3000)); forest(it) }}")
            }
            val t0 = System.nanoTime(); val big = (1..2000).map { DeckLite(it.toLong(), "D$it", if (it == 1) null else (it - 1).toLong()) }
            var res = "ok"; val th = Thread(null, { try { buildDeckForest(big, emptySet()).first().subtree.size } catch (e: StackOverflowError) { res = "StackOverflowError" } }, "p", 8L * 1024 * 1024); th.start(); th.join()
            log("subtree of a 2000-level chain (8 MB stack, quadratic list building): $res in ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
        section("10. SQLite capabilities for subtree queries (isolated Room database)") {
            val db = newDb()
            fun q(sql: String, vararg args: Any): List<List<String>> {
                val c = db.query(androidx.sqlite.db.SimpleSQLiteQuery(sql, arrayOf(*args)))
                val rows = ArrayList<List<String>>(); while (c.moveToNext()) rows += (0 until c.columnCount).map { c.getString(it) ?: "null" }; c.close(); return rows
            }
            log("sqlite_version = ${q("select sqlite_version()")[0][0]}")
            log("PRAGMA foreign_keys = ${q("PRAGMA foreign_keys")[0][0]} (Room turns it on)")
            val e = Env(db, settings)
            // a 5000-level chain plus a cycle and a cross-workspace link, inserted directly
            val now = e.now
            runBlocking {
                db.deckDao().insertAll((1..5000).map { DeckEntity(id = it.toLong(), name = "C$it", createdAt = now + it, languagePairId = 1L, parentId = if (it == 1) null else (it - 1).toLong()) })
                db.deckDao().insertAll(listOf(DeckEntity(id = 9001, name = "X", createdAt = now, languagePairId = 1L, parentId = 9002), DeckEntity(id = 9002, name = "Y", createdAt = now, languagePairId = 1L, parentId = 9001)))
            }
            val cte = "WITH RECURSIVE sub(id) AS (SELECT id FROM decks WHERE id = ? UNION SELECT d.id FROM decks d JOIN sub s ON d.parentId = s.id) SELECT COUNT(*) FROM sub"
            var t = System.nanoTime(); val n = q(cte, 1)[0][0]
            log("recursive CTE descendants of the root of a 5000-level chain = $n in ${(System.nanoTime() - t) / 1_000_000} ms (no stack involved)")
            t = System.nanoTime(); val c2 = q(cte, 9001)[0][0]
            log("recursive CTE from a deck inside a parent cycle terminates (UNION de-duplicates) = $c2 in ${(System.nanoTime() - t) / 1_000_000} ms")
            val depthSql = "WITH RECURSIVE sub(id, depth) AS (SELECT id, 0 FROM decks WHERE id = ? UNION SELECT d.id, s.depth + 1 FROM decks d JOIN sub s ON d.parentId = s.id WHERE s.depth < 100) SELECT COUNT(*), MAX(depth) FROM sub"
            log("recursive CTE with a depth guard of 100: ${q(depthSql, 1)[0]}")
            val big = "SELECT COUNT(*) FROM decks WHERE id IN (${(1..900).joinToString(",") { "?" }})"
            log("IN-list with 900 bound variables: ${runCatching { q(big, *(1..900).map { it.toLong() }.toTypedArray())[0][0] }.getOrElse { "FAILS: " + it.message?.take(80) }}")
            for (k in listOf(5_000, 40_000)) {
                val sql = "SELECT COUNT(*) FROM decks WHERE id IN (${(1..k).joinToString(",") { "?" }})"
                log("IN-list with $k bound variables: ${runCatching { q(sql, *(1..k).map { it.toLong() }.toTypedArray())[0][0] }.getOrElse { "FAILS: " + it.message?.take(80) }}")
            }
            // prototype of the recommended rebuilt table with ON DELETE CASCADE on parentId (isolated, throwaway)
            db.openHelper.writableDatabase.execSQL("CREATE TABLE proto (id INTEGER PRIMARY KEY, parentId INTEGER REFERENCES proto(id) ON DELETE CASCADE)")
            db.openHelper.writableDatabase.execSQL("INSERT INTO proto SELECT id, parentId FROM decks WHERE id <= 5000")
            t = System.nanoTime(); db.openHelper.writableDatabase.execSQL("DELETE FROM proto WHERE id = 1")
            log("prototype FK ON DELETE CASCADE: deleting the root of a 5000-level chain left ${q("SELECT COUNT(*) FROM proto")[0][0]} rows in ${(System.nanoTime() - t) / 1_000_000} ms")
            db.openHelper.writableDatabase.execSQL("CREATE TABLE proto2 (id INTEGER PRIMARY KEY, parentId INTEGER REFERENCES proto2(id) ON DELETE CASCADE)")
            log("prototype FK rejects a dangling parent: ${runCatching { db.openHelper.writableDatabase.execSQL("INSERT INTO proto2 VALUES (1, 99)"); "accepted" }.getOrElse { "rejected (${it::class.java.simpleName})" }}")
            log("prototype FK and a parent cycle: ${runCatching { db.openHelper.writableDatabase.execSQL("INSERT INTO proto2 VALUES (1, NULL)"); db.openHelper.writableDatabase.execSQL("INSERT INTO proto2 VALUES (2, 1)"); db.openHelper.writableDatabase.execSQL("UPDATE proto2 SET parentId = 2 WHERE id = 1"); "cycle accepted (a foreign key alone does not prevent cycles)" }.getOrElse { "rejected" }}")
        }
        section("9. Scale: query and queue time with many decks and cards (isolated)") {
            val e = Env(newDb(), settings)
            val roots = (1..40).map { e.deck("Root $it") }
            var count = 0
            roots.forEach { r -> var parent = r; repeat(8) { lvl -> val d = if (lvl == 0) r else e.deck("Sub $r-$lvl", parent); parent = d; e.fill(d, 10, 10, 30); count += 50 } }
            log("seeded ${e.allDecks().size} decks, $count cards")
            val t0 = System.nanoTime(); val stats = runBlocking { e.db.deckDao().observeDeckStats(e.now, 1L).first() }
            log("observeDeckStats: ${stats.size} rows in ${(System.nanoTime() - t0) / 1_000_000} ms")
            val t1 = System.nanoTime(); val q = runBlocking { e.review.buildQueue(null, true, false) }
            log("global buildQueue: due=${q.dueCount} new=${q.newCount} in ${(System.nanoTime() - t1) / 1_000_000} ms")
            val t2 = System.nanoTime(); val g = e.groups()
            log("Decks screen grouping: ${g.size} groups, visible decks=${g.sumOf { 1 + it.children.size }} of ${e.allDecks().size}, in ${(System.nanoTime() - t2) / 1_000_000} ms")
        }
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "diagnostics.txt").writeText(out.toString())
    }
}
