package com.rahmanilab.yamora.ui.backup

import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.IdentityKind
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import com.rahmanilab.yamora.data.backup.ReferenceKind
import com.rahmanilab.yamora.data.backup.ReferenceProblem
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.ui.UiText

/**
 * B2.6 (M1): the words for the structured results of restores, merges and imports — in the app's language, with plurals
 * (roadmap §8.4 item 2). The data layer reports kinds and counts only; everything the user reads is worded here.
 */
object TransferText {

    /** One message for [result]: what was done, or why nothing was. */
    fun result(result: ImportResult): UiText = when (val o = result.outcome) {
        is TransferOutcome.Refused -> UiText.join(listOf(problem(o.problem), UiText.of(R.string.transfer_not_changed)))
        TransferOutcome.EmptyBackup -> UiText.of(R.string.transfer_empty_backup)
        TransferOutcome.RecoveryUnavailable -> UiText.of(R.string.transfer_recovery_unavailable)
        is TransferOutcome.RecoveryBackupFailed ->
            UiText.join(listOf(UiText.of(R.string.transfer_recovery_failed), UiText.of(recoveryReasonRes(o.reason)), UiText.of(R.string.transfer_not_changed)))
        TransferOutcome.RecoveryBackupDamaged -> UiText.join(listOf(UiText.of(R.string.transfer_recovery_damaged), UiText.of(R.string.transfer_not_changed)))
        TransferOutcome.SettingsUnavailable -> UiText.join(listOf(UiText.of(R.string.transfer_settings_unavailable), UiText.of(R.string.transfer_not_changed)))
        TransferOutcome.Busy -> UiText.of(R.string.data_operation_busy)
        TransferOutcome.Stale -> UiText.of(R.string.transfer_stale)
        TransferOutcome.Unresolved -> UiText.of(R.string.transfer_unresolved)
        is TransferOutcome.Failed -> UiText.join(
            listOf(UiText.of(failed(result.operation)), UiText.of(R.string.transfer_not_changed), UiText.of(R.string.transfer_technical, o.technical))
        )
        is TransferOutcome.Restored -> UiText.join(restored(o))
        is TransferOutcome.Added -> added(result.operation, o.counts)
    }

    /** What a restore did, sentence by sentence. */
    fun restored(o: TransferOutcome.Restored): List<UiText> = buildList {
        add(UiText.plural(R.plurals.transfer_restored, o.cards, o.cards))
        // The rest of what was restored (M1: the summary gives decks, workspaces and review records too).
        val also = buildList {
            if (o.decks > 0) add(UiText.plural(R.plurals.decks_count, o.decks, o.decks))
            if (o.workspaces > 0) add(UiText.plural(R.plurals.transfer_count_workspaces, o.workspaces, o.workspaces))
            if (o.reviewRecords > 0) add(UiText.plural(R.plurals.transfer_count_reviews, o.reviewRecords, o.reviewRecords))
            if (o.books > 0) add(UiText.plural(R.plurals.transfer_count_books, o.books, o.books))
            if (o.chapters > 0) add(UiText.plural(R.plurals.transfer_count_chapters, o.chapters, o.chapters))
        }
        if (also.isNotEmpty()) add(UiText.of(R.string.transfer_restored_also, UiText.list(R.string.transfer_list_separator, also)))
        if (o.repairedLinks > 0) add(UiText.plural(R.plurals.transfer_restored_repaired, o.repairedLinks, o.repairedLinks))
        if (!o.workspaceSelected) add(UiText.of(R.string.transfer_restored_choose_workspace))
    }

    /** What a merge or an import added, in one sentence. */
    fun added(operation: TransferOperation, counts: TransferCounts): UiText {
        val items = countItems(counts)
        if (counts.cardsAdded == 0 && counts.decksCreated == 0 && counts.books == 0 && counts.chapters == 0 && counts.workspacesCreated == 0) {
            return UiText.of(R.string.transfer_nothing_added)
        }
        val summary = if (operation == TransferOperation.MERGE) R.string.transfer_summary_merged else R.string.transfer_summary_imported
        return UiText.of(summary, UiText.list(R.string.transfer_list_separator, items))
    }

    /** The counts as short items ("12 cards added", …), the non-zero ones only, in a fixed order. */
    fun countItems(c: TransferCounts): List<UiText> = buildList {
        fun item(res: Int, n: Int) { if (n > 0) add(UiText.plural(res, n, n)) }
        item(R.plurals.transfer_count_cards_added, c.cardsAdded)
        item(R.plurals.transfer_count_schedules, c.schedules)
        item(R.plurals.transfer_count_reviews, c.reviewRecords)
        item(R.plurals.transfer_count_decks_created, c.decksCreated)
        item(R.plurals.transfer_count_decks_merged, c.decksMerged)
        item(R.plurals.transfer_count_workspaces_created, c.workspacesCreated)
        item(R.plurals.transfer_count_card_links, c.cardLinks)
        item(R.plurals.transfer_count_books, c.books)
        item(R.plurals.transfer_count_chapters, c.chapters)
        item(R.plurals.transfer_count_cards_kept, c.cardsAlreadyThere)
        item(R.plurals.transfer_count_cards_repeated, c.cardsRepeated)
        item(R.plurals.transfer_count_blank, c.blankCards)
        item(R.plurals.transfer_count_repaired, c.repairedLinks)
    }

    /** Why a file cannot be used. */
    fun problem(p: FileProblem): UiText = when (p) {
        FileProblem.NotAFullBackup -> UiText.of(R.string.transfer_problem_not_backup)
        FileProblem.SelectiveExport -> UiText.of(R.string.transfer_problem_selective)
        FileProblem.CardExport -> UiText.of(R.string.transfer_problem_card_export)
        is FileProblem.NewerFormat -> UiText.of(R.string.transfer_problem_newer, p.version)
        is FileProblem.UnknownFormat -> UiText.of(R.string.transfer_problem_unknown_format, p.version)
        FileProblem.Damaged -> UiText.of(R.string.transfer_problem_damaged)
        is FileProblem.LegacyMeaning -> when {
            p.notTextKey != null -> UiText.of(R.string.transfer_problem_legacy_not_text, p.card, p.notTextKey)
            p.position != null -> UiText.of(R.string.transfer_problem_legacy_two_at, p.card, p.position)
            else -> UiText.of(R.string.transfer_problem_legacy_two, p.card)
        }
        is FileProblem.RepeatedIdentities -> UiText.join(
            listOf(UiText.of(R.string.transfer_problem_repeated)) + p.conflicts.map { c ->
                val examples = if (c.count > c.examples.size) c.examples.joinToString(", ") + ", …" else c.examples.joinToString(", ")
                UiText.of(R.string.transfer_problem_item, UiText.of(identity(c.kind)), c.count, examples)
            }
        )
        is FileProblem.MissingReferences -> UiText.join(listOf(UiText.of(R.string.transfer_problem_missing_refs)) + references(p.problems))
        is FileProblem.ZeroIdReferences -> UiText.join(listOf(UiText.of(R.string.transfer_problem_zero_refs)) + references(p.problems))
        is FileProblem.TooLarge -> UiText.of(R.string.transfer_problem_too_large, UiText.Bytes(p.sizeBytes), UiText.Bytes(p.limitBytes))
        FileProblem.NotACardFile -> UiText.of(R.string.transfer_problem_not_card_file)
        FileProblem.NotABundle -> UiText.of(R.string.import_invalid)
        FileProblem.Unreadable -> UiText.of(R.string.transfer_problem_unreadable)
    }

    private fun references(problems: List<ReferenceProblem>): List<UiText> =
        problems.map { UiText.of(R.string.transfer_problem_count, UiText.of(reference(it.kind)), it.count) }

    private fun identity(kind: IdentityKind): Int = when (kind) {
        IdentityKind.WORKSPACE_ID -> R.string.transfer_identity_workspace_id
        IdentityKind.WORKSPACE_LANGUAGES_AND_NAME -> R.string.transfer_identity_workspace_languages
        IdentityKind.DECK_ID -> R.string.transfer_identity_deck_id
        IdentityKind.CARD_ID -> R.string.transfer_identity_card_id
        IdentityKind.CARD_SCHEDULE -> R.string.transfer_identity_card_schedule
        IdentityKind.TAG_ID -> R.string.transfer_identity_tag_id
        IdentityKind.TAG_NAME -> R.string.transfer_identity_tag_name
        IdentityKind.TAG_LINK -> R.string.transfer_identity_tag_link
        IdentityKind.CARD_LINK -> R.string.transfer_identity_card_link
        IdentityKind.REVIEW_LOG_ID -> R.string.transfer_identity_review_log_id
        IdentityKind.BOOK_ID -> R.string.transfer_identity_book_id
        IdentityKind.CHAPTER_ID -> R.string.transfer_identity_chapter_id
    }

    private fun reference(kind: ReferenceKind): Int = when (kind) {
        ReferenceKind.REPEATED_DECK_ID -> R.string.transfer_identity_deck_id
        ReferenceKind.CARD_TO_DECK -> R.string.transfer_ref_card_deck
        ReferenceKind.SCHEDULE_TO_CARD -> R.string.transfer_ref_schedule_card
        ReferenceKind.REVIEW_LOG_TO_CARD -> R.string.transfer_ref_review_card
        ReferenceKind.TAG_LINK_TO_CARD_OR_TAG -> R.string.transfer_ref_tag_link
        ReferenceKind.CARD_LINK_TO_CARD -> R.string.transfer_ref_card_link
        ReferenceKind.CHAPTER_TO_BOOK -> R.string.transfer_ref_chapter_book
    }

    /** Why a recovery backup could not be made, as a sentence (M2: a merge or group that changed nothing because of it). */
    fun recoveryReason(reason: RecoveryBackupException.Reason): UiText = UiText.of(recoveryReasonRes(reason))

    private fun recoveryReasonRes(reason: RecoveryBackupException.Reason): Int = when (reason) {
        RecoveryBackupException.Reason.INSUFFICIENT_SPACE -> R.string.transfer_recovery_reason_space
        RecoveryBackupException.Reason.WRITE_FAILED -> R.string.transfer_recovery_reason_write
        RecoveryBackupException.Reason.VERIFICATION_FAILED -> R.string.transfer_recovery_reason_verify
        RecoveryBackupException.Reason.PUBLISH_FAILED -> R.string.transfer_recovery_reason_publish
    }

    private fun failed(operation: TransferOperation): Int = when (operation) {
        TransferOperation.RESTORE -> R.string.transfer_failed_restore
        TransferOperation.MERGE -> R.string.transfer_failed_merge
        TransferOperation.RECOVERY_RESTORE -> R.string.transfer_failed_recovery
        TransferOperation.IMPORT_CARDS, TransferOperation.IMPORT_SELECTION -> R.string.transfer_failed_import
    }

    /** The name of an operation, for the last-operation summary. */
    fun operationName(operation: TransferOperation): Int = when (operation) {
        TransferOperation.RESTORE -> R.string.backup_op_restore
        TransferOperation.MERGE -> R.string.backup_op_merge
        TransferOperation.RECOVERY_RESTORE -> R.string.backup_op_recovery
        TransferOperation.IMPORT_CARDS -> R.string.backup_op_import_cards
        TransferOperation.IMPORT_SELECTION -> R.string.backup_op_import_selection
    }
}
