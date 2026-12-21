package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass

/**
 * Fixed sample collections for the Decks screen's UI tests and screenshots (B2.4b), shaped like the B2.4 mockup
 * scenarios (`docs/design/previews/b24/`). Each deck is given its **own** counts; the screen state is built through the
 * real [DeckTreeModel] and [decksReadyState], so every figure on screen is rolled up as in the app.
 */
object DecksSamples {

    const val WS = 1L

    /** A deck with its own cards (total, new, due, learned), its sub-decks, and whether it is excluded. */
    class D(
        val name: String,
        val total: Int = 0,
        val new: Int = 0,
        val due: Int = 0,
        val learned: Int = 0,
        val excluded: Boolean = false,
        val kids: List<D> = emptyList()
    )

    class Collection(val roots: List<D>) {
        val stats = ArrayList<DeckStats>()
        val excluded = HashSet<Long>()
        private val ids = HashMap<String, Long>()

        init {
            var next = 1L
            // Pre-order ids; createdAt = -id keeps the listed order under "newest first".
            fun add(d: D, parent: Long?) {
                val id = next++
                ids[d.name] = id
                stats += DeckStats(id, d.name, "", -id, WS, parent, d.total, d.new, d.due, d.learned)
                if (d.excluded) excluded += id
                d.kids.forEach { add(it, id) }
            }
            roots.forEach { add(it, null) }
        }

        fun id(name: String): Long = ids.getValue(name)

        /** What the global session would offer: the decks not excluded (per deck), new cards capped by [remainingNew]. */
        fun eligibleToday(remainingNew: Int?): TodayReview? {
            if (remainingNew == null) return null
            val included = stats.filter { it.id !in excluded }
            return TodayReview(included.sumOf { it.dueCount }, minOf(included.sumOf { it.newCount }, remainingNew))
        }

        val model: DeckTreeModel get() = DeckTreeModel.build(stats, WS, excluded)

        fun state(
            expanded: Set<String> = emptySet(),
            expandAll: Boolean = false,
            fontClass: FontClass = FontClass.NORMAL,
            workspace: String = "Persian → English",
            mode: WorkspaceMode = WorkspaceMode.LANGUAGE,
            limit: Int = 20,
            remainingNew: Int? = 20,
            today: TodayReview? = eligibleToday(remainingNew)
        ): DecksUiState.Ready {
            val m = model
            val ids = if (expandAll) m.parentIds().toSet() else expanded.map { id(it) }.toSet()
            return decksReadyState(m, epoch = 0, expanded = ids, fontClass = fontClass, workspaceName = workspace, mode = mode, today = today, dailyNewLimit = limit, remainingNewToday = remainingNew)
        }

        /** The list in search mode (B2.4d) for [query], [pages] pages rendered, built like the app does. */
        fun searchState(query: String, pages: Int = 1, fontClass: FontClass = FontClass.NORMAL, workspace: String = "Persian → English"): DecksUiState.Ready {
            val base = state(fontClass = fontClass, workspace = workspace)
            val m = model
            val index = DeckSearchIndex.build(m.forest(), WS)
            return base.copy(search = deckSearchUi(m, index, index.search(query), pages))
        }

        /** A deck's whole path (the full-path dialog), as the ViewModel serves it. */
        fun fullPath(deckId: Long): List<String> = DeckSearchIndex.build(model.forest(), WS).fullPath(deckId)

        /** [deck]'s focused view (B2.4c), built like the list's state. */
        fun focusState(
            deck: String,
            expanded: Set<String> = emptySet(),
            expandAll: Boolean = false,
            fontClass: FontClass = FontClass.NORMAL,
            remainingNew: Int? = 20
        ): DecksUiState.Ready {
            val m = model
            val ids = if (expandAll) m.parentIds().toSet() else expanded.map { id(it) }.toSet()
            return decksReadyState(
                m, epoch = 0, expanded = ids, fontClass = fontClass, workspaceName = "Persian → English", mode = WorkspaceMode.LANGUAGE,
                today = eligibleToday(remainingNew), dailyNewLimit = 20, remainingNewToday = remainingNew, focusDeckId = id(deck)
            )
        }
    }

    /** A. A simple collection: top-level decks only. */
    val simple = Collection(
        listOf(
            D("Everyday phrases", 120, 14, 9, 80),
            D("Verbs", 86, 12, 4, 61),
            D("Travel", 64, 0, 3, 64),
            D("Numbers and time", 40, 20, 0, 0)
        )
    )

    /** B. A nested collection with a mixed deck (cards of its own and sub-decks). */
    val nested = Collection(
        listOf(
            D(
                "Go for it! B1", 12, 2, 3, 6,
                kids = listOf(
                    D("Unit 1", 0, kids = listOf(D("Vocabulary", 48, 6, 7, 30), D("Grammar", 22, 4, 2, 12))),
                    D("Unit 2", 44, 10, 5, 20),
                    D("Unit 3", 44, 14, 4, 16)
                )
            ),
            D("Everyday English", 90, 11, 0, 79),
            D(
                "IELTS Writing", 0,
                kids = listOf(D("Task 1", 30, 4, 2, 20), D("Task 2", 26, 6, 4, 10), D("Linking words", 40, 0, 0, 40))
            ),
            D("Phrasal verbs", 60, 8, 6, 30)
        )
    )

    /** The same collection with Persian names (RTL screenshots). */
    val nestedFa = Collection(
        listOf(
            D(
                "Go for it! B1", 12, 2, 3, 6,
                kids = listOf(
                    D("واحد ۱", 0, kids = listOf(D("واژگان", 48, 6, 7, 30), D("دستور زبان", 22, 4, 2, 12))),
                    D("واحد ۲", 44, 10, 5, 20),
                    D("واحد ۳", 44, 14, 4, 16)
                )
            ),
            D("انگلیسی روزمره", 90, 11, 0, 79),
            D(
                "رایتینگ آیلتس", 0,
                kids = listOf(D("تسک ۱", 30, 4, 2, 20), D("تسک ۲", 26, 6, 4, 10), D("کلمات ربط", 40, 0, 0, 40))
            ),
            D("افعال عبارتی", 60, 8, 6, 30)
        )
    )

    /** C. A deep hierarchy (8 levels): bounded indentation, drill-in beyond the limit. */
    val deep = Collection(
        listOf(
            D(
                "University", 0,
                kids = listOf(
                    D(
                        "Artificial intelligence", 10, 2, 1, 5,
                        kids = listOf(
                            D(
                                "Mathematics", 0,
                                kids = listOf(
                                    D(
                                        "Linear algebra", 24, 4, 3, 12,
                                        kids = listOf(
                                            D(
                                                "Spectral theory", 8, 1, 1, 4,
                                                kids = listOf(
                                                    D("Eigenvalues", 16, 3, 2, 6, kids = listOf(D("Proofs", 12, 2, 1, 4, kids = listOf(D("Exercises", 20, 5, 3, 6)))))
                                                )
                                            )
                                        )
                                    ),
                                    D("Probability", 30, 6, 2, 14)
                                )
                            ),
                            D("Machine learning", 42, 8, 6, 20)
                        )
                    )
                )
            ),
            D("My words", 55, 5, 4, 40)
        )
    )

    /** E. Learning and eligibility: due and new, partly and fully learned, excluded, empty, mixed, partly excluded. */
    val eligibility = Collection(
        listOf(
            D("Due and new", 40, 10, 8, 12),
            D("Half learned", 50, 0, 3, 25),
            D("Fully learned", 30, 0, 0, 30),
            D("Out of daily review", 36, 6, 5, 14, excluded = true),
            D("Empty deck"),
            D("Cards and sub-decks", 14, 2, 1, 9, kids = listOf(D("Part A", 20, 1, 2, 12), D("Part B", 16, 0, 3, 10))),
            D("Partly excluded", 0, kids = listOf(D("Included part", 18, 4, 2, 6), D("Excluded part", 22, 3, 3, 8, excluded = true)))
        )
    )

    val empty = Collection(emptyList())

    /**
     * Search (B2.4d): identical names under different parents (Vocabulary under Unit 1, Unit 2 and IELTS), identical
     * siblings (IELTS › Vocabulary twice), a deep path, an excluded deck. Names repeat, so look rows up by result, not
     * by [Collection.id] (which keeps the last deck of a name).
     */
    val searchable = Collection(
        listOf(
            D(
                "Go for it! B1", 12, 2, 3, 6,
                kids = listOf(
                    D("Unit 1", 0, kids = listOf(D("Vocabulary", 48, 6, 7, 30), D("Grammar", 22, 4, 2, 12))),
                    D("Unit 2", 44, 10, 5, 20, kids = listOf(D("Vocabulary", 20, 3, 2, 8)))
                )
            ),
            D("IELTS Writing", 0, kids = listOf(D("Vocabulary", 30, 4, 2, 20), D("Vocabulary", 26, 6, 4, 10, excluded = true), D("Linking words", 40, 0, 0, 40))),
            D(
                "University", 0,
                kids = listOf(
                    D(
                        "Artificial intelligence", 10, 2, 1, 5,
                        kids = listOf(D("Mathematics", 0, kids = listOf(D("Linear algebra", 24, 4, 3, 12, kids = listOf(D("Spectral theory", 8, 1, 1, 4, kids = listOf(D("Eigen vocabulary", 16, 3, 2, 6)))))))))
                )
            ),
            D("Phrasal verbs", 60, 8, 6, 30)
        )
    )

    /** More than 200 matches for "lesson": 250 lessons under "Lessons". */
    val lessons = Collection(listOf(D("Lessons", 0, kids = (1..250).map { D("Lesson %03d".format(it), 4, 1, 1, 2) })))

    /** Persian names for search in RTL: Arabic letter forms and the zero-width non-joiner. */
    val searchableFa = Collection(
        listOf(
            D("كتاب فارسي", 10, 2, 2, 4, kids = listOf(D("واژه‌های پایه", 30, 4, 3, 12), D("دستور زبان", 22, 4, 2, 12))),
            D("رایتینگ آیلتس", 0, kids = listOf(D("واژگان", 30, 4, 2, 20), D("واژگان", 26, 6, 4, 10)))
        )
    )
}
