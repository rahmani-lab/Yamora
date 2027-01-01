package com.rahmanilab.yamora.ui.backup

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.IdentityConflict
import com.rahmanilab.yamora.data.backup.IdentityKind
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import com.rahmanilab.yamora.data.backup.ReferenceKind
import com.rahmanilab.yamora.data.backup.ReferenceProblem
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferOutcome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * **Operation results in the ten UI locales (B2.6, M1).** Every outcome and every refusal, with plural counts (0, 1, 2,
 * 3, 5, 11, 100: every CLDR plural category of the ten languages), is worded from resources in each locale without a
 * formatting error, never empty, and — for every language but English — not the English text.
 */
@RunWith(AndroidJUnit4::class)
class TransferTextLocalesTest {

    private val app: Context get() = ApplicationProvider.getApplicationContext()
    private val locales = listOf("en", "de", "es", "fr", "tr", "ja", "ko", "zh", "ar", "fa")

    private fun context(tag: String): Context {
        val config = Configuration(app.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return app.createConfigurationContext(config)
    }

    private fun counts(n: Int) = TransferCounts(
        workspacesCreated = n, workspacesUsed = n, decksCreated = n, decksMerged = n, cardsAdded = n, cardsAlreadyThere = n,
        cardsRepeated = n, blankCards = n, schedules = n, reviewRecords = n, tagLinks = n, cardLinks = n, books = n,
        chapters = n, repairedLinks = n
    )

    private val quantities = listOf(0, 1, 2, 3, 5, 11, 100)

    private val results: List<ImportResult> = buildList {
        for (n in quantities) {
            for (op in listOf(TransferOperation.MERGE, TransferOperation.IMPORT_CARDS, TransferOperation.IMPORT_SELECTION)) {
                add(ImportResult(op, TransferOutcome.Added(counts(n))))
            }
            add(ImportResult(TransferOperation.RESTORE, TransferOutcome.Restored(n, n, n, n, n, n, n, workspaceSelected = n % 2 == 0)))
            add(ImportResult(TransferOperation.RECOVERY_RESTORE, TransferOutcome.Restored(n, n, n, n, n, n, 0, workspaceSelected = true)))
        }
        for (op in TransferOperation.entries) {
            for (o in listOf(
                TransferOutcome.EmptyBackup, TransferOutcome.RecoveryUnavailable, TransferOutcome.RecoveryBackupDamaged,
                TransferOutcome.SettingsUnavailable, TransferOutcome.Busy, TransferOutcome.Stale, TransferOutcome.Unresolved,
                TransferOutcome.Failed("IllegalStateException")
            ) + RecoveryBackupException.Reason.entries.map { TransferOutcome.RecoveryBackupFailed(it) }) add(ImportResult(op, o))
        }
    }

    private val problems: List<FileProblem> = buildList {
        addAll(listOf(FileProblem.NotAFullBackup, FileProblem.SelectiveExport, FileProblem.CardExport, FileProblem.NewerFormat(9), FileProblem.UnknownFormat(0), FileProblem.Damaged))
        addAll(listOf(FileProblem.LegacyMeaning("Zürich", null, null), FileProblem.LegacyMeaning("Zürich", 6, null), FileProblem.LegacyMeaning("w", null, "persianMeaning")))
        for (n in quantities.filter { it > 0 }) {
            add(FileProblem.RepeatedIdentities(IdentityKind.entries.map { IdentityConflict(it, n, listOf("1", "2", "3").take(minOf(n, 3))) }))
            add(FileProblem.MissingReferences(ReferenceKind.entries.map { ReferenceProblem(it, n) }))
            add(FileProblem.ZeroIdReferences(ReferenceKind.entries.map { ReferenceProblem(it, n) }))
        }
        addAll(listOf(FileProblem.TooLarge(90L * 1024 * 1024, 64L * 1024 * 1024), FileProblem.NotACardFile, FileProblem.NotABundle, FileProblem.Unreadable))
    }

    @Test
    fun everyResultAndProblemIsWordedInEveryLocale() {
        val english = context("en")
        val texts = results.map { TransferText.result(it) } + problems.map { TransferText.problem(it) }
        val inEnglish = texts.map { it.resolve(english) }
        for (tag in locales) {
            val ctx = context(tag)
            texts.forEachIndexed { i, text ->
                val worded = runCatching { text.resolve(ctx) }.getOrElse { throw AssertionError("$tag: #$i (${inEnglish[i]}) cannot be worded", it) }
                assertTrue("$tag: #$i is empty", worded.isNotBlank())
                assertFalse("$tag: #$i leaves a placeholder: $worded", Regex("%(\\d+\\$)?[sd]").containsMatchIn(worded))
            }
        }
        for (tag in locales - "en") {
            val ctx = context(tag)
            val summary = TransferText.result(ImportResult(TransferOperation.MERGE, TransferOutcome.Added(counts(5))))
            assertNotEquals("$tag: the merge summary is translated", summary.resolve(english), summary.resolve(ctx))
            val refusal = TransferText.problem(FileProblem.Damaged)
            assertNotEquals("$tag: a refusal is translated", refusal.resolve(english), refusal.resolve(ctx))
        }
    }

    @Test
    fun everyOperationHasAName() {
        for (tag in locales) {
            val ctx = context(tag)
            for (op in TransferOperation.entries) assertTrue("$tag: $op", ctx.getString(TransferText.operationName(op)).isNotBlank())
        }
    }
}
