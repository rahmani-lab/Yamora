package com.rahmanilab.yamora.hierarchy

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.YamoraDatabase
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Schema baseline (B2.0, updated for v10 in B2.3).** Proves that the committed `app/schemas/…/YamoraDatabase/10.json`
 * is the schema the current code expects, and that the build-exported `9.json` — the starting point of every v9 → v10
 * migration test — is still committed unchanged.
 *
 * `MigrationTestHelper` builds a database from a JSON file alone; the current Room code then opens it. Room compares the
 * identity hash written from the JSON with the one compiled into the code and refuses to open on any difference, so a
 * stale or hand-edited schema file fails here. (Required CI additionally fails when a build regenerates a different
 * file — see `.github/workflows/android-ci.yml`.) The v9 fixture and the migration itself are tested in
 * `com.rahmanilab.yamora.migration`.
 *
 * Isolation: the database is a separate test file ([NAME]) in the test app's database directory, deleted after each
 * test; the app's own database (`YamoraDatabase.DATABASE_NAME`) is never opened.
 */
@RunWith(AndroidJUnit4::class)
class SchemaBaselineTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        YamoraDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private val ctx: YamoraApplication get() = ApplicationProvider.getApplicationContext()

    @After
    fun cleanUp() {
        ctx.deleteDatabase(NAME)
    }

    private fun schema(version: Int): JSONObject = JSONObject(
        InstrumentationRegistry.getInstrumentation().context.assets
            .open("${YamoraDatabase::class.java.name}/$version.json").bufferedReader().use { it.readText() }
    ).getJSONObject("database")

    private fun decksForeignKeys(database: JSONObject): Int {
        val entities = database.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            if (e.getString("tableName") == "decks") return e.getJSONArray("foreignKeys").length()
        }
        error("no decks table")
    }

    @Test
    fun committedSchemaFileIsVersion10AndMatchesTheCode() {
        assertNotEquals("the test must never touch the app's database", YamoraDatabase.DATABASE_NAME, NAME)
        val database = schema(10)
        assertEquals(10, database.getInt("version"))
        assertEquals("v10 adds the parent key", 1, decksForeignKeys(database))

        helper.createDatabase(NAME, 10).close()
        val room = Room.databaseBuilder(ctx, YamoraDatabase::class.java, NAME).allowMainThreadQueries().build()
        try {
            // Opening validates the identity hash written from the JSON against the compiled schema.
            val stored = room.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table").use { c -> c.moveToFirst(); c.getString(0) }
            assertEquals(database.getString("identityHash"), stored)
            assertEquals(10, room.openHelper.readableDatabase.version)
        } finally {
            room.close()
        }
    }

    /** The v9 baseline stays exactly the build export B2.0 committed: the migration tests start from it. */
    @Test
    fun theBuildExported9JsonIsKeptAsTheMigrationBaseline() {
        val database = schema(9)
        assertEquals(9, database.getInt("version"))
        assertEquals("83d8751e0ac053289fa225cdedee5bb8", database.getString("identityHash"))
        assertEquals("v9 has no parent key", 0, decksForeignKeys(database))
        val raw = helper.createDatabase(NAME, 9)
        V9Fixture.write(raw)
        assertEquals(emptyList<String>(), V9Fixture.expected(HierarchyIntegrityProbe.inspect(raw)))
        raw.close()
    }

    private companion object {
        const val NAME = "b2-schema-baseline-test.db"
    }
}
