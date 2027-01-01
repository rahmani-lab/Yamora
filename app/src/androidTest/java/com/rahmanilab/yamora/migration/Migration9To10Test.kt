package com.rahmanilab.yamora.migration

import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.restored
import com.rahmanilab.yamora.data.repository.ChildDestination
import android.database.sqlite.SQLiteConstraintException
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.Migration9To10
import com.rahmanilab.yamora.data.local.Migration9To10.Stage
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair.Change
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair.Reason
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import com.rahmanilab.yamora.hierarchy.HierarchyIntegrityProbe
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.migration.MigrationTestSupport.EXPECTED_DECK_KEY
import com.rahmanilab.yamora.migration.MigrationTestSupport.committedIdentityHash
import com.rahmanilab.yamora.migration.MigrationTestSupport.ctx
import com.rahmanilab.yamora.migration.MigrationTestSupport.deckKeys
import com.rahmanilab.yamora.migration.MigrationTestSupport.foreignKeyViolations
import com.rahmanilab.yamora.migration.MigrationTestSupport.integrity
import com.rahmanilab.yamora.migration.MigrationTestSupport.metric
import com.rahmanilab.yamora.migration.MigrationTestSupport.openAsTheApp
import com.rahmanilab.yamora.migration.MigrationTestSupport.openUntouched
import com.rahmanilab.yamora.migration.MigrationTestSupport.parents
import com.rahmanilab.yamora.migration.MigrationTestSupport.schemaOf
import com.rahmanilab.yamora.migration.MigrationTestSupport.sequences
import com.rahmanilab.yamora.migration.MigrationTestSupport.storedIdentityHash
import com.rahmanilab.yamora.migration.MigrationTestSupport.withRepairs
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.deckParentKeyRefusesAMissingParent
import com.rahmanilab.yamora.testsupport.foreignKeysEnforced
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The v9 → v10 migration (B2.3)** from databases built from the committed, build-exported `9.json`, through the
 * **real app opening path** (`YamoraDatabase.builder`: every migration, no destructive fallback, Room's own transaction
 * and schema validation). Row identities and contents are compared — every row of every table, every column — not counts.
 *
 * Covered: the v9 fixture (every malformation), an empty database, a clean realistic database, each malformation alone,
 * several loops, duplicate sibling names, decks with cards and sub-decks, deep and wide data (timed), the committed
 * `10.json` (Room's own validator), a failure at every stage (rolled back; the next open succeeds), backup and restore
 * after the migration, and repository operations on the migrated database.
 */
@RunWith(AndroidJUnit4::class)
class Migration9To10Test {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), YamoraDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())

    private val names = ArrayList<String>()

    private fun name(label: String): String = "b23-migration-$label.db".also {
        check(it != YamoraDatabase.DATABASE_NAME) { "the test must never touch the app's database" }
        names += it
    }

    @After
    fun cleanUp() {
        for (n in names) ctx.deleteDatabase(n)
    }

    /** A v9 database written by [fill], its snapshot and `sqlite_sequence` before the migration. */
    private class V9(val name: String, val before: DatabaseSnapshot, val sequencesBefore: Map<String, Long?>)

    private fun v9(label: String, fill: (SupportSQLiteDatabase) -> Unit): V9 {
        val n = name(label)
        val raw = helper.createDatabase(n, 9)
        fill(raw)
        val v9 = V9(n, DatabaseSnapshot.take(raw), sequences(raw))
        raw.close()
        return v9
    }

    /** Migrates through the app's path; returns the report and closes nothing (the caller uses and closes the database). */
    private fun migrate(v9: V9): Pair<YamoraDatabase, Migration9To10.Report> {
        var report: Migration9To10.Report? = null
        val room = openAsTheApp(v9.name, Migration9To10(report = { report = it }))
        room.openHelper.writableDatabase // opening runs the migration
        return room to checkNotNull(report) { "the migration did not run" }
    }

    /** What every migrated database must satisfy, whatever its data. */
    private fun assertV10(db: SupportSQLiteDatabase, what: String) {
        assertEquals("$what: version", 10, db.version)
        assertEquals("$what: the parent key", EXPECTED_DECK_KEY, deckKeys(db))
        assertTrue("$what: keys enforced once Room has opened the database", db.foreignKeysEnforced())
        assertTrue("$what: the parent key refuses a missing parent", db.deckParentKeyRefusesAMissingParent())
        assertEquals("$what: foreign_key_check", 0, foreignKeyViolations(db))
        assertEquals("$what: integrity_check", "ok", integrity(db))
        val forest = DeckForest.build(deckRecords(db))
        assertTrue("$what: no hierarchy issue left: ${forest.issues.take(5)}", forest.isWellFormed)
        assertFalse("$what: no rebuild table left", schemaOf(db).any { "decks_v10" in it })
    }

    private fun deckRecords(db: SupportSQLiteDatabase): List<DeckRecord> = db.query("SELECT id, parentId, languagePairId FROM decks").use { c ->
        buildList { while (c.moveToNext()) add(DeckRecord(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getLong(2))) }
    }

    // ---------------------------------------------------------------- the v9 fixture

    @Test
    fun theV9FixtureMigratesWithExactlyTheFourDocumentedRepairs() {
        val v9 = v9("fixture") { raw ->
            V9Fixture.write(raw)
            assertEquals(emptyList<String>(), V9Fixture.expected(HierarchyIntegrityProbe.inspect(raw)))
        }
        val (room, report) = migrate(v9)
        try {
            val db = room.openHelper.writableDatabase
            assertV10(db, "fixture")
            assertEquals(
                listOf(
                    Change(20, 999, Reason.MISSING_PARENT),
                    Change(21, 21, Reason.SELF_PARENT),
                    Change(22, 23, Reason.CYCLE),
                    Change(25, 1, Reason.CROSS_WORKSPACE_PARENT)
                ),
                report.changes
            )
            assertEquals(V9Fixture.REPAIRS.keys, report.changes.map { it.deckId }.toSet())
            assertEquals("every row of every table, except the four repaired links", withRepairs(v9.before, V9Fixture.REPAIRS.keys), DatabaseSnapshot.take(db))
            assertEquals(V9Fixture.MIGRATED.mapValues { it.value.first }, parents(db))
            assertEquals(emptyList<String>(), V9Fixture.expectedAfterMigration(HierarchyIntegrityProbe.inspect(db)))
            assertEquals("the AUTOINCREMENT marks", v9.sequencesBefore, sequences(db))
            assertEquals(committedIdentityHash(10), storedIdentityHash(db))
            // The repaired links are exactly the view the app showed before (B2.1/B2.2): nothing moves on screen.
            val shownBefore = DeckForest.build(V9Fixture.DECKS.map { (id, v) -> DeckRecord(id, v.first, v.second) })
            for (id in V9Fixture.DECKS.keys) assertEquals("deck $id", shownBefore.parentOf(id), parents(db)[id])
            // Room's DAOs read everything back.
            runBlocking {
                assertEquals(V9Fixture.DECKS.size, room.deckDao().getAll().size)
                assertEquals(V9Fixture.DECKS.size * V9Fixture.CARDS_PER_DECK, room.cardDao().getAllWithDetails().size)
                val reviewed = room.cardScheduleDao().getByCardId(100)!!
                assertEquals("REVIEW", reviewed.state)
                assertEquals(12.5, reviewed.stability!!, 0.0)
                assertEquals(V9Fixture.DECKS.size, room.reviewLogDao().getAll().size)
                assertEquals(1L, room.readingDao().getAllChapters().single().bookId)
            }
            metric("migration v9→v10: fixture (${report.decks} decks, ${report.changes.size} repairs): ${report.millis} ms")
        } finally {
            room.close()
        }
    }

    /** Room's own migration validator, against the committed 10.json (tables, columns, indices, foreign keys). */
    @Test
    fun roomsMigrationValidatorAcceptsTheResultAgainstTheCommitted10Json() {
        val v9 = v9("validator") { V9Fixture.write(it) }
        val db = helper.runMigrationsAndValidate(v9.name, 10, true, Migration9To10())
        assertEquals(EXPECTED_DECK_KEY, deckKeys(db))
        assertEquals(withRepairs(v9.before, V9Fixture.REPAIRS.keys), DatabaseSnapshot.take(db))
        db.close()
    }

    // ---------------------------------------------------------------- other datasets

    @Test
    fun anEmptyDatabaseMigrates() {
        val v9 = v9("empty") {}
        val (room, report) = migrate(v9)
        try {
            val db = room.openHelper.writableDatabase
            assertV10(db, "empty")
            assertEquals(0, report.decks)
            assertTrue(report.changes.isEmpty())
            assertEquals(v9.before, DatabaseSnapshot.take(db))
            assertEquals("no sequence row invented", null, sequences(db)["decks"])
        } finally {
            room.close()
        }
    }

    /** Today's realistic data (no malformation): after the migration every row of every table is identical. */
    @Test
    fun aCleanRealisticDatabaseIsLeftExactlyAsItWas() {
        val v9 = v9("realistic") { RealisticV9.write(it) }
        val (room, report) = migrate(v9)
        try {
            val db = room.openHelper.writableDatabase
            assertV10(db, "realistic")
            assertTrue("nothing to repair: ${report.changes}", report.changes.isEmpty())
            assertEquals(v9.before, DatabaseSnapshot.take(db))
            assertEquals(v9.sequencesBefore, sequences(db))
            // The id of the deleted deck is never handed out again.
            val next = runBlocking { DeckRepository(room.deckDao(), room).createDeck("After the upgrade", "", 1L, RealisticV9.BOOK) }
            assertEquals(RealisticV9.HIGHEST_DECK_ID_EVER + 1, next)
            assertEquals(0, foreignKeyViolations(db))
        } finally {
            room.close()
        }
    }

    /** Each malformation alone, several loops at once, duplicate names, decks with cards and sub-decks — exact parents. */
    @Test
    fun everyMalformationIsRepairedAloneAndTogether() {
        data class Case(val label: String, val decks: Map<Long, Pair<Long?, Long>>, val expected: Map<Long, Long?>)
        val cases = listOf(
            Case("missing", mapOf(1L to (null to 1L), 2L to (1L to 1L), 3L to (77L to 1L)), mapOf(1L to null, 2L to 1L, 3L to null)),
            Case("self", mapOf(1L to (1L to 1L), 2L to (1L to 1L)), mapOf(1L to null, 2L to 1L)),
            Case("cross", mapOf(1L to (null to 1L), 2L to (1L to 2L), 3L to (2L to 2L)), mapOf(1L to null, 2L to null, 3L to 2L)),
            Case(
                "loops",
                mapOf(
                    5L to (6L to 1L), 6L to (5L to 1L), // two decks
                    12L to (11L to 1L), 11L to (13L to 1L), 13L to (12L to 1L), // three decks
                    40L to (44L to 2L), 41L to (40L to 2L), 42L to (41L to 2L), 43L to (42L to 2L), 44L to (43L to 2L), // five, workspace 2
                    7L to (5L to 1L), 8L to (7L to 1L) // a tail below the first loop
                ),
                mapOf(5L to null, 6L to 5L, 11L to null, 12L to 11L, 13L to 12L, 40L to null, 41L to 40L, 42L to 41L, 43L to 42L, 44L to 43L, 7L to 5L, 8L to 7L)
            ),
            Case(
                "names and mixed content",
                mapOf(1L to (null to 1L), 2L to (1L to 1L), 3L to (1L to 1L), 4L to (1L to 1L), 5L to (2L to 1L)),
                mapOf(1L to null, 2L to 1L, 3L to 1L, 4L to 1L, 5L to 2L)
            )
        )
        for (case in cases) {
            val v9 = v9(case.label.replace(' ', '-')) { raw ->
                raw.execSQL("INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES (1, 'fa', 'en', 0, '', 'LANGUAGE'), (2, 'de', 'en', 0, 'G', 'GENERAL')")
                for ((id, v) in case.decks) {
                    // "names and mixed content": 2, 3, 4 share a name under 1; 1 and 2 hold cards and sub-decks.
                    val deckName = if (case.label.startsWith("names") && id in 2L..4L) "Unit" else "D$id"
                    raw.execSQL("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES (?, ?, 'd', ?, ?, ?)", arrayOf<Any?>(id, deckName, id, v.second, v.first))
                    raw.execSQL(
                        "INSERT INTO cards (id, deckId, cardType, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, collocations, wordForms, notes, source, imageUri, languageCode, createdAt, updatedAt) " +
                            "VALUES (?, ?, 'VOCABULARY', ?, '', '', '', 'm', '', '[]', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', 1, 1)",
                        arrayOf<Any?>(id * 10, id, "w$id")
                    )
                }
            }
            val (room, report) = migrate(v9)
            try {
                val db = room.openHelper.writableDatabase
                assertV10(db, case.label)
                assertEquals(case.label, case.expected, parents(db))
                val repaired = case.decks.filter { (id, v) -> v.first != case.expected[id] }.keys
                assertEquals(case.label, repaired, report.changes.map { it.deckId }.toSet())
                assertEquals(case.label, withRepairs(v9.before, repaired), DatabaseSnapshot.take(db))
            } finally {
                room.close()
            }
        }
    }

    /**
     * Deep and wide data with every malformation, timed (`YamoraTestMetrics`; emulator figures): a 2,000-level chain,
     * 5,000 siblings, 300 loops, 200 missing, 200 self and 200 other-workspace parents; 20,000 cards with schedules and
     * 20,000 review logs.
     */
    @Test
    fun deepAndWideDataMigratesCompletely() {
        val v9 = v9("deep-wide") { raw ->
            raw.beginTransaction()
            try {
                raw.execSQL("INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES (1, 'fa', 'en', 0, '', 'LANGUAGE'), (2, 'de', 'en', 0, 'G', 'GENERAL')")
                val deck = raw.compileStatement("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES (?, ?, '', ?, ?, ?)")
                fun add(id: Long, parent: Long?, ws: Long = 1) {
                    deck.clearBindings()
                    deck.bindLong(1, id); deck.bindString(2, "D$id"); deck.bindLong(3, id); deck.bindLong(4, ws)
                    if (parent == null) deck.bindNull(5) else deck.bindLong(5, parent)
                    deck.executeInsert()
                }
                for (i in 1L..2_000L) add(i, if (i == 1L) null else i - 1)
                for (i in 10_001L..15_000L) add(i, 1)
                for (k in 0 until 300) { val a = 20_000L + 2 * k; add(a, a + 1); add(a + 1, a) }
                for (k in 0 until 200) add(30_000L + k, 900_000L + k) // missing
                for (k in 0 until 200) add(31_000L + k, 31_000L + k) // self
                for (k in 0 until 200) add(32_000L + k, 1, ws = 2) // other workspace
                val card = raw.compileStatement(
                    "INSERT INTO cards (id, deckId, cardType, word, partOfSpeech, phonetic, pronunciationHint, meaning, englishDefinition, examples, synonyms, antonyms, collocations, wordForms, notes, source, imageUri, languageCode, createdAt, updatedAt) " +
                        "VALUES (?, ?, 'VOCABULARY', ?, '', '', '', 'm', '', '[]', '[]', '[]', '[]', '[]', '', '', NULL, 'en-US', 1, 1)"
                )
                val schedule = raw.compileStatement("INSERT INTO card_schedule (cardId, state, dueAt, repetitions, lapses, intervalDays, easeFactor, learningStepIndex) VALUES (?, 'REVIEW', 1, 2, 0, 3, 2.5, 0)")
                val log = raw.compileStatement("INSERT INTO review_logs (cardId, rating, reviewedAt, previousIntervalDays, nextIntervalDays) VALUES (?, 3, 1, 1, 3)")
                val decks = (1L..2_000L) + (10_001L..15_000L) + (20_000L until 20_600L) + (30_000L until 30_200L) + (31_000L until 31_200L) + (32_000L until 32_200L)
                for (i in 0 until 20_000) {
                    val id = 1_000_000L + i
                    card.clearBindings(); card.bindLong(1, id); card.bindLong(2, decks[i % decks.size]); card.bindString(3, "w$i"); card.executeInsert()
                    schedule.clearBindings(); schedule.bindLong(1, id); schedule.executeInsert()
                    log.clearBindings(); log.bindLong(1, id); log.executeInsert()
                }
                raw.setTransactionSuccessful()
            } finally {
                raw.endTransaction()
            }
        }
        val started = System.nanoTime()
        val (room, report) = migrate(v9)
        val openMillis = (System.nanoTime() - started) / 1_000_000
        try {
            val db = room.openHelper.writableDatabase
            assertV10(db, "deep and wide")
            assertEquals(mapOf(Reason.CYCLE to 300, Reason.MISSING_PARENT to 200, Reason.SELF_PARENT to 200, Reason.CROSS_WORKSPACE_PARENT to 200), report.changes.groupingBy { it.reason }.eachCount())
            assertEquals(withRepairs(v9.before, report.changes.map { it.deckId }.toSet()), DatabaseSnapshot.take(db))
            assertEquals(1_999, DeckForest.build(deckRecords(db)).maxDepth)
            metric("migration v9→v10: ${report.decks} decks, 20000 cards/schedules/logs, ${report.changes.size} repairs: migration ${report.millis} ms, whole open incl. Room validation $openMillis ms")
        } finally {
            room.close()
        }
    }

    // ---------------------------------------------------------------- failure and recovery

    /**
     * A failure at any stage rolls the whole migration back through the real opening path: the file is still v9,
     * byte-for-byte the same rows and schema, no rebuild table is left, and the **next** open migrates successfully.
     */
    @Test
    fun aFailureAtAnyStageLeavesTheV9DatabaseIntactAndTheNextOpenSucceeds() {
        for (stage in Stage.entries) {
            val v9 = v9("fail-${stage.name.lowercase()}") { V9Fixture.write(it) }
            val schemaBefore = openUntouched(v9.name, 9).use { schemaOf(it.readableDatabase) }

            val failing = openAsTheApp(v9.name, Migration9To10(observer = { if (it == stage) throw IllegalStateException("injected at $it") }))
            val failure = runCatching { failing.openHelper.writableDatabase }.exceptionOrNull()
            failing.close()
            assertNotNull("$stage: the open must fail", failure)
            assertTrue("$stage: $failure", generateSequence(failure) { it.cause }.any { it.message == "injected at $stage" })

            openUntouched(v9.name, 9).use { helper ->
                val db = helper.readableDatabase
                assertEquals("$stage: still v9", 9, db.version)
                assertEquals("$stage: every row as before", v9.before, DatabaseSnapshot.take(db))
                assertEquals("$stage: the schema as before", schemaBefore, schemaOf(db))
                assertEquals("$stage: the sequences as before", v9.sequencesBefore, sequences(db))
            }

            val (room, report) = migrate(v9)
            try {
                assertV10(room.openHelper.writableDatabase, "$stage: retried")
                assertEquals(V9Fixture.REPAIRS.keys, report.changes.map { it.deckId }.toSet())
            } finally {
                room.close()
            }
        }
    }

    // ---------------------------------------------------------------- after the migration

    /** A backup made after the migration restores into a fresh database as exactly the same rows (nothing to repair). */
    @Test
    fun aBackupMadeAfterTheMigrationRestoresExactly() {
        val v9 = v9("backup") { V9Fixture.write(it) }
        val (room, _) = migrate(v9)
        val (migrated, backup) = try {
            DatabaseSnapshot.take(room.openHelper.readableDatabase) to IsolatedSettings(ctx).use { prefs ->
                runBlocking { ImportExportRepository(room, DeckRepository(room.deckDao(), room), CardRepository(room), prefs.repository).exportBackupJson() }
            }
        } finally {
            room.close()
        }
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
                val result = runBlocking { repo.restoreBackupJson(backup, SafetyBackup.SKIP) }
                assertTrue(result.message, result.success)
                assertEquals("nothing to repair: ${result.message}", 0, result.restored.repairedLinks)
                assertEquals(migrated, DatabaseSnapshot.take(env.db.openHelper.readableDatabase))
                assertEquals(0, foreignKeyViolations(env.db.openHelper.readableDatabase))
            }
        }
    }

    /** The repository's operations on the migrated fixture: the repaired decks behave like any other. */
    @Test
    fun repositoryOperationsWorkOnTheMigratedDatabase() {
        val v9 = v9("operations") { V9Fixture.write(it) }
        val (room, _) = migrate(v9)
        try {
            val ops = DeckOperations(room)
            val decks = DeckRepository(room.deckDao(), room)
            val db = room.openHelper.writableDatabase
            val child = runBlocking {
                // Deck 1's subtree could not be deleted before (25, in workspace 2, pointed at it); now it can.
                val subtree = ops.previewSubtreeDeletion(1) as DeletionPlan.Ready
                assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L, 26L).sorted(), subtree.preview.deletedDecks.map { it.id }.sorted())
                assertEquals(DeletionOutcome.Done, ops.delete(subtree.preview))
                // The former loop: 22 is a top-level deck holding 23 › 24; keep its descendants.
                val keep = ops.previewDeletionKeepingDescendants(22, ChildDestination.DeletedDecksParent, DirectCards.MoveTo(10)) as DeletionPlan.Ready
                assertEquals(DeletionOutcome.Done, ops.delete(keep.preview))
                assertEquals(null, parents(db)[23])
                assertEquals(MoveCheck.Allowed, ops.moveDeck(24, 10))
                assertEquals(MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE), ops.moveDeck(25, 10))
                decks.createDeck("Under 30", "", 2L, 30L)
            }
            assertEquals(30L, parents(db)[child])
            assertEquals("a new id, never one handed out before", 31L, child)
            assertEquals(setOf(10L, 11L, 12L, 13L, 20L, 21L, 23L, 24L, 25L, 30L, child), parents(db).keys)
            assertEquals(0, foreignKeyViolations(db))
        } finally {
            room.close()
        }
    }

    // ---------------------------------------------------------------- final safety checks (B2.3 review)

    /** Reopening a migrated database runs no migration again: nothing is repaired twice, nothing changes. */
    @Test
    fun reopeningAMigratedDatabaseDoesNotRepeatTheMigration() {
        val v9 = v9("reopen") { V9Fixture.write(it) }
        val (room, _) = migrate(v9)
        val migrated = DatabaseSnapshot.take(room.openHelper.readableDatabase)
        val sequences = sequences(room.openHelper.readableDatabase)
        room.close()
        var calls = 0
        val again = openAsTheApp(v9.name, Migration9To10(observer = { calls++ }, report = { calls++ }))
        try {
            val db = again.openHelper.writableDatabase
            assertEquals("the migration did not run again", 0, calls)
            assertEquals(10, db.version)
            assertEquals(migrated, DatabaseSnapshot.take(db))
            assertEquals(sequences, sequences(db))
            assertV10(db, "reopened")
        } finally {
            again.close()
        }
    }

    /** After the migration, the app's own writes (Room DAOs, WAL file database) are checked by the key, and refused atomically. */
    @Test
    fun theAppsWritesAfterTheMigrationAreCheckedByTheKey() {
        val v9 = v9("writes") { V9Fixture.write(it) }
        val (room, _) = migrate(v9)
        try {
            val db = room.openHelper.writableDatabase
            val before = DatabaseSnapshot.take(db)
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { room.deckDao().insert(DeckEntity(name = "Orphan", createdAt = 1, languagePairId = 1, parentId = 999_999)) }
            }
            assertThrows("deck 1 still has sub-decks", SQLiteConstraintException::class.java) { runBlocking { room.deckDao().deleteById(1) } }
            assertThrows(SQLiteConstraintException::class.java) { runBlocking { room.deckDao().setParent(2, 999_999) } }
            assertEquals("every refused write changed nothing", before, DatabaseSnapshot.take(db))
        } finally {
            room.close()
        }
    }

    /** No deck left but ids handed out before: the high-water mark survives, so the next deck never reuses an old id. */
    @Test
    fun theSequenceSurvivesWhenEveryDeckWasDeleted() {
        val v9 = v9("all-deleted") { raw ->
            raw.execSQL("INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES (1, 'fa', 'en', 0, '', 'LANGUAGE')")
            for (id in 1..5) raw.execSQL("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES ($id, 'D', '', 0, 1, NULL)")
            raw.execSQL("DELETE FROM decks")
        }
        assertEquals(5L, v9.sequencesBefore["decks"])
        val (room, report) = migrate(v9)
        try {
            val db = room.openHelper.writableDatabase
            assertV10(db, "all deleted")
            assertEquals(0, report.decks)
            assertEquals(5L, sequences(db)["decks"])
            assertEquals(6L, runBlocking { DeckRepository(room.deckDao(), room).createDeck("New", "", 1L) })
        } finally {
            room.close()
        }
    }
}

