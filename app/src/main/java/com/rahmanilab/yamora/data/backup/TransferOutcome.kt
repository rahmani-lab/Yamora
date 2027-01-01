package com.rahmanilab.yamora.data.backup

/*
 * B2.6 (M1): what a restore, a merge or an import did, or why it did not run — **structured**, never a finished English
 * sentence (roadmap §8.4 item 2). The UI words it in the app's language with plurals and keeps the last one as the
 * restore-completion summary.
 */

/** The operation a result belongs to (the UI names it: "Restore failed…", "Merge failed…"). */
enum class TransferOperation { RESTORE, MERGE, RECOVERY_RESTORE, IMPORT_CARDS, IMPORT_SELECTION }

/** What was written, or would be (a preview). Every field is a count. */
@kotlinx.serialization.Serializable
data class TransferCounts(
    val workspacesCreated: Int = 0,
    /** Existing workspaces that received content. */
    val workspacesUsed: Int = 0,
    val decksCreated: Int = 0,
    /** Source decks added into an existing deck. */
    val decksMerged: Int = 0,
    val cardsAdded: Int = 0,
    /** Cards already in their deck: kept as they are, never overwritten. */
    val cardsAlreadyThere: Int = 0,
    /** Cards the source holds twice for one deck: added once. */
    val cardsRepeated: Int = 0,
    /** Rows without a word: not cards. */
    val blankCards: Int = 0,
    /** Added cards that bring their own schedule (the rest start as new). */
    val schedules: Int = 0,
    val reviewRecords: Int = 0,
    val tagLinks: Int = 0,
    val cardLinks: Int = 0,
    val books: Int = 0,
    val chapters: Int = 0,
    /** Source deck links repaired before the import (missing, self, other-workspace or looping parents). */
    val repairedLinks: Int = 0
)

/** The result of a restore, a merge or an import. */
sealed interface TransferOutcome {

    // ------------------------------------------------ nothing was changed

    /** The file was refused before anything was written. */
    data class Refused(val problem: FileProblem) : TransferOutcome

    /** A valid backup without learning data: restoring it needs the user's confirmation. */
    data object EmptyBackup : TransferOutcome

    /** Recovery backups were requested but are not available. */
    data object RecoveryUnavailable : TransferOutcome

    /** The recovery backup could not be written, so the operation did not run. */
    data class RecoveryBackupFailed(val reason: RecoveryBackupException.Reason) : TransferOutcome

    /** A recovery backup no longer matches its checksum (damaged or incomplete). */
    data object RecoveryBackupDamaged : TransferOutcome

    /** The app's settings could not be saved before the restore. */
    data object SettingsUnavailable : TransferOutcome

    /** Another restore, merge or import is running. */
    data object Busy : TransferOutcome

    /** The data (or the file) changed after the preview: nothing was done; the preview must be made again. */
    data object Stale : TransferOutcome

    /** The preview still has choices to make. */
    data object Unresolved : TransferOutcome

    /** Failed and rolled back. [technical] is the exception's class name, for support only. */
    data class Failed(val technical: String) : TransferOutcome

    // ------------------------------------------------ committed

    /**
     * Restored: the current data was replaced by the backup. [repairedLinks] deck links of older data were repaired
     * (those decks are top level). [workspaceSelected]: the restored workspace became the active one (otherwise the
     * user picks it in Settings).
     */
    data class Restored(
        val cards: Int,
        val decks: Int,
        val workspaces: Int,
        val reviewRecords: Int,
        val books: Int,
        val chapters: Int,
        val repairedLinks: Int,
        val workspaceSelected: Boolean
    ) : TransferOutcome

    /** Added to the current data (a merge, a card-file import or a selective import). */
    data class Added(val counts: TransferCounts) : TransferOutcome

    val committed: Boolean get() = this is Restored || this is Added
}

/** Outcome of an import, restore or merge. */
data class ImportResult(
    val operation: TransferOperation,
    val outcome: TransferOutcome,
    /** Full restore / merge only: the recovery backup made before the operation, when one was requested and published. */
    val recoveryBackup: RecoveryBackup? = null
) {
    val success: Boolean get() = outcome.committed

    /**
     * Full restore only: the file is a valid backup that holds no learning data, so restoring it would leave an empty
     * database. Nothing was changed; the caller must ask the user and call again with `allowEmptyBackup = true`.
     */
    val needsEmptyBackupConfirmation: Boolean get() = outcome == TransferOutcome.EmptyBackup

    /** Cards restored or added. */
    val imported: Int
        get() = when (outcome) {
            is TransferOutcome.Restored -> outcome.cards
            is TransferOutcome.Added -> outcome.counts.cardsAdded
            else -> 0
        }

    /** Cards not added: already there, repeated in the source, or blank. */
    val skipped: Int
        get() = (outcome as? TransferOutcome.Added)?.counts?.let { it.cardsAlreadyThere + it.cardsRepeated + it.blankCards } ?: 0
}

/**
 * What a merge or an import would write ([computation] and its counts), with the choices made ([choices]) and those still
 * to make ([overview]). The commit writes exactly this or nothing ([TransferOutcome.Stale]).
 */
class TransferPreview internal constructor(
    val operation: TransferOperation,
    val choices: com.rahmanilab.yamora.domain.transfer.TransferChoices,
    val computation: TransferComputation,
    val overview: TransferOverview,
    /** A card file or a selection: the parsed source itself (bounded by [ImportLimits]); null for a full backup. */
    internal val retained: TransferSource?,
    /** A full backup: the SHA-256 of the file, which the commit reads again and must find unchanged. */
    internal val digest: String?,
    internal val sizeBytes: Long?
) {
    val isResolved: Boolean get() = computation.isResolved
    val counts: TransferCounts? get() = computation.counts
}
