package com.rahmanilab.yamora.hierarchy

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.YamoraDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Schema baseline (phase B2.0).** Proves that the committed `app/schemas/…/YamoraDatabase/9.json` is the schema
 * the current code expects, so it can serve as the starting point of the v9 → v10 migration tests (B2.3).
 *
 * `MigrationTestHelper` builds a database from the JSON file alone; the current Room code then opens it. Room
 * compares the identity hash written from the JSON with the one compiled into the code and refuses to open on any
 * difference, so a stale or hand-edited schema file fails here. (Required CI additionally fails when a build
 * regenerates a different file — see `.github/workflows/android-ci.yml`.)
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

    private fun openWithCurrentCode(): YamoraDatabase =
        Room.databaseBuilder(ctx, YamoraDatabase::class.java, NAME).allowMainThreadQueries().build()

    @Test
    fun committedSchemaFileIsVersion9AndMatchesTheCode() {
        assertNotEquals("the test must never touch the app's database", YamoraDatabase.DATABASE_NAME, NAME)
        val json = InstrumentationRegistry.getInstrumentation().context.assets
            .open("${YamoraDatabase::class.java.name}/9.json").bufferedReader().use { it.readText() }
        val database = JSONObject(json).getJSONObject("database")
        assertEquals(9, database.getInt("version"))

        helper.createDatabase(NAME, 9).close()
        val room = openWithCurrentCode()
        try {
            // Opening validates the identity hash written from the JSON against the compiled schema.
            val stored = room.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table").use { c -> c.moveToFirst(); c.getString(0) }
            assertEquals(database.getString("identityHash"), stored)
            assertEquals(9, room.openHelper.readableDatabase.version)
        } finally {
            room.close()
        }
    }

    @Test
    fun v9FixtureIsReadableByTheCurrentCodeAndProbedConsistently() {
        val raw = helper.createDatabase(NAME, 9)
        V9Fixture.write(raw)
        val before = HierarchyIntegrityProbe.inspect(raw)
        raw.close()
        assertEquals(emptyList<String>(), V9Fixture.expected(before))

        val room = openWithCurrentCode()
        try {
            runBlocking {
                assertEquals(V9Fixture.DECKS.size, room.deckDao().getAll().size)
                val cards = room.cardDao().getAllWithDetails()
                assertEquals(V9Fixture.DECKS.size * V9Fixture.CARDS_PER_DECK, cards.size)
                val reviewed = room.cardScheduleDao().getByCardId(100)!!
                assertEquals("REVIEW", reviewed.state)
                assertEquals(5.1, reviewed.difficulty!!, 0.0)
                assertEquals(12.5, reviewed.stability!!, 0.0)
                assertTrue(room.cardDao().getCardWithDetails(100)!!.card.examples.isEmpty())
                assertEquals(V9Fixture.DECKS.size, room.reviewLogDao().getAll().size)
                assertEquals(1L, room.readingDao().getAllChapters().single().bookId)
            }
            assertEquals(before, HierarchyIntegrityProbe.inspect(room.openHelper.readableDatabase))
        } finally {
            room.close()
        }
    }

    private companion object {
        const val NAME = "b2-schema-baseline-test.db"
    }
}
