package com.rahmanilab.yamora.migration

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.MigrationRepairStore
import com.rahmanilab.yamora.data.local.Migration9To10
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.hierarchy.V9Fixture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **The migration repair summary's record (B2.6, M1; roadmap §8.5).** What the v9 → v10 migration repairs is recorded
 * pending inside the migration, and confirmed only once the database has opened: a migration that rolls back leaves
 * nothing to show, and the next (successful) opening records it. Nothing repaired, nothing recorded. The record holds
 * counts and deck ids only, never names. Isolated database files and record folders; the app's database is never
 * opened.
 */
@RunWith(AndroidJUnit4::class)
class MigrationRepairRecordTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), YamoraDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val names = ArrayList<String>()
    private val dirs = ArrayList<File>()

    private fun name(label: String): String = "b26-repair-$label-${UUID.randomUUID()}.db".also {
        check(it != YamoraDatabase.DATABASE_NAME) { "the test must never touch the app's database" }
        names += it
    }

    private fun store(): MigrationRepairStore = MigrationRepairStore(File(ctx.noBackupFilesDir, "test-repair-${UUID.randomUUID()}").also { dirs += it })

    @After
    fun cleanUp() {
        for (n in names) ctx.deleteDatabase(n)
        for (d in dirs) d.deleteRecursively()
    }

    private fun v9(label: String, fill: (androidx.sqlite.db.SupportSQLiteDatabase) -> Unit): String {
        val n = name(label)
        helper.createDatabase(n, 9).apply { fill(this); close() }
        return n
    }

    private fun open(name: String, store: MigrationRepairStore, observe: ((Migration9To10.Stage) -> Unit)? = null) {
        val room = YamoraDatabase.build(ctx, name, store, observe)
        try {
            room.openHelper.writableDatabase // opening runs the migration
        } finally {
            room.close()
        }
    }

    @Test
    fun aRepairIsRecordedOnceTheDatabaseHasOpened() {
        val db = v9("fixture") { V9Fixture.write(it) }
        val store = store()
        assertNull(store.current())
        open(db, store)
        val repair = store.current() ?: error("no repair recorded")
        assertEquals(9, repair.fromVersion)
        assertEquals(10, repair.toVersion)
        assertEquals(mapOf("MISSING_PARENT" to 1, "SELF_PARENT" to 1, "CYCLE" to 1, "CROSS_WORKSPACE_PARENT" to 1), repair.reasons)
        assertEquals(V9Fixture.REPAIRS.keys, repair.movedDeckIds.toSet())
        assertFalse("the notice is still to be shown", repair.noticeShown)

        // Opening again runs no migration: the record stays as it is until the notice is shown, then until dismissed.
        open(db, store)
        assertEquals(repair, store.current())
        store.markNoticeShown()
        assertTrue(store.current()!!.noticeShown)
        open(db, store)
        assertTrue("shown once, never again", store.current()!!.noticeShown)
        store.dismiss()
        assertNull(store.current())
    }

    @Test
    fun aMigrationThatRollsBackLeavesNothingToShowAndTheNextOpeningRecordsIt() {
        val db = v9("rollback") { V9Fixture.write(it) }
        val store = store()
        val failed = runCatching { open(db, store) { if (it == Migration9To10.Stage.VERIFIED) throw IllegalStateException("injected") } }
        assertTrue("the migration failed", failed.isFailure)
        assertNull("rolled back: nothing to show", store.current())
        open(db, store)
        assertEquals(V9Fixture.REPAIRS.keys, store.current()!!.movedDeckIds.toSet())
    }

    @Test
    fun nothingRepairedNothingRecorded() {
        val db = v9("clean") { raw ->
            raw.execSQL("INSERT INTO language_pairs (id, sourceCode, targetCode, createdAt, name, mode) VALUES (1, 'fa', 'en', 1, '', 'LANGUAGE')")
            raw.execSQL("INSERT INTO decks (id, name, description, createdAt, languagePairId, parentId) VALUES (1, 'Top', '', 1, 1, NULL), (2, 'Child', '', 2, 1, 1)")
        }
        val store = store()
        open(db, store)
        assertNull(store.current())
    }

    @Test
    fun theRecordHoldsNoDeckName() {
        val db = v9("names") { V9Fixture.write(it) }
        val dir = File(ctx.noBackupFilesDir, "test-repair-${UUID.randomUUID()}").also { dirs += it }
        open(db, MigrationRepairStore(dir))
        val written = dir.walk().filter { it.isFile }.joinToString("\n") { it.readText() }
        assertTrue(written.isNotEmpty())
        for (deck in V9Fixture.DECKS.keys) assertFalse("no deck name in the record", "\"D$deck\"" in written)
    }
}
