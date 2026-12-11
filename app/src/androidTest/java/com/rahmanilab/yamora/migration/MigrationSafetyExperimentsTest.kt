package com.rahmanilab.yamora.migration

import android.os.Build
import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.local.Migration9To10
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.migration.MigrationTestSupport.appBuilder
import com.rahmanilab.yamora.migration.MigrationTestSupport.ctx
import com.rahmanilab.yamora.migration.MigrationTestSupport.metric
import com.rahmanilab.yamora.migration.MigrationTestSupport.openAsTheApp
import com.rahmanilab.yamora.migration.MigrationTestSupport.openUntouched
import com.rahmanilab.yamora.migration.MigrationTestSupport.schemaOf
import com.rahmanilab.yamora.testsupport.deckParentKeyRefusesAMissingParent
import com.rahmanilab.yamora.testsupport.foreignKeysEnforced
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The experiments B2.3 had to run before relying on its rebuild** (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.2), on the
 * device's own SQLite (API 26 and API 36 in CI), each result asserted:
 *
 * 1. Room runs the v9 → v10 migration **inside a transaction** with foreign-key enforcement **off**, on the real app
 *    opening path, and switches enforcement on only afterwards.
 * 2. `PRAGMA foreign_keys = OFF` inside a transaction **does nothing** (so a migration cannot switch enforcement off).
 * 3. The hazard is real: rebuilding `decks` with enforcement on **deletes every card** (shown, then rolled back).
 * 4. If enforcement were on during the migration, it **refuses** before changing anything; the database stays v9.
 *
 * Each test uses its own database file and deletes it.
 */
@RunWith(AndroidJUnit4::class)
class MigrationSafetyExperimentsTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), YamoraDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())

    private val names = ArrayList<String>()

    private fun v9Fixture(label: String): String {
        val name = "b23-experiment-$label.db"
        check(name != YamoraDatabase.DATABASE_NAME)
        names += name
        helper.createDatabase(name, 9).apply { V9Fixture.write(this) }.close()
        return name
    }

    @After
    fun cleanUp() {
        for (n in names) ctx.deleteDatabase(n)
    }

    private fun cards(db: SupportSQLiteDatabase): Long = db.query("SELECT COUNT(*) FROM cards").use { it.moveToFirst(); it.getLong(0) }

    /** Experiment 1. */
    @Test
    fun roomMigratesInsideATransactionWithForeignKeysOffAndEnablesThemAfterwards() {
        val name = v9Fixture("lifecycle")
        var inTransaction: Boolean? = null
        var enforcedDuringMigration: Boolean? = null
        val probe = object : Migration(9, 10) {
            private val real = Migration9To10()
            override fun migrate(db: SupportSQLiteDatabase) {
                inTransaction = db.inTransaction()
                enforcedDuringMigration = db.foreignKeysEnforced()
                real.migrate(db)
            }
        }
        val room = openAsTheApp(name, probe)
        try {
            val db = room.openHelper.writableDatabase
            assertEquals("Room runs the migration inside its transaction", true, inTransaction)
            assertEquals("foreign keys are not enforced during the migration", false, enforcedDuringMigration)
            assertTrue("Room enforces them once the database is open", db.foreignKeysEnforced())
            assertTrue("and the parent key refuses a missing parent", db.deckParentKeyRefusesAMissingParent())
            assertEquals(10, db.version)
            metric("migration experiment on API ${Build.VERSION.SDK_INT} (SQLite ${sqliteVersion(db)}): in transaction=$inTransaction, foreign_keys during migration=$enforcedDuringMigration, after open=${db.foreignKeysEnforced()}")
        } finally {
            room.close()
        }
    }

    /** Experiment 2. */
    @Test
    fun pragmaForeignKeysHasNoEffectInsideATransaction() {
        val name = v9Fixture("pragma")
        openUntouched(name, 9).use { open ->
            val db = open.writableDatabase
            db.execSQL("PRAGMA foreign_keys = ON")
            assertTrue("outside a transaction the pragma works", db.foreignKeysEnforced())
            db.beginTransaction()
            try {
                db.execSQL("PRAGMA foreign_keys = OFF")
                assertTrue("inside a transaction PRAGMA foreign_keys = OFF is ignored", db.foreignKeysEnforced())
            } finally {
                db.endTransaction()
            }
            db.execSQL("PRAGMA foreign_keys = OFF")
            assertFalse(db.foreignKeysEnforced())
        }
    }

    /** Experiment 3: why the migration refuses to run with enforcement on. Everything here is rolled back. */
    @Test
    fun rebuildingDecksWithForeignKeysOnWouldDeleteEveryCard() {
        val name = v9Fixture("hazard")
        openUntouched(name, 9).use { open ->
            val db = open.writableDatabase
            val before = DatabaseSnapshot.take(db)
            val cardsBefore = cards(db)
            assertTrue(cardsBefore > 0)
            db.execSQL("PRAGMA foreign_keys = ON")
            db.beginTransaction()
            var cardsAfterDrop = -1L
            var dropError: Throwable? = null
            try {
                db.execSQL("CREATE TABLE decks_naive AS SELECT * FROM decks")
                dropError = runCatching { db.execSQL("DROP TABLE decks") }.exceptionOrNull()
                cardsAfterDrop = cards(db)
            } finally {
                db.endTransaction() // never committed
            }
            metric("migration experiment on API ${Build.VERSION.SDK_INT}: naive DROP TABLE decks with foreign keys on: error=${dropError?.javaClass?.simpleName}, cards $cardsBefore → $cardsAfterDrop")
            assertTrue("the drop fails or every card is deleted (got $cardsAfterDrop of $cardsBefore)", dropError != null || cardsAfterDrop == 0L)
            db.execSQL("PRAGMA foreign_keys = OFF")
            assertEquals("rolled back", before, DatabaseSnapshot.take(db))
        }
    }

    /** Experiment 4: with enforcement switched on before the migration, it refuses and nothing changes. */
    @Test
    fun theMigrationRefusesWhenForeignKeysAreEnforcedAndChangesNothing() {
        val name = v9Fixture("guard")
        val (before, schemaBefore) = openUntouched(name, 9).use { DatabaseSnapshot.take(it.readableDatabase) to schemaOf(it.readableDatabase) }
        val room = appBuilder(name).openHelperFactory(EnforcingFactory()).build()
        val failure = runCatching { room.openHelper.writableDatabase }.exceptionOrNull()
        room.close()
        assertNotNull("the open must fail", failure)
        assertTrue(
            "refused by the guard: $failure",
            generateSequence(failure) { it.cause }.any { it.message?.contains("foreign-key enforcement is on") == true }
        )
        openUntouched(name, 9).use { open ->
            val db = open.readableDatabase
            assertEquals(9, db.version)
            assertEquals(before, DatabaseSnapshot.take(db))
            assertEquals(schemaBefore, schemaOf(db))
        }
    }

    private fun sqliteVersion(db: SupportSQLiteDatabase): String = db.query("SELECT sqlite_version()").use { it.moveToFirst(); it.getString(0) }

    /** Opens databases like the framework factory, but with foreign-key enforcement switched on before any upgrade. */
    private class EnforcingFactory : SupportSQLiteOpenHelper.Factory {
        private val framework = FrameworkSQLiteOpenHelperFactory()
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val inner = configuration.callback
            val enforcing = object : SupportSQLiteOpenHelper.Callback(inner.version) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    inner.onConfigure(db)
                    db.setForeignKeyConstraintsEnabled(true)
                }
                override fun onCreate(db: SupportSQLiteDatabase) = inner.onCreate(db)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = inner.onUpgrade(db, oldVersion, newVersion)
                override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = inner.onDowngrade(db, oldVersion, newVersion)
                override fun onOpen(db: SupportSQLiteDatabase) = inner.onOpen(db)
                override fun onCorruption(db: SupportSQLiteDatabase) = inner.onCorruption(db)
            }
            return framework.create(SupportSQLiteOpenHelper.Configuration.builder(configuration.context).name(configuration.name).callback(enforcing).build())
        }
    }
}
