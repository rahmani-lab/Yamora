package com.rahmanilab.yamora.testsupport

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Whether SQLite enforces foreign keys **on the connection that writes** (`PRAGMA foreign_keys`).
 *
 * `PRAGMA foreign_keys` is a read-only statement, so outside a transaction Android may run it on a secondary (read)
 * connection of a WAL database. That connection reports its own setting, not the one Room switched on for the
 * connection that performs writes (seen on API 36). Inside a transaction every statement runs on the transaction's
 * connection, which is the one that writes, so the pragma is read there.
 */
fun SupportSQLiteDatabase.foreignKeysEnforced(): Boolean {
    fun read() = query("PRAGMA foreign_keys").use { it.moveToFirst() && it.getInt(0) == 1 }
    if (inTransaction()) return read()
    beginTransaction()
    try {
        return read()
    } finally {
        endTransaction() // nothing was written
    }
}

/**
 * Whether the v10 parent key actually refuses a write: inserts a deck whose parent does not exist. With enforcement on
 * the insert fails and changes nothing (the statement is rolled back, AUTOINCREMENT included); otherwise the probe row
 * is deleted again and false is returned.
 */
fun SupportSQLiteDatabase.deckParentKeyRefusesAMissingParent(): Boolean {
    val refused = runCatching {
        execSQL("INSERT INTO decks (name, description, createdAt, languagePairId, parentId) VALUES ('probe', '', 0, 1, -424242)")
    }.exceptionOrNull() is SQLiteConstraintException
    if (!refused) execSQL("DELETE FROM decks WHERE parentId = -424242")
    return refused
}

/** Whether `decks.parentId` has its foreign key (schema v10, B2.3). */
fun SupportSQLiteDatabase.hasDeckParentKey(): Boolean = query("PRAGMA foreign_key_list(`decks`)").use { it.count > 0 }

/**
 * **Test only.** Runs [block] with SQLite's foreign-key enforcement off on this connection, then restores the previous
 * setting — to write data that schema v10's parent key forbids (a deck whose parent does not exist), i.e. a database
 * written by other means than the app. The repository must still behave safely on it.
 *
 * SQLite ignores `PRAGMA foreign_keys` inside a transaction (proven in `MigrationSafetyExperimentsTest`), so this
 * refuses to run in one, and checks that the switch took effect.
 */
fun <T> SupportSQLiteDatabase.withForeignKeysSuspended(block: () -> T): T {
    check(!inTransaction()) { "PRAGMA foreign_keys has no effect inside a transaction" }
    val before = foreignKeysEnforced()
    execSQL("PRAGMA foreign_keys = OFF")
    check(!foreignKeysEnforced()) { "foreign-key enforcement could not be suspended" }
    try {
        return block()
    } finally {
        execSQL("PRAGMA foreign_keys = " + if (before) "ON" else "OFF")
    }
}
