package com.rahmanilab.yamora.data.local

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair

/**
 * **v9 → v10 (B2.3): repair the stored deck hierarchy, then add the parent foreign key.**
 *
 * `decks.parentId` becomes `REFERENCES decks(id) ON DELETE NO ACTION ON UPDATE NO ACTION` — never `CASCADE` (it would
 * silently delete a subtree) and never `SET NULL` (it would silently promote children). SQLite cannot add a foreign key
 * to an existing table, so `decks` is rebuilt: create the new table, copy every row with its id, repair, drop the old
 * table, rename, recreate the indices. Before the copy is accepted, the malformed links are repaired exactly as
 * [HierarchyRepair] plans (missing / other-workspace / self parent → top level; a loop broken at its lowest id).
 * Nothing is deleted, merged or renumbered.
 *
 * **The hazard, and the guard.** `cards.deckId` cascades from `decks`. With foreign-key enforcement on, `DROP TABLE decks`
 * performs an implicit `DELETE FROM decks` that would cascade into every card and from there into schedules, review
 * history, tags and links. SQLite ignores `PRAGMA foreign_keys` inside a transaction, and Room runs migrations inside
 * one, so enforcement cannot be switched off here. It is off in practice — Room switches it on only after the migration,
 * when it opens the database — and this migration **refuses to run** (throws before changing anything, so the
 * transaction rolls back and the database stays v9) if it is on. Independently, every other table's row count is
 * checked right after the drop and again at the end.
 *
 * **Verified before the transaction may commit** (any failure throws, and the whole migration rolls back):
 * * the copy holds every deck with identical id, name, description, creation time and workspace;
 * * only the planned links changed; the stored hierarchy now equals [DeckForest]'s effective view, with no issue left;
 * * every other table has exactly the rows it had;
 * * `PRAGMA foreign_key_check` reports nothing for `decks` and no violation that was not there before;
 * * the AUTOINCREMENT high-water mark of `decks` is kept, so a deleted deck's id is never handed out again.
 *
 * Room then validates the whole schema against v10 before it records the new version.
 *
 * [observer] (tests only) is told each [Stage] as it completes; throwing from it aborts the migration there. [report]
 * receives the [Report] after a successful run. The non-sensitive summary (counts and deck ids, never names or other
 * content) is logged through [log].
 */
class Migration9To10(
    private val observer: ((Stage) -> Unit)? = null,
    private val report: ((Report) -> Unit)? = null,
    private val log: (String) -> Unit = { Log.i(TAG, it) }
) : Migration(9, 10) {

    enum class Stage { CHECKED, COPIED, REPAIRED, COPY_VERIFIED, OLD_TABLE_DROPPED, RENAMED, INDEXED, SEQUENCE_KEPT, VERIFIED }

    /**
     * What the migration found and did. [rows] holds every table's row count, the same before and after (checked).
     * [preexistingViolations] are `foreign_key_check` rows outside `decks` that were already there in v9 (left as they
     * are: nothing outside `decks` is changed).
     */
    data class Report(
        val decks: Int,
        val changes: List<HierarchyRepair.Change>,
        val summary: String,
        val rows: Map<String, Long>,
        val sequenceBefore: Long?,
        val sequenceAfter: Long?,
        val preexistingViolations: Int,
        val millis: Long
    )

    override fun migrate(db: SupportSQLiteDatabase) {
        val started = System.nanoTime()

        // ---- 0. Preconditions: nothing is changed unless all of them hold.
        check(db.inTransaction()) { "the v9 → v10 migration must run inside Room's migration transaction" }
        check(!foreignKeysEnforced(db)) {
            "refusing to rebuild `decks`: foreign-key enforcement is on, and dropping the table would delete every card"
        }
        check(!tableExists(db, NEW)) { "`$NEW` already exists" }
        val rowsBefore = rowCounts(db)
        val violationsBefore = foreignKeyViolations(db)
        check(violationsBefore.none { it.table == DECKS }) { "`decks` has no foreign key in v9" }
        val sequenceBefore = sequenceOf(db, DECKS)
        val stored = readDecks(db, DECKS)
        val plan = HierarchyRepair.plan(stored.map { DeckRecord(it.id, it.parentId, it.workspaceId) })
        observer?.invoke(Stage.CHECKED)

        // ---- 1. The new table, with every row and its id.
        db.execSQL(CREATE_DECKS.replace("`decks` (", "`$NEW` (")) // the key itself names `decks`: its final name
        db.execSQL(
            "INSERT INTO `$NEW` (`id`, `name`, `description`, `createdAt`, `languagePairId`, `parentId`) " +
                "SELECT `id`, `name`, `description`, `createdAt`, `languagePairId`, `parentId` FROM `$DECKS`"
        )
        observer?.invoke(Stage.COPIED)

        // ---- 2. The repair: only the planned links, each one checked.
        if (!plan.isEmpty) {
            val update = db.compileStatement("UPDATE `$NEW` SET `parentId` = NULL WHERE `id` = ? AND `parentId` = ?")
            for (change in plan.changes) {
                update.clearBindings()
                update.bindLong(1, change.deckId)
                update.bindLong(2, change.storedParentId)
                check(update.executeUpdateDelete() == 1) { "deck ${change.deckId}: the planned repair did not apply" }
            }
        }
        observer?.invoke(Stage.REPAIRED)

        // ---- 3. The copy is the old table, except for the repaired links.
        check(count(db, NEW) == stored.size.toLong()) { "the new table does not hold every deck" }
        val identical = longQuery(
            db,
            "SELECT COUNT(*) FROM `$DECKS` o JOIN `$NEW` n ON n.`id` = o.`id` WHERE n.`name` IS o.`name` " +
                "AND n.`description` IS o.`description` AND n.`createdAt` IS o.`createdAt` AND n.`languagePairId` IS o.`languagePairId`"
        )
        check(identical == stored.size.toLong()) { "${stored.size - identical} deck(s) differ in the copy" }
        val copied = readDecks(db, NEW).associateBy { it.id }
        for (deck in stored) {
            val expected = plan.repairedParentOf(deck.id)
            check(copied[deck.id]?.parentId == expected) { "deck ${deck.id}: parent ${copied[deck.id]?.parentId}, expected $expected" }
        }
        observer?.invoke(Stage.COPY_VERIFIED)

        // ---- 4. Drop the old table. Enforcement is off (checked above), so nothing cascades; proven at once.
        db.execSQL("DROP TABLE `$DECKS`")
        checkRowsUnchanged(db, rowsBefore, except = DECKS, "after dropping the old table")
        observer?.invoke(Stage.OLD_TABLE_DROPPED)

        db.execSQL("ALTER TABLE `$NEW` RENAME TO `$DECKS`")
        observer?.invoke(Stage.RENAMED)

        db.execSQL("CREATE INDEX IF NOT EXISTS `index_decks_languagePairId` ON `$DECKS` (`languagePairId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_decks_parentId` ON `$DECKS` (`parentId`)")
        observer?.invoke(Stage.INDEXED)

        // ---- 5. AUTOINCREMENT: dropping removed the table's sequence row and the copy started a new one at the highest
        //         current id. Keep the highest id ever handed out, as one row.
        val highest = maxOf(sequenceBefore ?: 0L, sequenceOf(db, DECKS) ?: 0L, longQuery(db, "SELECT IFNULL(MAX(`id`), 0) FROM `$DECKS`"))
        db.execSQL("DELETE FROM sqlite_sequence WHERE name = '$DECKS'")
        if (highest > 0) db.execSQL("INSERT INTO sqlite_sequence (name, seq) VALUES ('$DECKS', ?)", arrayOf<Any?>(highest))
        val sequenceAfter = sequenceOf(db, DECKS)
        check(sequenceBefore == null || (sequenceAfter != null && sequenceAfter >= sequenceBefore)) { "the deck id sequence went back" }
        observer?.invoke(Stage.SEQUENCE_KEPT)

        // ---- 6. Integrity of the result.
        val violationsAfter = foreignKeyViolations(db)
        check(violationsAfter.none { it.table == DECKS }) { "the parent key is violated: ${violationsAfter.filter { it.table == DECKS }.take(5)}" }
        check(violationsBefore.containsAll(violationsAfter)) { "new foreign-key violations: ${(violationsAfter - violationsBefore).take(5)}" }
        val result = readDecks(db, DECKS)
        check(result.map { it.id }.toSet() == stored.map { it.id }.toSet()) { "the deck ids changed" }
        val forest = DeckForest.build(result.map { DeckRecord(it.id, it.parentId, it.workspaceId) })
        check(forest.isWellFormed) { "issues remain after the repair: ${forest.issues.take(5)}" }
        for (deck in result) {
            check(deck.parentId == forest.parentOf(deck.id) && deck.parentId == plan.repairedParentOf(deck.id)) {
                "deck ${deck.id}: the stored parent is not the effective one"
            }
        }
        checkRowsUnchanged(db, rowsBefore, except = null, "at the end")
        observer?.invoke(Stage.VERIFIED)

        val millis = (System.nanoTime() - started) / 1_000_000
        val done = Report(
            decks = stored.size,
            changes = plan.changes,
            summary = plan.summary(),
            rows = rowsBefore,
            sequenceBefore = sequenceBefore,
            sequenceAfter = sequenceAfter,
            preexistingViolations = violationsBefore.size,
            millis = millis
        )
        log(
            "v9 → v10: ${done.summary}" +
                (if (plan.isEmpty) "" else "; repaired deck ids ${plan.changes.take(LOGGED_IDS).map { it.deckId }}" + if (plan.changes.size > LOGGED_IDS) " …" else "") +
                "; rows unchanged in ${rowsBefore.size} tables; ${violationsBefore.size} older foreign-key violation(s) outside decks; $millis ms"
        )
        report?.invoke(done)
    }

    private data class StoredDeck(val id: Long, val parentId: Long?, val workspaceId: Long)

    private data class Violation(val table: String, val rowId: Long?, val parent: String)

    private fun readDecks(db: SupportSQLiteDatabase, table: String): List<StoredDeck> =
        db.query("SELECT `id`, `parentId`, `languagePairId` FROM `$table`").use { c ->
            val list = ArrayList<StoredDeck>(c.count)
            while (c.moveToNext()) list += StoredDeck(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getLong(2))
            list
        }

    private fun foreignKeysEnforced(db: SupportSQLiteDatabase): Boolean = longQuery(db, "PRAGMA foreign_keys") != 0L

    private fun tableExists(db: SupportSQLiteDatabase, name: String): Boolean =
        db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf<Any?>(name)).use { it.moveToFirst() && it.getLong(0) > 0 }

    private fun foreignKeyViolations(db: SupportSQLiteDatabase): Set<Violation> =
        db.query("PRAGMA foreign_key_check").use { c ->
            val set = HashSet<Violation>()
            while (c.moveToNext()) set += Violation(c.getString(0), if (c.isNull(1)) null else c.getLong(1), c.getString(2))
            set
        }

    /**
     * The table's AUTOINCREMENT high-water mark, or null without one. A NULL `seq` counts as none: SQLite 3.18 (API 26)
     * writes one when an `INSERT … SELECT` copies no rows (later versions write 0).
     */
    private fun sequenceOf(db: SupportSQLiteDatabase, table: String): Long? =
        db.query("SELECT seq FROM sqlite_sequence WHERE name = ?", arrayOf<Any?>(table)).use { c ->
            var highest: Long? = null
            while (c.moveToNext()) if (!c.isNull(0)) highest = maxOf(highest ?: Long.MIN_VALUE, c.getLong(0))
            highest
        }

    /** Every table's row count (`decks` included), the schema's own tables excepted. */
    private fun rowCounts(db: SupportSQLiteDatabase): Map<String, Long> {
        val tables = db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name"
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        return tables.associateWith { count(db, it) }
    }

    private fun checkRowsUnchanged(db: SupportSQLiteDatabase, before: Map<String, Long>, except: String?, where: String) {
        for ((table, rows) in before) {
            if (table == except) continue
            val now = count(db, table)
            check(now == rows) { "`$table` had $rows row(s) and has $now $where" }
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Long = longQuery(db, "SELECT COUNT(*) FROM `$table`")

    private fun longQuery(db: SupportSQLiteDatabase, sql: String): Long =
        db.query(sql).use { c -> check(c.moveToFirst()) { "no result: $sql" }; c.getLong(0) }

    companion object {
        const val TAG = "YamoraMigration"
        private const val DECKS = "decks"
        private const val NEW = "decks_v10"
        private const val LOGGED_IDS = 50

        /** v10's `decks`, exactly as Room creates it (`app/schemas/…/10.json`). */
        internal const val CREATE_DECKS =
            "CREATE TABLE IF NOT EXISTS `decks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `languagePairId` INTEGER NOT NULL, `parentId` INTEGER, " +
                "FOREIGN KEY(`parentId`) REFERENCES `decks`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
    }
}
