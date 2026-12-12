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
 * **The supported historical chain v1b → v10** (`HISTORICAL_DATABASE_VERSIONS.md` §5), from the **build-exported** schemas
 * of every historical version ([HistoricalSchemas]: exported by Room from the original commits with their own toolchain;
 * provenance in `app/src/test/resources/legacy/historical-schemas/PROVENANCE.md`).
 *
 * * A Lexico v1b database with realistic data goes through every migration 1 → 2 → … → 10 on the real app
 *   configuration, and every v1b row and column arrives unchanged (plus the defaults the migrations add).
 * * A database of **each** version v1b, v2 … v8, created exactly as Room created it then (its tables, indices and its
 *   own identity hash), with a row in every table, migrates to v10; Room validates the result, and every row of every
 *   older table keeps every one of its columns.
 *
 * Lexico **v1a** (`persianMeaning`) is kept as a historical reference only: it is not on any database migration path (a
 * different application id). It is supported as a backup source (`LexicoV1aDeviceTest`).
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
            val schema = HistoricalSchemas.load("1b")
            check(schema.version == 1)
            schema.createStatements().forEach { v1.execSQL(it) }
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

    /** Every historical version from its build-exported schema, through every later migration, to v10. */
    @Test
    fun everyBuildExportedHistoricalVersionMigratesToV10KeepingEveryRow() {
        for (label in listOf("1b", "2", "3", "4", "5", "6", "7", "8")) {
            val schema = HistoricalSchemas.load(label)
            val dbName = "b23-chain-v$label.db"
            check(dbName != YamoraDatabase.DATABASE_NAME)
            val file = ctx.getDatabasePath(dbName).apply { parentFile?.mkdirs(); delete() }
            try {
                val queries = schema.tablesParentsFirst().associateWith { t ->
                    "SELECT ${schema.columns(t).joinToString { "`$it`" }} FROM `$t` ORDER BY rowid"
                }
                val before = SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
                    schema.createStatements().forEach { old.execSQL(it) }
                    schema.writeOneRowPerTable(old)
                    old.version = schema.version
                    queries.mapValues { (_, q) -> rows(old, q) }
                }
                val room = openAsTheApp(dbName)
                try {
                    val db = room.openHelper.writableDatabase
                    assertEquals("v$label: migrated", 10, db.version)
                    assertEquals("v$label", committedIdentityHash(10), storedIdentityHash(db))
                    assertEquals("v$label", EXPECTED_DECK_KEY, deckKeys(db))
                    assertEquals("v$label", 0, foreignKeyViolations(db))
                    assertEquals("v$label", "ok", integrity(db))
                    for ((table, q) in queries) {
                        assertEquals("v$label: $table keeps every row and column", before.getValue(table), rows(db, q))
                        assertEquals("v$label: $table has one row", 1, before.getValue(table).size)
                    }
                } finally {
                    room.close()
                }
            } finally {
                ctx.deleteDatabase(dbName)
            }
        }
    }
}
