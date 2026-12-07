package com.rahmanilab.yamora.hierarchy

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Read-only integrity inspection of the deck hierarchy and its dependent tables, straight from SQL.
 *
 * It works on any database that has a `decks(id, parentId, languagePairId)` table (an in-memory test
 * database, or a database built by `MigrationTestHelper` from an exported schema), so the same report
 * can be taken before and after a migration. It only runs `SELECT`s. The parent walk is iterative and
 * memoised, so it is safe for any depth and terminates on cycles.
 *
 * The report holds counts and ids only (no names or card contents), so it is safe to log.
 */
object HierarchyIntegrityProbe {

    data class Report(
        val decks: Int,
        val roots: Int,
        /** Decks whose `parentId` names no existing deck. */
        val danglingParent: Set<Long>,
        /** Decks that are their own parent. */
        val selfParent: Set<Long>,
        /** Decks on a parent cycle of length two or more. */
        val inCycle: Set<Long>,
        /** Decks whose parent belongs to another workspace. */
        val crossWorkspaceParent: Set<Long>,
        /** Decks that cannot be reached from any root (they sit on, or below, a cycle). */
        val unreachableFromRoot: Set<Long>,
        /** The deepest reachable deck: a root has depth 0. */
        val maxDepth: Int,
        /** Row count of every dependent table that exists in this schema version. */
        val rows: Map<String, Int>,
        /** Reading books / chapters whose soft `deckId` reference names no deck (tolerated by design). */
        val readingDanglingDeckRefs: Int
    ) {
        val clean: Boolean
            get() = danglingParent.isEmpty() && selfParent.isEmpty() && inCycle.isEmpty() &&
                crossWorkspaceParent.isEmpty() && unreachableFromRoot.isEmpty()
    }

    /** Tables whose row counts are compared across migrations (only those present are counted). */
    val TABLES = listOf(
        "language_pairs", "decks", "cards", "card_schedule", "review_logs", "tags", "card_tag_cross_ref",
        "card_links", "reading_books", "reading_chapters", "dictionary_cache"
    )

    private const val UNREACHABLE = Int.MIN_VALUE

    fun inspect(db: SupportSQLiteDatabase): Report {
        val parent = HashMap<Long, Long?>()
        val workspace = HashMap<Long, Long>()
        db.query("SELECT id, parentId, languagePairId FROM decks").use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                parent[id] = if (c.isNull(1)) null else c.getLong(1)
                workspace[id] = c.getLong(2)
            }
        }

        val dangling = parent.filter { (_, p) -> p != null && p !in parent }.keys
        val self = parent.filter { (id, p) -> p == id }.keys
        val cross = parent.filter { (id, p) -> p != null && p != id && p in parent && workspace[p] != workspace[id] }.keys

        // depth[id] = distance to its root, or UNREACHABLE when the walk ends on a cycle.
        val depth = HashMap<Long, Int>()
        val inCycle = HashSet<Long>()
        for (start in parent.keys) {
            if (start in depth) continue
            val path = ArrayList<Long>()
            val onPath = HashMap<Long, Int>()
            var cur: Long? = start
            var base = 0
            while (true) {
                val id = cur
                if (id == null || id !in parent) { base = -1; break } // passed a root (or a dangling parent: treated as a root)
                val known = depth[id]
                if (known != null) { base = known; break }
                val at = onPath[id]
                if (at != null) { // closed a cycle: everything from `at` on is on it
                    for (k in at until path.size) inCycle += path[k]
                    base = UNREACHABLE
                    break
                }
                onPath[id] = path.size
                path += id
                cur = parent[id]
            }
            // Assign from the top of the walked path down.
            var d = base
            for (k in path.indices.reversed()) {
                d = if (d == UNREACHABLE || path[k] in inCycle) UNREACHABLE else d + 1
                depth[path[k]] = d
            }
        }
        // A self-parent is a cycle of length one.
        val cycleOnly = inCycle - self

        val rows = LinkedHashMap<String, Int>()
        val existing = HashSet<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> while (c.moveToNext()) existing += c.getString(0) }
        for (t in TABLES) if (t in existing) rows[t] = count(db, "SELECT COUNT(*) FROM `$t`")

        var readingDangling = 0
        if ("reading_books" in existing) readingDangling += count(db, "SELECT COUNT(*) FROM reading_books WHERE deckId IS NOT NULL AND deckId NOT IN (SELECT id FROM decks)")
        if ("reading_chapters" in existing && hasColumn(db, "reading_chapters", "deckId")) {
            readingDangling += count(db, "SELECT COUNT(*) FROM reading_chapters WHERE deckId IS NOT NULL AND deckId NOT IN (SELECT id FROM decks)")
        }

        return Report(
            decks = parent.size,
            roots = parent.count { (_, p) -> p == null },
            danglingParent = dangling,
            selfParent = self,
            inCycle = cycleOnly,
            crossWorkspaceParent = cross,
            unreachableFromRoot = depth.filterValues { it == UNREACHABLE }.keys,
            maxDepth = depth.values.filter { it != UNREACHABLE }.maxOrNull() ?: 0,
            rows = rows,
            readingDanglingDeckRefs = readingDangling
        )
    }

    private fun count(db: SupportSQLiteDatabase, sql: String): Int = db.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            var found = false
            while (c.moveToNext()) if (c.getString(nameIdx) == column) found = true
            found
        }
}
