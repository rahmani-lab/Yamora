package com.rahmanilab.yamora.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/*
 * B2.6 (M1): two small records shown on the Backup & Restore screen until the user dismisses them.
 * * [CompletedTransfer]: the last restore, merge or import that **committed** — the restore-completion summary (roadmap
 *   §8.4 item 2): what was written, when, and which recovery backup Undo would restore.
 * * [MigrationRepair]: what a database migration repaired (roadmap §8.5): counts by reason and the ids of the decks it
 *   moved — never names or contents (the screen looks the names up).
 * Both are small JSON files in the app's no-backup directory, written atomically (a temporary file, then a rename).
 */

private val recordJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** A committed restore, merge or import, as the summary shows it. */
@Serializable
data class CompletedTransfer(
    val operation: TransferOperation,
    val finishedAt: Long,
    /** A restore: its counts. */
    val restored: RestoredCounts? = null,
    /** A merge or an import: what it added. */
    val added: TransferCounts? = null,
    /** The file name of the recovery backup made just before, when one was made. */
    val recoveryBackupFile: String? = null
)

/** What a restore wrote (as [TransferOutcome.Restored]). */
@Serializable
data class RestoredCounts(
    val cards: Int,
    val decks: Int,
    val workspaces: Int,
    val reviewRecords: Int,
    val books: Int,
    val chapters: Int,
    val repairedLinks: Int,
    val workspaceSelected: Boolean
)

/** The [CompletedTransfer] of a committed [result] finished at [now], or null when nothing was committed. */
fun completedTransferOf(result: ImportResult, now: Long): CompletedTransfer? = when (val o = result.outcome) {
    is TransferOutcome.Restored -> CompletedTransfer(
        result.operation, now,
        restored = RestoredCounts(o.cards, o.decks, o.workspaces, o.reviewRecords, o.books, o.chapters, o.repairedLinks, o.workspaceSelected),
        recoveryBackupFile = result.recoveryBackup?.file?.name
    )
    is TransferOutcome.Added -> CompletedTransfer(result.operation, now, added = o.counts, recoveryBackupFile = result.recoveryBackup?.file?.name)
    else -> null
}

/** One JSON record in [file], read and replaced atomically. Unreadable records read as absent. */
private class RecordFile<T>(private val file: File, private val read: (String) -> T, private val write: (T) -> String) {
    @Synchronized
    fun get(): T? = runCatching { if (file.isFile) read(file.readText()) else null }.getOrNull()

    @Synchronized
    fun put(value: T) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(write(value))
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "the record could not be saved" }
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }
}

/** The last committed restore, merge or import. */
class CompletedTransferStore(directory: File) {
    private val record = RecordFile(
        File(directory, "last-transfer.json"),
        { recordJson.decodeFromString(CompletedTransfer.serializer(), it) },
        { recordJson.encodeToString(it) }
    )

    fun last(): CompletedTransfer? = record.get()
    fun record(transfer: CompletedTransfer) = record.put(transfer)
    fun dismiss() = record.clear()
}

/** What a migration repaired: how many links for each reason, and the decks it moved to the top level. */
@Serializable
data class MigrationRepair(
    val fromVersion: Int,
    val toVersion: Int,
    val repairedAt: Long,
    /** Reason name (`HierarchyRepair.Reason`) -> count. */
    val reasons: Map<String, Int>,
    /** The decks that are now top level (ids only). */
    val movedDeckIds: List<Long>,
    /** The one-time notice after the update was shown. */
    val noticeShown: Boolean = false
) {
    val total: Int get() = reasons.values.sum()
}

/**
 * The record of a migration's repairs. A migration runs inside Room's transaction, which can still roll back after the
 * migration code returns, so it writes a **pending** record ([recordPending]); the database's first successful open
 * confirms it ([confirmPending]). A pending record of a migration that did not commit is replaced by the next one.
 */
class MigrationRepairStore(directory: File) {
    private val pending = RecordFile(File(directory, "migration-repair.pending.json"), ::decode, ::encode)
    private val confirmed = RecordFile(File(directory, "migration-repair.json"), ::decode, ::encode)

    private fun decode(text: String) = recordJson.decodeFromString(MigrationRepair.serializer(), text)
    private fun encode(value: MigrationRepair) = recordJson.encodeToString(value)

    fun recordPending(repair: MigrationRepair) = pending.put(repair)

    /** After the database opened: a pending record becomes the record shown (only when something was repaired). */
    fun confirmPending() {
        val repair = pending.get() ?: return
        if (repair.total > 0) confirmed.put(repair)
        pending.clear()
    }

    fun current(): MigrationRepair? = confirmed.get()

    fun markNoticeShown() {
        val repair = confirmed.get() ?: return
        if (!repair.noticeShown) confirmed.put(repair.copy(noticeShown = true))
    }

    fun dismiss() = confirmed.clear()
}
