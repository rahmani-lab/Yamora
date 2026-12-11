package com.rahmanilab.yamora.migration

import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.Migration9To10
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.migration.MigrationTestSupport.EXPECTED_DECK_KEY
import com.rahmanilab.yamora.migration.MigrationTestSupport.committedIdentityHash
import com.rahmanilab.yamora.migration.MigrationTestSupport.ctx
import com.rahmanilab.yamora.migration.MigrationTestSupport.deckKeys
import com.rahmanilab.yamora.migration.MigrationTestSupport.foreignKeyViolations
import com.rahmanilab.yamora.migration.MigrationTestSupport.integrity
import com.rahmanilab.yamora.migration.MigrationTestSupport.openAsTheApp
import com.rahmanilab.yamora.migration.MigrationTestSupport.sequences
import com.rahmanilab.yamora.migration.MigrationTestSupport.storedIdentityHash
import com.rahmanilab.yamora.testsupport.deckParentKeyRefusesAMissingParent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The supported historical chain v1b → v10** (`HISTORICAL_DATABASE_VERSIONS.md` §5): a Lexico v1b database is opened
 * through the real app configuration, so every migration 1 → 2 → … → 9 → 10 runs in order and Room validates the result
 * against the v10 schema. All v1b data must arrive unchanged (plus the defaults the migrations add).
 *
 * **Provenance of the v1b schema.** No v1 schema was ever exported (`HISTORICAL_DATABASE_VERSIONS.md` §1), and the v1
 * toolchain cannot be built in this environment, so [V1B_SCHEMA] is **reconstructed from the entity sources at commit
 * `43fc869`** ("Make the meaning field language-neutral"; `DeckEntity`, `CardEntity`, `CardScheduleEntity`,
 * `ReviewLogEntity`, `TagEntity`, `CardTagCrossRef`, `LexicoDatabase` version 1) by Room's own rules for `createSql`
 * (field order, affinities, NOT NULL for non-null Kotlin types, AUTOINCREMENT for generated keys, foreign keys,
 * indices) — the tables shared with v9 are character for character the committed `9.json`. It is **not** a build
 * export; replacing it with one from a v1b build is a recorded follow-up. Lexico **v1a** (`persianMeaning`) is not on
 * any database migration path (a different application id); it is supported as a backup source (`LexicoV1aDeviceTest`).
 */
@RunWith(AndroidJUnit4::class)
class HistoricalMigrationChainTest {

    private val name = "b23-chain-v1b.db"

    @After
    fun cleanUp() {
        ctx.deleteDatabase(name)
    }

    private fun rows(db: SupportSQLiteDatabase, sql: String): List<String> = db.query(sql).use { c ->
        buildList {
            while (c.moveToNext()) add((0 until c.columnCount).joinToString(" | ") { i -> if (c.isNull(i)) "NULL" else c.getString(i) })
        }
    }

    private fun rows(db: SQLiteDatabase, sql: String): List<String> = db.rawQuery(sql, null).use { c ->
        buildList {
            while (c.moveToNext()) add((0 until c.columnCount).joinToString(" | ") { i -> if (c.isNull(i)) "NULL" else c.getString(i) })
        }
    }

    @Test
    fun aLexicoV1bDatabaseMigratesThroughEveryVersionToV10WithItsDataIntact() {
        check(name != YamoraDatabase.DATABASE_NAME)
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val queries = mapOf(
            "decks" to "SELECT id, name, description, createdAt FROM decks ORDER BY id",
            "cards" to "SELECT id, deckId, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, " +
                "collocations, notes, source, imageUri, languageCode, createdAt, updatedAt FROM cards ORDER BY id",
            "card_schedule" to "SELECT * FROM card_schedule ORDER BY cardId",
            "review_logs" to "SELECT * FROM review_logs ORDER BY id",
            "tags" to "SELECT * FROM tags ORDER BY id",
            "card_tag_cross_ref" to "SELECT * FROM card_tag_cross_ref ORDER BY cardId, tagId"
        )
        val (before, sequenceBefore) = SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
            V1B_SCHEMA.forEach { v1.execSQL(it) }
            writeV1bData(v1)
            v1.version = 1
            queries.mapValues { (_, q) -> rows(v1, q) } to
                v1.rawQuery("SELECT seq FROM sqlite_sequence WHERE name = 'decks'", null).use { it.moveToFirst(); it.getLong(0) }
        }
        assertEquals("the deleted deck's id is the high-water mark", 9L, sequenceBefore)

        var report: Migration9To10.Report? = null
        val room = openAsTheApp(name, Migration9To10(report = { report = it }))
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(10, db.version)
            assertEquals(committedIdentityHash(10), storedIdentityHash(db))
            assertEquals(EXPECTED_DECK_KEY, deckKeys(db))
            assertTrue("the parent key refuses a missing parent", db.deckParentKeyRefusesAMissingParent())
            assertEquals(0, foreignKeyViolations(db))
            assertEquals("ok", integrity(db))
            for ((table, q) in queries) assertEquals("$table: every v1b row and column unchanged", before.getValue(table), rows(db, q))
            // What the migrations added.
            assertEquals(listOf("1 | fa | en | LANGUAGE"), rows(db, "SELECT id, sourceCode, targetCode, mode FROM language_pairs"))
            assertEquals(List(3) { "1 | NULL" }, rows(db, "SELECT languagePairId, parentId FROM decks"))
            assertEquals(List(4) { "VOCABULARY | " }, rows(db, "SELECT cardType, wordForms FROM cards"))
            assertEquals("v1 had no hierarchy: nothing to repair", 0, report!!.changes.size)
            assertEquals("the deleted deck's id is still never reused", sequenceBefore, sequences(db)["decks"])
            runBlocking {
                val cards = room.cardDao().getAllWithDetails()
                assertEquals(4, cards.size)
                val first = cards.single { it.card.id == 1L }.card
                assertEquals("v1b examples are read by today's converters", listOf("She is resilient."), first.examples.map { it.text })
                assertEquals(listOf("tough", "hardy"), first.synonyms)
                assertEquals(listOf("verb"), cards.single { it.card.id == 1L }.tags.map { it.name })
                assertEquals(3, room.reviewLogDao().getAll().size)
                assertTrue(room.deckDao().getAll().all { it.parentId == null })
            }
        } finally {
            room.close()
        }
    }

    private fun writeV1bData(db: SQLiteDatabase) {
        db.execSQL("INSERT INTO decks (id, name, description, createdAt) VALUES (1, 'IELTS', 'Cambridge', 10), (2, 'Travel', '', 20), (3, 'Verbs', 'ü', 30), (9, 'Deleted', '', 90)")
        db.execSQL("DELETE FROM decks WHERE id = 9")
        val card = "INSERT INTO cards (id, deckId, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, " +
            "collocations, notes, source, imageUri, languageCode, createdAt, updatedAt) VALUES "
        db.execSQL(
            card + "(1, 1, 'resilient', 'adjective', '/rɪˈzɪl.jənt/', 'ri-ZIL-yent', 'مقاوم', 'able to recover', '[{\"text\":\"She is resilient.\",\"translation\":\"او مقاوم است.\"}]', " +
                "'[\"tough\",\"hardy\"]', '[\"fragile\"]', '[]', 'note', 'book', 'content://image/1', 'en-GB', 100, 200), " +
                "(2, 1, 'abandon', 'verb', '', '', 'رها کردن', '', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', 101, 101), " +
                "(3, 2, 'itinerary', 'noun', '', '', 'برنامه سفر', '', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', 102, 102), " +
                "(4, 3, 'give up', 'phrasal verb', '', '', 'دست کشیدن', '', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', 103, 103)"
        )
        db.execSQL(
            "INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex, lastReviewedAt, difficulty, stability) VALUES " +
                "(1, 'REVIEW', 500, 3, 1, 7, 2.3, 0, 400, NULL, NULL), (2, 'NEW', 101, 0, 0, 0, 2.5, 0, NULL, NULL, NULL), (3, 'LEARNING', 300, 0, 0, 0, 2.5, 1, 250, NULL, NULL)"
        )
        db.execSQL(
            "INSERT INTO review_logs (id, cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays, responseTimeMillis) VALUES " +
                "(1, 1, 3, 300, 0, 1, 4000), (2, 1, 4, 400, 1, 7, NULL), (3, 3, 1, 250, 0, 0, 900)"
        )
        db.execSQL("INSERT INTO tags (id, name) VALUES (1, 'verb'), (2, 'travel')")
        db.execSQL("INSERT INTO card_tag_cross_ref (cardId, tagId) VALUES (1, 1), (3, 2)")
    }

    private companion object {
        /** Lexico v1b (`43fc869`), reconstructed from the entity sources — see the class documentation. */
        val V1B_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `decks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `cards` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deckId` INTEGER NOT NULL, `word` TEXT NOT NULL, `partOfSpeech` TEXT NOT NULL, " +
                "`phonetic` TEXT NOT NULL, `pronunciationHint` TEXT NOT NULL, `meaning` TEXT NOT NULL, `englishDefinition` TEXT NOT NULL, `examples` TEXT NOT NULL, " +
                "`synonyms` TEXT NOT NULL, `antonyms` TEXT NOT NULL, `collocations` TEXT NOT NULL, `notes` TEXT NOT NULL, `source` TEXT NOT NULL, `imageUri` TEXT, " +
                "`languageCode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`deckId`) REFERENCES `decks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_cards_deckId` ON `cards` (`deckId`)",
            "CREATE INDEX IF NOT EXISTS `index_cards_word` ON `cards` (`word`)",
            "CREATE TABLE IF NOT EXISTS `card_schedule` (`cardId` INTEGER NOT NULL, `state` TEXT NOT NULL, `dueAt` INTEGER NOT NULL, `repetitions` INTEGER NOT NULL, " +
                "`lapses` INTEGER NOT NULL, `intervalDays` INTEGER NOT NULL, `easeFactor` REAL NOT NULL, `learningStepIndex` INTEGER NOT NULL, `lastReviewedAt` INTEGER, " +
                "`difficulty` REAL, `stability` REAL, PRIMARY KEY(`cardId`), FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_card_schedule_dueAt` ON `card_schedule` (`dueAt`)",
            "CREATE INDEX IF NOT EXISTS `index_card_schedule_state` ON `card_schedule` (`state`)",
            "CREATE TABLE IF NOT EXISTS `review_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cardId` INTEGER NOT NULL, `rating` INTEGER NOT NULL, " +
                "`reviewedAt` INTEGER NOT NULL, `previousIntervalDays` INTEGER NOT NULL, `nextIntervalDays` INTEGER NOT NULL, `responseTimeMillis` INTEGER, " +
                "FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_review_logs_cardId` ON `review_logs` (`cardId`)",
            "CREATE INDEX IF NOT EXISTS `index_review_logs_reviewedAt` ON `review_logs` (`reviewedAt`)",
            "CREATE TABLE IF NOT EXISTS `tags` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_name` ON `tags` (`name`)",
            "CREATE TABLE IF NOT EXISTS `card_tag_cross_ref` (`cardId` INTEGER NOT NULL, `tagId` INTEGER NOT NULL, PRIMARY KEY(`cardId`, `tagId`), " +
                "FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_card_tag_cross_ref_tagId` ON `card_tag_cross_ref` (`tagId`)",
            // Room's own bookkeeping table, as every Room database has it (the v1 hash is unknown; Room replaces it).
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'v1b-reconstructed')"
        )
    }
}
