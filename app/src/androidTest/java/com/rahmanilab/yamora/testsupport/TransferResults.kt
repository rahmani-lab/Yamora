package com.rahmanilab.yamora.testsupport

import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.IdentityKind
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.ImportExportRepository.PreviewResult
import com.rahmanilab.yamora.data.backup.ReferenceKind
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.data.backup.TransferPreview
import com.rahmanilab.yamora.domain.transfer.TransferChoices

/*
 * B2.6: results are structured (the UI words them), so tests assert the facts — counts, kinds — instead of English
 * sentences. These helpers read them; [message] is only for assertion failure messages.
 */

/** The structured result, for assertion messages. */
val ImportResult.message: String get() = "$operation: $outcome"

/** A restore's result (fails the test when it is not one). */
val ImportResult.restored: TransferOutcome.Restored
    get() = outcome as? TransferOutcome.Restored ?: throw AssertionError("not restored: $message")

/** What a merge or an import added (fails the test when nothing was committed). */
val ImportResult.added: TransferCounts
    get() = (outcome as? TransferOutcome.Added)?.counts ?: throw AssertionError("nothing added: $message")

/** Why the file was refused (fails the test when it was not refused). */
val ImportResult.problem: FileProblem
    get() = (outcome as? TransferOutcome.Refused)?.problem ?: throw AssertionError("not refused: $message")

/** Nothing was changed: the result is not a committed one. */
val ImportResult.unchanged: Boolean get() = !outcome.committed

/** The file was refused for repeating identities of [kind]. */
fun FileProblem.repeats(kind: IdentityKind): Boolean =
    this is FileProblem.RepeatedIdentities && conflicts.any { it.kind == kind }

/** The file was refused (restore) for [count] references of [kind] to records it does not hold. */
fun FileProblem.missing(kind: ReferenceKind, count: Int? = null): Boolean =
    this is FileProblem.MissingReferences && problems.any { it.kind == kind && (count == null || it.count == count) }

/** The file was refused (merge) for [count] references of [kind] to the id 0. */
fun FileProblem.zeroReferences(kind: ReferenceKind, count: Int? = null): Boolean =
    this is FileProblem.ZeroIdReferences && problems.any { it.kind == kind && (count == null || it.count == count) }

/** The merge preview of the backup [text] (fails the test when the file is refused or another operation runs). */
suspend fun ImportExportRepository.mergePreviewOf(text: String, choices: TransferChoices = TransferChoices()): TransferPreview =
    when (val p = previewMerge(BackupSource.of(text), text.length.toLong(), choices)) {
        is PreviewResult.Ready -> p.preview
        else -> throw AssertionError("no merge preview: $p")
    }
