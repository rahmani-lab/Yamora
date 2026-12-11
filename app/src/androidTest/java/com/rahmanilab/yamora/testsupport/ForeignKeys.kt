package com.rahmanilab.yamora.testsupport

import androidx.sqlite.db.SupportSQLiteDatabase

/** Whether SQLite enforces foreign keys on this connection (`PRAGMA foreign_keys`). */
fun SupportSQLiteDatabase.foreignKeysEnforced(): Boolean = query("PRAGMA foreign_keys").use { it.moveToFirst() && it.getInt(0) == 1 }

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
