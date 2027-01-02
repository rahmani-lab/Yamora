package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import kotlinx.coroutines.CancellationException

/**
 * **Merge and Group Decks** end to end (M2): the preview, then the operation in the data-operation slot (at most one
 * restore, merge, import or reorganization at a time), with its recovery backup and the new deck's daily-review setting.
 *
 * * The preview and the commit read the daily-review exclusions as they are, so a change to them makes the preview
 *   stale (R-6).
 * * The recovery backup, if requested (checked by default, D-3), is made inside the operation's write transaction, so
 *   it is exactly the state the operation starts from; if it fails, nothing changes (R-5).
 * * The new deck's daily-review setting is applied right after the commit (R-3). A group leaves every moved deck's own
 *   setting as it is.
 */
class DeckReorganizer(
    private val operations: DeckOperations,
    private val settings: SettingsRepository,
    private val importExport: ImportExportRepository
) {
    suspend fun preview(request: ReorganizationRequest): ReorganizationPlan =
        operations.previewReorganization(request, settings.currentExcludedDeckIds())

    /** The outcome, and whether the new deck's daily-review setting could be applied ([Result.dailyReviewApplied]). */
    data class Result(val outcome: ReorganizationOutcome, val dailyReviewApplied: Boolean = true)

    suspend fun reorganize(preview: ReorganizationPreview, recoveryBackup: Boolean): Result =
        DataOperations.runExclusive(DataOperations.Kind.REORGANIZE, busy = { Result(ReorganizationOutcome.Busy) }) {
            val outcome = operations.reorganize(
                preview,
                excludedNow = { settings.currentExcludedDeckIds() },
                recoveryBackup = if (recoveryBackup) ({ importExport.recoveryBackupInTransaction(RecoveryOperation.REORGANIZE) }) else null
            )
            var applied = true
            if (outcome is ReorganizationOutcome.Done && !preview.includeInDailyReview) {
                applied = try {
                    settings.setDeckIncludedInGlobal(outcome.newDeckId, included = false)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false // the deck exists and is in the daily review; the result says so, and its menu can change it
                }
            }
            Result(outcome, applied)
        }
}
