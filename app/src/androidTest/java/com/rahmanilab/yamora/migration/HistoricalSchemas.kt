package com.rahmanilab.yamora.migration

import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject

/**
 * The **build-exported** historical Room schemas (`app/src/test/resources/legacy/historical-schemas/`, packaged as
 * androidTest assets). Each was exported by Room from its original commit with that commit's own toolchain; the
 * provenance of every file is in that folder's `PROVENANCE.md` and is verified by the JVM `HistoricalSchemaProvenanceTest`.
 */
internal object HistoricalSchemas {

    class Schema(val label: String, val json: JSONObject) {
        private val database: JSONObject get() = json.getJSONObject("database")
        val version: Int get() = database.getInt("version")
        val entities: List<JSONObject> get() = database.getJSONArray("entities").objects()

        /** Exactly the statements Room ran to create this database: tables, indices, then its own bookkeeping. */
        fun createStatements(): List<String> = buildList {
            for (e in entities) {
                val table = e.getString("tableName")
                add(e.getString("createSql").replace("\${TABLE_NAME}", table))
                e.optJSONArray("indices")?.objects()?.forEach { add(it.getString("createSql").replace("\${TABLE_NAME}", table)) }
            }
            database.getJSONArray("setupQueries").let { q -> for (i in 0 until q.length()) add(q.getString(i)) }
        }

        fun columns(table: String): List<String> =
            entities.single { it.getString("tableName") == table }.getJSONArray("fields").objects().map { it.getString("columnName") }

        /** Tables ordered so that every foreign key's parent comes before its child. */
        fun tablesParentsFirst(): List<String> {
            val parents = entities.associate { e ->
                e.getString("tableName") to e.optJSONArray("foreignKeys")?.objects().orEmpty().map { it.getString("table") }.toSet()
            }
            val done = LinkedHashSet<String>()
            while (done.size < parents.size) {
                val next = parents.keys.first { it !in done && (parents.getValue(it) - it).all { p -> p in done } }
                done += next
            }
            return done.toList()
        }

        /**
         * Inserts one row into every table: id/key columns and every other NOT NULL INTEGER column 1, REAL 1.5, TEXT
         * `[]` (valid for the JSON list columns too), nullable columns NULL. Every foreign key then points at row 1 of its
         * parent, so the data is consistent at any version.
         */
        fun writeOneRowPerTable(db: SQLiteDatabase) {
            for (table in tablesParentsFirst()) {
                val fields = entities.single { it.getString("tableName") == table }.getJSONArray("fields").objects()
                // An explicit element type: Kotlin 2.4+ rejects reifying the inferred intersection (Comparable & Serializable).
                val values: List<Any?> = fields.map { f ->
                    if (!f.optBoolean("notNull", false)) null
                    else when (f.getString("affinity")) {
                        "INTEGER" -> 1L
                        "REAL" -> 1.5
                        else -> "[]"
                    }
                }
                db.execSQL(
                    "INSERT INTO `$table` (${fields.joinToString { "`${it.getString("columnName")}`" }}) VALUES (${fields.joinToString { "?" }})",
                    values.toTypedArray()
                )
            }
        }
    }

    fun load(label: String): Schema = Schema(
        label,
        JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open("historical-schemas/v$label.json").bufferedReader().use { it.readText() })
    )

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}
