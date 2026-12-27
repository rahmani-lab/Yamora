package com.rahmanilab.yamora.ui.decks.tree

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex

/**
 * B2.4a measurement harness for the **actual** Kotlin implementation ([DeckTreeModel], [DeckSearchIndex]). The same file
 * exists in `test` (desktop JVM) and `androidTest` (API 26 / API 36 emulators, logged as `YamoraTestMetrics`), so both
 * measure identical workloads. Figures are wall-clock medians of several runs after warm-up; memory is the retained heap
 * of the built index (used heap after GC, before minus after dropping it), an approximation.
 */
object DeckPresentationBench {

    class Shape(val label: String, val stats: List<DeckStats>, val expandAll: Boolean = true, val queries: List<String>, val labels: List<String> = queries)

    private fun s(id: Long, parent: Long?, name: String, total: Int = 3) =
        DeckStats(id, name, "", -id, 1L, parent, total, 1, 1, 1)

    fun shapes(): List<Shape> = listOf(
        Shape("small, 40 decks in 8 groups", (1L..40L).map { s(it, if (it % 5 == 1L) null else it - (it - 1) % 5, "Deck $it" + if (it % 7 == 0L) " Vocabulary" else "") },
            queries = listOf("vocab", "deck 1", "zzx")),
        Shape("flat, 5,000 top-level decks", (1L..5_000L).map { s(it, null, "Deck $it" + if (it % 50 == 0L) " Vocabulary" else "") },
            queries = listOf("vocab", "deck 49", "zzx")),
        Shape("chain, 10,000 levels", (1L..10_000L).map { s(it, if (it == 1L) null else it - 1, "Level $it" + if (it % 100 == 0L) " Vocabulary" else "") },
            queries = listOf("vocabulary", "level 1 level 9999 vocabulary", "zzx")),
        Shape("wide, 50,000 sub-decks of one deck", listOf(s(1, null, "Root")) + (2L..50_001L).map { s(it, 1, "Deck $it" + if (it % 97 == 0L) " Vocabulary" else "") },
            queries = listOf("vocab", "root vocab", "deck 4")),
        Shape("mixed, 20,000 (branching 5)", (1L..20_000L).map { s(it, if (it == 1L) null else (it - 2) / 5 + 1, "Unit $it" + if (it % 40 == 0L) " Vocabulary" else "") },
            queries = listOf("vocab", "unit 1 vocab", "unit")),
        Shape("duplicates, 2,000 identical siblings", listOf(s(1, null, "Unit 2")) + (2L..2_001L).map { s(it, 1, "Vocabulary") },
            queries = listOf("vocabulary", "unit 2 vocabulary")),
        Shape("Persian, 5,000 (Arabic and Persian letter forms)", (1L..5_000L).map { s(it, if (it <= 50) null else (it - 1) % 50 + 1, if (it % 2 == 0L) "واژگان كتاب $it" else "واژگان کتاب ي $it") },
            queries = listOf("کتاب", "واژگان كتاب", "ی"), labels = listOf("Persian kaf form", "two terms, Arabic kaf", "Persian yeh vs Arabic yeh")),
        // B2.4e: the §8 target "a 100-level chain plus 2,000 siblings, first presentation ≤ 50 ms" (deep and wide in
        // one tree): a 100-level chain whose top deck also holds 2,000 sibling sub-decks.
        Shape(CHAIN_AND_SIBLINGS, (1L..100L).map { s(it, if (it == 1L) null else it - 1, "Level $it") } +
            (101L..2_100L).map { s(it, 1, "Lesson $it" + if (it % 50 == 0L) " Vocabulary" else "") },
            queries = listOf("vocab", "level 1 lesson", "zzx")),
    )

    const val CHAIN_AND_SIBLINGS = "chain of 100 levels plus 2,000 siblings"

    /** The first presentation: the model of a new snapshot and its rows, as the screen first shows them. */
    const val FIRST_COLLAPSED = "first presentation, collapsed (model build + rows)"
    const val FIRST_EXPANDED = "first presentation, all expanded (model build + rows)"

    data class Result(val label: String, val decks: Int, val metrics: LinkedHashMap<String, String>)

    private fun used(): Long {
        val r = Runtime.getRuntime()
        repeat(3) { System.gc(); Thread.sleep(20) }
        return r.totalMemory() - r.freeMemory()
    }

    private inline fun median(runs: Int, block: () -> Unit): Double {
        val t = DoubleArray(runs)
        for (i in 0 until runs) {
            val start = System.nanoTime()
            block()
            t[i] = (System.nanoTime() - start) / 1e6
        }
        t.sort()
        return t[runs / 2]
    }

    private fun ms(v: Double) = String.format("%.2f ms", v)

    fun run(shape: Shape, runs: Int = 5): Result {
        val m = LinkedHashMap<String, String>()
        val ws = 1L
        lateinit var model: DeckTreeModel
        m["model build (forest + roll-up)"] = ms(median(runs) { model = DeckTreeModel.build(shape.stats, ws, emptySet()) })
        val ids = shape.stats.map { it.id }
        val all = ids.toSet()
        m[FIRST_COLLAPSED] = ms(median(runs) { DeckTreeModel.build(shape.stats, ws, emptySet()).rows(emptySet()) })
        m[FIRST_EXPANDED] = ms(median(runs) { DeckTreeModel.build(shape.stats, ws, emptySet()).rows(all) })
        var rows = 0
        m["rows, all expanded"] = ms(median(runs) { rows = model.rows(all).size })
        m["visible rows"] = rows.toString()
        val oneLess = all - shape.stats.first().id
        m["rows after collapsing the first deck"] = ms(median(runs) { model.rows(oneLess) })
        m["rows, collapsed"] = ms(median(runs) { model.rows(emptySet()) })
        // repeated expand / collapse of one deck (10 toggles)
        val parentOfMany = shape.stats.groupBy { it.parentId }.maxByOrNull { it.value.size }?.key ?: shape.stats.first().id
        m["10 expand/collapse toggles"] = ms(median(runs) { var e: Set<Long> = emptySet(); repeat(10) { e = if (parentOfMany in e) e - parentOfMany else e + parentOfMany; model.rows(e) } })

        val before = used()
        var index: DeckSearchIndex? = DeckSearchIndex.build(model.forest(), ws)
        val after = used()
        m["search index retained heap"] = "${((after - before).coerceAtLeast(0)) / 1024} KB"
        m["search index build"] = ms(median(runs) { index = DeckSearchIndex.build(model.forest(), ws) })
        val idx = index!!
        for ((k, q) in shape.queries.withIndex()) {
            var count = 0
            val t = median(runs) { count = idx.search(q).count }
            m["search \"${shape.labels[k]}\""] = "${ms(t)} ($count matches)"
        }
        val r = idx.search(shape.queries.first())
        m["200 display paths + highlights"] = ms(median(runs) { for (id in r.page(0)) { idx.displayPath(id); idx.highlights(id, r.terms) } })
        m["page beyond 200 (all pages)"] = ms(median(runs) { var from = 0; while (from < r.count) { r.page(from).forEach { idx.displayPath(it) }; from += 200 } })
        val deepest = ids.maxByOrNull { idx.depthOf(it) }!!
        var chars = 0
        m["full path of the deepest deck"] = "${ms(median(runs) { chars = idx.fullPath(deepest).sumOf { it.length } })} (depth ${idx.depthOf(deepest)}, $chars chars)"
        index = null
        return Result(shape.label, shape.stats.size, m)
    }

    fun format(r: Result): String = "${r.label} (${r.decks} decks): " + r.metrics.entries.joinToString("; ") { "${it.key} ${it.value}" }
}
