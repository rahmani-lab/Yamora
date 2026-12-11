package com.rahmanilab.yamora.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * A **clean, realistic schema-v9 database** written with raw SQL (independent of today's entity classes): what a Yamora
 * user's data looks like before B2.3, with nothing to repair.
 *
 * * three workspaces: Persian → English, English → German, and a General one;
 * * books with lessons (today's two levels), a four-level hierarchy (possible through a bundle import), a deck holding
 *   both cards and sub-decks, and two legacy sibling decks with the same name;
 * * cards with every field filled (examples, synonyms, word forms, notes, source, image, both card types), SM-2 and
 *   FSRS schedules, review history, several tags, card links, reading books and chapters linked to decks, and
 *   dictionary-cache rows;
 * * a deleted deck ([HIGHEST_DECK_ID_EVER]), so `sqlite_sequence` is above the highest remaining id.
 */
internal object RealisticV9 {

    const val BOOK = 1L
    const val HIGHEST_DECK_ID_EVER = 60L

    fun write(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES " +
                "(1, 'fa', 'en', 100, 'Persian → English', 'LANGUAGE'), (2, 'en', 'de', 200, '', 'LANGUAGE'), (3, 'en', 'en', 300, 'Biology', 'GENERAL')"
        )
        val decks = listOf(
            // id, name, description, workspace, parent
            arrayOf<Any?>(1L, "IELTS Book", "Cambridge 17", 1L, null),
            arrayOf<Any?>(2L, "Unit 1", "Travel", 1L, 1L),
            arrayOf<Any?>(3L, "Unit 1", "Legacy duplicate name", 1L, 1L),
            arrayOf<Any?>(4L, "Unit 2", "", 1L, 1L),
            arrayOf<Any?>(5L, "Phrasal verbs", "loose deck", 1L, null),
            arrayOf<Any?>(10L, "Deutsch A1", "", 2L, null),
            arrayOf<Any?>(11L, "Lektion 1", "", 2L, 10L),
            arrayOf<Any?>(20L, "Biology", "", 3L, null),
            arrayOf<Any?>(21L, "Cells", "", 3L, 20L),
            arrayOf<Any?>(22L, "Organelles", "", 3L, 21L),
            arrayOf<Any?>(23L, "Mitochondria", "deepest", 3L, 22L)
        )
        for (d in decks) {
            db.execSQL("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES (?, ?, ?, ?, ?, ?)", arrayOf(d[0], d[1], d[2], 1_000L + d[0] as Long, d[3], d[4]))
        }
        // A deck that was created and deleted: its id must never be handed out again.
        db.execSQL("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES ($HIGHEST_DECK_ID_EVER, 'Deleted', '', 1, 1, NULL)")
        db.execSQL("DELETE FROM decks WHERE id = $HIGHEST_DECK_ID_EVER")

        val cards = listOf(
            // id, deck, type, word, meaning
            arrayOf<Any?>(100L, 1L, "VOCABULARY", "resilient", "مقاوم"),
            arrayOf<Any?>(101L, 2L, "VOCABULARY", "itinerary", "برنامه سفر"),
            arrayOf<Any?>(102L, 3L, "VOCABULARY", "layover", "توقف کوتاه"),
            arrayOf<Any?>(103L, 4L, "FREEFORM", "Present perfect: have + past participle", "Used for experiences"),
            arrayOf<Any?>(104L, 5L, "VOCABULARY", "give up", "دست کشیدن"),
            arrayOf<Any?>(110L, 11L, "VOCABULARY", "der Bahnhof", "station"),
            arrayOf<Any?>(120L, 20L, "FREEFORM", "What is a cell?", "The basic unit of life"),
            arrayOf<Any?>(123L, 23L, "VOCABULARY", "ATP", "adenosine triphosphate")
        )
        for (c in cards) {
            db.execSQL(
                "INSERT INTO cards (id, deckId, cardType, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, " +
                    "collocations, wordForms, notes, source, imageUri, languageCode, createdAt, updatedAt) VALUES (?, ?, ?, ?, 'adjective', '/rɪˈzɪl.jənt/', 'ri-ZIL-yent', ?, " +
                    "'able to recover', '[{\"text\":\"She is resilient.\",\"translation\":\"او مقاوم است.\"}]', '[\"tough\",\"hardy\"]', '[\"fragile\"]', '[\"resilient economy\"]', " +
                    "'[{\"label\":\"noun\",\"form\":\"resilience\"}]', 'note ✓', 'Cambridge 17, p. 12', 'content://media/external/images/7', 'en-GB', 5000, 6000)",
                c
            )
        }
        db.execSQL(
            "INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex, lastReviewedAt, difficulty, stability) VALUES " +
                "(100, 'REVIEW', 9000, 5, 1, 21, 2.36, 0, 7000, 4.75, 33.2), (101, 'LEARNING', 8000, 0, 0, 0, 2.5, 1, 7500, NULL, NULL), " +
                "(102, 'NEW', 5000, 0, 0, 0, 2.5, 0, NULL, NULL, NULL), (103, 'RELEARNING', 8100, 3, 2, 1, 1.3, 0, 7900, 8.1, 2.5), " +
                "(110, 'REVIEW', 9100, 2, 0, 6, 2.6, 0, 7100, NULL, NULL), (123, 'REVIEW', 9200, 1, 0, 1, 2.5, 0, 7200, 5.0, 1.0)"
        )
        db.execSQL(
            "INSERT INTO review_logs (id, cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays, responseTimeMillis) VALUES " +
                "(1, 100, 3, 6000, 0, 1, 5300), (2, 100, 4, 6500, 1, 6, NULL), (3, 100, 1, 7000, 6, 1, 12000), (4, 103, 2, 7900, 4, 1, 800)"
        )
        db.execSQL("INSERT INTO tags (id, name) VALUES (1, 'IELTS'), (2, 'verb'), (3, 'Verb')")
        db.execSQL("INSERT INTO card_tag_cross_ref (cardId, tagId) VALUES (100, 1), (101, 1), (104, 2), (104, 3)")
        db.execSQL("INSERT INTO card_links (cardId, linkedCardId) VALUES (101, 102), (102, 101), (120, 123)")
        db.execSQL(
            "INSERT INTO reading_books (id, title, description, createdAt, updatedAt, deckId, workspaceId) VALUES " +
                "(1, 'The Old Man and the Sea', 'Hemingway', 100, 200, 1, 1), (2, 'Kafka', '', 100, 100, NULL, 2)"
        )
        db.execSQL(
            "INSERT INTO reading_chapters (id, bookId, title, orderIndex, content, createdAt, updatedAt, deckId) VALUES " +
                "(1, 1, 'Day one', 0, 'He was an old man…', 100, 100, 2), (2, 1, 'Day two', 1, '…', 100, 100, 4), (3, 2, 'Kapitel 1', 0, 'Als Gregor…', 100, 100, NULL)"
        )
        db.execSQL(
            "INSERT INTO dictionary_cache (id, normalizedWord, normalizedPos, sourceLanguage, targetLanguage, word, partOfSpeech, phonetic, meaning, definition, examples, synonyms, cachedAt) VALUES " +
                "(1, 'resilient', 'adjective', 'en', 'fa', 'resilient', 'adjective', '', 'مقاوم', 'able to recover', '[]', '[]', 4000)"
        )
    }
}
