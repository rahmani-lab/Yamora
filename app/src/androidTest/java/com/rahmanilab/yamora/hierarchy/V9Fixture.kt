package com.rahmanilab.yamora.hierarchy

import androidx.sqlite.db.SupportSQLiteDatabase
import com.rahmanilab.yamora.testsupport.hasDeckParentKey
import com.rahmanilab.yamora.testsupport.withForeignKeysSuspended

/**
 * A representative **schema-v9** dataset written with raw SQL, so it can be loaded into a database that
 * `MigrationTestHelper` builds from the committed `app/schemas/…/9.json` — independent of the current entity
 * classes. B2.0 proves it is readable by today's code; B2.3 migrates it to v10 and compares before and after.
 *
 * Contents (all ids fixed):
 * * workspaces 1 and 2;
 * * workspace 1: a clean six-level chain 1›2›3›4›5›6 where deck 1 holds cards **and** sub-decks, a wide root 10 with
 *   children 11–13, and legacy-dirty decks: 20 (missing parent 999), 21 (its own parent), 22↔23 (a cycle) with 24 below
 *   it; deck 25 sits in workspace 2 under parent 1 (cross-workspace parent); 26 duplicates 2's name under the same parent;
 * * workspace 2: root 30;
 * * two cards per deck (one reviewed with a review log, one new), a tag on the first card of each deck, a card link,
 *   and reading books/chapters with soft deck references (one dangling).
 *
 * Since schema v10 (B2.3) the migration repairs the four malformed links ([REPAIRS]); [writeMigrated] writes the
 * dataset as the migration leaves it — what an upgraded user's database holds — and [write] still writes the legacy
 * links, on a v10 database with foreign-key enforcement suspended, for the tests that prove the repository stays safe on
 * data that bypassed the key.
 */
object V9Fixture {

    const val NOW = 1_765_000_000_000L

    /** `id to (parentId, workspace)` for every deck in the fixture. */
    val DECKS: Map<Long, Pair<Long?, Long>> = linkedMapOf(
        1L to (null to 1L), 2L to (1L to 1L), 3L to (2L to 1L), 4L to (3L to 1L), 5L to (4L to 1L), 6L to (5L to 1L),
        10L to (null to 1L), 11L to (10L to 1L), 12L to (10L to 1L), 13L to (10L to 1L),
        20L to (999L to 1L), 21L to (21L to 1L), 22L to (23L to 1L), 23L to (22L to 1L), 24L to (23L to 1L),
        25L to (1L to 2L), 26L to (1L to 1L),
        30L to (null to 2L)
    )

    const val CARDS_PER_DECK = 2

    /** The links the v9 → v10 repair removes: deck id → its stored (malformed) parent. */
    val REPAIRS: Map<Long, Long> = linkedMapOf(20L to 999L, 21L to 21L, 22L to 23L, 25L to 1L)

    /** [DECKS] as the v9 → v10 migration leaves them: the [REPAIRS] links removed, everything else as it was. */
    val MIGRATED: Map<Long, Pair<Long?, Long>> = DECKS.mapValues { (id, v) -> if (id in REPAIRS) null to v.second else v }

    /**
     * Writes the legacy v9 dataset, malformed links included. On a v10 database (which forbids the missing parent) the
     * write runs with foreign-key enforcement suspended: the result is a database the app could not have written.
     */
    fun write(db: SupportSQLiteDatabase) {
        if (db.hasDeckParentKey()) db.withForeignKeysSuspended { writeRows(db, DECKS) } else writeRows(db, DECKS)
    }

    /** Writes the dataset as the v9 → v10 migration leaves it (a v10 user's data); enforcement stays on. */
    fun writeMigrated(db: SupportSQLiteDatabase) = writeRows(db, MIGRATED)

    private fun writeRows(db: SupportSQLiteDatabase, decks: Map<Long, Pair<Long?, Long>>) {
        db.execSQL("INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES (1, 'fa', 'en', $NOW, 'Persian → English', 'LANGUAGE'), (2, 'de', 'en', $NOW, '', 'GENERAL')")
        for ((id, v) in decks) { // in MIGRATED every parent comes before its children: the v10 key holds row by row
            val (parent, ws) = v
            val name = if (id == 26L) "D2" else "D$id"
            db.execSQL(
                "INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES (?, ?, '', ?, ?, ?)",
                arrayOf<Any?>(id, name, NOW + id, ws, parent)
            )
        }
        db.execSQL("INSERT INTO tags (id, name) VALUES (1, 'fixture')")
        for (deck in DECKS.keys) {
            for (k in 0 until CARDS_PER_DECK) {
                val card = deck * 100 + k
                db.execSQL(
                    "INSERT INTO cards (id, deckId, cardType, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, " +
                        "examples, synonyms, antonyms, collocations, wordForms, notes, source, imageUri, languageCode, createdAt, updatedAt) " +
                        "VALUES (?, ?, 'VOCABULARY', ?, '', '', '', 'm', '', '[]', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', ?, ?)",
                    arrayOf<Any?>(card, deck, "w$card", NOW, NOW)
                )
                if (k == 0) {
                    db.execSQL(
                        "INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex, lastReviewedAt, difficulty, stability) " +
                            "VALUES (?, 'REVIEW', ?, 3, 1, 5, 2.4, 0, ?, 5.1, 12.5)",
                        arrayOf<Any?>(card, NOW - 3_600_000, NOW - 5 * 86_400_000L)
                    )
                    db.execSQL(
                        "INSERT INTO review_logs (cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays, responseTimeMillis) VALUES (?, 3, ?, 2, 5, 4200)",
                        arrayOf<Any?>(card, NOW - 5 * 86_400_000L)
                    )
                    db.execSQL("INSERT INTO card_tag_cross_ref (cardId, tagId) VALUES (?, 1)", arrayOf<Any?>(card))
                } else {
                    db.execSQL(
                        "INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex, lastReviewedAt, difficulty, stability) " +
                            "VALUES (?, 'NEW', ?, 0, 0, 0, 2.5, 0, NULL, NULL, NULL)",
                        arrayOf<Any?>(card, NOW)
                    )
                }
            }
        }
        db.execSQL("INSERT INTO card_links (cardId, linkedCardId) VALUES (100, 200), (200, 100)")
        db.execSQL("INSERT INTO reading_books (id, title, description, createdAt, updatedAt, deckId, workspaceId) VALUES (1, 'Book', '', $NOW, $NOW, 1, 1), (2, 'Lost deck', '', $NOW, $NOW, 999, 1)")
        db.execSQL("INSERT INTO reading_chapters (id, bookId, title, orderIndex, content, createdAt, updatedAt, deckId) VALUES (1, 1, 'Chapter 1', 0, 'text', $NOW, $NOW, 2)")
    }

    /** What [HierarchyIntegrityProbe] must report for this fixture under schema v9 (before any repair). */
    fun expected(report: HierarchyIntegrityProbe.Report): List<String> = expected(report, migrated = false)

    /** What [HierarchyIntegrityProbe] must report once the v9 → v10 migration has repaired this fixture. */
    fun expectedAfterMigration(report: HierarchyIntegrityProbe.Report): List<String> = expected(report, migrated = true)

    private fun expected(report: HierarchyIntegrityProbe.Report, migrated: Boolean): List<String> {
        val problems = ArrayList<String>()
        fun check(what: String, actual: Any?, want: Any?) { if (actual != want) problems += "$what: expected $want, got $actual" }
        check("decks", report.decks, DECKS.size)
        check("roots", report.roots, if (migrated) 3 + REPAIRS.size else 3)
        check("danglingParent", report.danglingParent, if (migrated) emptySet() else setOf(20L))
        check("selfParent", report.selfParent, if (migrated) emptySet() else setOf(21L))
        check("inCycle", report.inCycle, if (migrated) emptySet() else setOf(22L, 23L))
        check("crossWorkspaceParent", report.crossWorkspaceParent, if (migrated) emptySet() else setOf(25L))
        check("unreachableFromRoot", report.unreachableFromRoot, if (migrated) emptySet() else setOf(21L, 22L, 23L, 24L))
        check("maxDepth", report.maxDepth, 5)
        check("cards", report.rows["cards"], DECKS.size * CARDS_PER_DECK)
        check("card_schedule", report.rows["card_schedule"], DECKS.size * CARDS_PER_DECK)
        check("review_logs", report.rows["review_logs"], DECKS.size)
        check("card_tag_cross_ref", report.rows["card_tag_cross_ref"], DECKS.size)
        check("card_links", report.rows["card_links"], 2)
        check("reading_books", report.rows["reading_books"], 2)
        check("reading_chapters", report.rows["reading_chapters"], 1)
        check("readingDanglingDeckRefs", report.readingDanglingDeckRefs, 1)
        return problems
    }
}
