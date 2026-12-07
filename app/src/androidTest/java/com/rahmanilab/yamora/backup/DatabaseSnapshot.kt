package com.rahmanilab.yamora.backup

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The complete contents of every table of a database — every row, every column, with its storage type — so two
 * states can be compared exactly (ids, card contents, schedules, review history, tags, links, reading data…), not
 * merely by row counts. Rows are sorted, so the comparison does not depend on physical order.
 */
data class DatabaseSnapshot(val tables: Map<String, List<String>>) {

    fun rows(table: String): Int = tables[table]?.size ?: 0

    companion object {
        fun take(db: SupportSQLiteDatabase): DatabaseSnapshot {
            val names = db.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                    "AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name"
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            return DatabaseSnapshot(names.associateWith { table ->
                db.query("SELECT * FROM `$table`").use { c -> buildList { while (c.moveToNext()) add(row(c)) } }.sorted()
            })
        }

        private fun row(c: Cursor): String = (0 until c.columnCount).joinToString(" | ") { i ->
            val v = when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> "NULL"
                Cursor.FIELD_TYPE_INTEGER -> "i:" + c.getLong(i)
                Cursor.FIELD_TYPE_FLOAT -> "f:" + c.getDouble(i)
                Cursor.FIELD_TYPE_BLOB -> "b:" + c.getBlob(i).joinToString(",")
                else -> "s:" + c.getString(i)
            }
            c.getColumnName(i) + "=" + v
        }
    }
}
