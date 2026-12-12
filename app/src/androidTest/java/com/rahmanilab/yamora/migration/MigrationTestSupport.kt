package com.rahmanilab.yamora.migration

import android.content.Context
import android.util.Log
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.local.Migration9To10
import com.rahmanilab.yamora.data.local.YamoraDatabase
import org.json.JSONObject

/**
 * Shared support for the B2.3 migration tests. Every test uses its own database file in the test app's database
 * directory (never `YamoraDatabase.DATABASE_NAME`) and deletes it afterwards.
 */
internal object MigrationTestSupport {

    val ctx: Context get() = ApplicationProvider.getApplicationContext()

    /** The app's database configuration for [name] (every migration, no destructive fallback), usable on the test thread. */
    fun appBuilder(name: String, migration9To10: Migration = Migration9To10()): RoomDatabase.Builder<YamoraDatabase> =
        YamoraDatabase.builder(ctx, name, migration9To10).allowMainThreadQueries()

    /** Opens [name] exactly as the app opens its database; the first access runs the migrations. */
    fun openAsTheApp(name: String, migration9To10: Migration = Migration9To10()): YamoraDatabase = appBuilder(name, migration9To10).build()

    /**
     * Opens [name] without Room and without any migration, expecting schema [version]; anything else fails. Used to look at
     * a database after a refused or failed migration exactly as it was left on disk.
     */
    fun openUntouched(name: String, version: Int): SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(ctx).name(name).callback(object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                error("$name should exist")
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                error("$name is at v$oldVersion, expected v$newVersion")
            }
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                error("$name is at v$oldVersion, expected v$newVersion")
            }
        }).build()
    )

    /** Every schema object (tables, indices, triggers) with its SQL, sorted. */
    fun schemaOf(db: SupportSQLiteDatabase): List<String> =
        db.query("SELECT type, name, tbl_name, sql FROM sqlite_master ORDER BY type, name").use { c ->
            buildList { while (c.moveToNext()) add("${c.getString(0)} ${c.getString(1)} on ${c.getString(2)}: ${c.getString(3)}") }
        }

    /** `sqlite_sequence` (not in [DatabaseSnapshot]): every AUTOINCREMENT table's high-water mark. */
    fun sequences(db: SupportSQLiteDatabase): Map<String, Long?> =
        db.query("SELECT name, seq FROM sqlite_sequence ORDER BY name").use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), if (c.isNull(1)) null else c.getLong(1)) }
        }

    fun foreignKeyViolations(db: SupportSQLiteDatabase): Int = db.query("PRAGMA foreign_key_check").use { it.count }

    fun integrity(db: SupportSQLiteDatabase): String = db.query("PRAGMA integrity_check").use { it.moveToFirst(); it.getString(0) }

    /** `PRAGMA foreign_key_list(decks)` as (table, from, to, on_update, on_delete). */
    fun deckKeys(db: SupportSQLiteDatabase): List<List<String>> = db.query("PRAGMA foreign_key_list(`decks`)").use { c ->
        buildList {
            while (c.moveToNext()) add(listOf("table", "from", "to", "on_update", "on_delete").map { c.getString(c.getColumnIndexOrThrow(it)) })
        }
    }

    /** The parent key exactly as B2.3 requires it. */
    val EXPECTED_DECK_KEY = listOf(listOf("decks", "parentId", "id", "NO ACTION", "NO ACTION"))

    fun parents(db: SupportSQLiteDatabase): Map<Long, Long?> = db.query("SELECT id, parentId FROM decks").use { c ->
        buildMap { while (c.moveToNext()) put(c.getLong(0), if (c.isNull(1)) null else c.getLong(1)) }
    }

    fun committedIdentityHash(version: Int): String =
        InstrumentationRegistry.getInstrumentation().context.assets.open("${YamoraDatabase::class.java.name}/$version.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database").getString("identityHash") }

    fun storedIdentityHash(db: SupportSQLiteDatabase): String =
        db.query("SELECT identity_hash FROM room_master_table").use { it.moveToFirst(); it.getString(0) }

    /**
     * [before]'s rows with the [repairs] applied, as the migration must leave them: each listed deck's `parentId` becomes
     * NULL, every other column and every other table stays exactly as it was.
     */
    fun withRepairs(before: DatabaseSnapshot, repairs: Set<Long>): DatabaseSnapshot {
        val id = Regex("^id=i:(-?\\d+) \\|")
        val decks = before.tables.getValue("decks").map { row ->
            val deck = id.find(row)!!.groupValues[1].toLong()
            if (deck in repairs) row.replace(Regex("parentId=i:-?\\d+"), "parentId=NULL") else row
        }.sorted()
        return DatabaseSnapshot(before.tables + ("decks" to decks))
    }

    fun metric(line: String) = Log.i("YamoraTestMetrics", line)
}
