package com.rahmanilab.yamora.data.backup

import androidx.annotation.VisibleForTesting
import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.toDeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair
import com.rahmanilab.yamora.domain.model.CardType
import com.rahmanilab.yamora.domain.model.Example
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Imports and exports card data and full backups.
 *
 * The UI drives all file access through the Storage Access Framework, so exports can be written to
 * (and imports read from) any location the user picks — including cloud providers such as Google
 * Drive or Dropbox, which is how Yamora offers "cloud backup" without bundling any account SDK.
 *
 * **Adding data from a file (B2.6, M1)** — a full-backup merge, or a card file — is previewed first ([previewMerge],
 * [previewCardFile]): the file is planned against the current data ([TransferEngine]) and the preview states exactly
 * what will be written, with the choices to make when a workspace or a deck has no single match (OD-9). The commit
 * plans again inside its write transaction and refuses ([TransferOutcome.Stale]) unless the plan is the preview's, so
 * the preview and the result agree. Results are structured ([TransferOutcome]); the UI words them.
 */
class ImportExportRepository(
    private val db: YamoraDatabase,
    private val deckRepository: DeckRepository,
    private val cardRepository: CardRepository,
    private val settingsRepository: SettingsRepository,
    /** Where recovery (safety) backups are kept; null only in tests that do not use them. */
    private val recoveryBackups: RecoveryBackupStore? = null
) {

    /**
     * Whether a destructive or bulk operation first saves a recovery backup of the current data. There is no default:
     * every caller states its choice, so an enabled safety backup can never be skipped by omission.
     */
    enum class SafetyBackup { CREATE, SKIP }

    private val engine = TransferEngine(db)

    // ---------------------------------------------------------------- one bulk operation at a time

    private suspend fun exclusive(kind: DataOperations.Kind, operation: TransferOperation, block: suspend () -> ImportResult): ImportResult =
        DataOperations.runExclusive(kind, { ImportResult(operation, TransferOutcome.Busy) }, block)

    /** The real stages of a restore or merge, reported as they start (for an honest progress display). */
    enum class Phase {
        CHECKING,
        /** Writing the recovery backup of the current data (only when one was requested). */
        SAVING_RECOVERY_BACKUP,
        /** Restore: deleting the current data and inserting the backup (rolled back if anything fails). */
        REPLACING,
        /** Merge: adding the backup's data (rolled back if anything fails). */
        MERGING,
        /** Import of a card file or a selection: adding its cards (rolled back if anything fails). */
        IMPORTING,
        /** Restore: committed; updating preferences. Cannot be cancelled. */
        FINISHING
    }

    /** Replaces the database with a full backup read from [source] (see [restoreBackupNow]); refused while another data operation runs. */
    suspend fun restoreBackup(
        source: BackupSource,
        sizeBytes: Long?,
        safetyBackup: SafetyBackup,
        allowEmptyBackup: Boolean = false,
        progress: (Phase) -> Unit = {}
    ): ImportResult = exclusive(DataOperations.Kind.RESTORE, TransferOperation.RESTORE) {
        restoreBackupNow(source, sizeBytes, safetyBackup, allowEmptyBackup, progress, RecoveryOperation.RESTORE)
    }

    /**
     * Reads [source] as a full backup without changing anything (for the confirmation dialog, and as the first step of
     * every restore and merge). Runs on the IO dispatcher; a cancelled caller stops it between reads.
     */
    suspend fun inspectBackup(source: BackupSource, sizeBytes: Long?): FullBackupCheck = inspectDigested(source, sizeBytes).first

    /** [inspectBackup], with the SHA-256 of the bytes read (to recognise the same file again at the commit). */
    private suspend fun inspectDigested(source: BackupSource, sizeBytes: Long?): Pair<FullBackupCheck, String> = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        val digest = MessageDigest.getInstance("SHA-256")
        var reads = 0
        val check = readFullBackup(
            BackupSource {
                // The first read is the one that decodes; a second one (naming a rejected file) must not change the digest.
                val stream = CancellableInputStream(source.open(), job)
                if (reads++ == 0) DigestInputStream(stream, digest) else stream
            },
            json,
            sizeBytes
        )
        check to digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun restoreBackupJson(text: String, safetyBackup: SafetyBackup, allowEmptyBackup: Boolean = false): ImportResult =
        restoreBackup(BackupSource.of(text), text.length.toLong(), safetyBackup, allowEmptyBackup)

    /**
     * Restores a recovery backup (from the Recovery backups screen, or Undo) through the same validated, atomic pipeline.
     * The safety backup taken first, if requested, is labelled "before restoring a recovery backup". A recovery backup
     * of an empty database is a legitimate state to return to, so no empty-backup confirmation is asked here (the screen
     * asks before calling). Its SHA-256 is checked against the metadata first.
     */
    suspend fun restoreRecoveryBackup(backup: RecoveryBackup, safetyBackup: SafetyBackup, progress: (Phase) -> Unit = {}): ImportResult =
        exclusive(DataOperations.Kind.RESTORE, TransferOperation.RECOVERY_RESTORE) {
            progress(Phase.CHECKING)
            // The file must still be exactly what was published: a damaged byte inside a word would otherwise parse.
            val expected = backup.sha256
            if (expected != null && withContext(Dispatchers.IO) { runCatching { sha256Of(backup.file) }.getOrNull() } != expected) {
                return@exclusive ImportResult(TransferOperation.RECOVERY_RESTORE, TransferOutcome.RecoveryBackupDamaged)
            }
            restoreBackupNow(BackupSource.of(backup.file), backup.file.length(), safetyBackup, true, progress, RecoveryOperation.RECOVERY)
        }

    private val json = FullBackupJson

    // ---------------------------------------------------------------- exports

    /** The workspace the user is currently in, or null on a fresh install. */
    private suspend fun activeWorkspace(): LanguagePairEntity? {
        val id = settingsRepository.currentActivePairId()
        return db.languagePairDao().getById(id) ?: db.languagePairDao().getAll().firstOrNull()
    }

    private suspend fun isGeneralActive(): Boolean =
        activeWorkspace()?.mode == WorkspaceMode.GENERAL.name

    /** Cards to export: everything in language mode, only the active workspace's cards in general mode; with every deck's path. */
    private suspend fun cardsToExport(general: Boolean): Pair<List<CardWithDetails>, Map<Long, List<String>>> {
        val allDecks = db.deckDao().getAll()
        val forest = DeckForest.build(allDecks.map { it.toDeckRecord() })
        val all = db.cardDao().getAllWithDetails()
        val pairId = activeWorkspace()?.id
        val decks = (if (general) allDecks.filter { it.languagePairId == pairId } else allDecks)
            .associate { it.id to forest.pathNamesOf(it.id).ifEmpty { listOf(it.name) } }
        return (if (general) all.filter { it.card.deckId in decks } else all) to decks
    }

    suspend fun exportCardsJson(): String {
        val general = isGeneralActive()
        val (cards, paths) = cardsToExport(general)
        val now = System.currentTimeMillis()
        if (general) {
            // Clean Front/Back; cardType is kept so the file round-trips.
            val dtos = cards.map {
                val path = paths[it.card.deckId].orEmpty()
                GeneralCardDto(
                    front = it.card.word,
                    back = it.card.meaning,
                    deck = path.lastOrNull().orEmpty(),
                    deckPath = path,
                    tags = it.tags.map { t -> t.name },
                    cardType = it.card.cardType
                )
            }
            return json.encodeToString(GeneralCardsExport(exportedAt = now, cards = dtos))
        }
        val dtos = cards.map { it.toExportDto(paths[it.card.deckId].orEmpty()) }
        return json.encodeToString(CardsExport(exportedAt = now, cards = dtos))
    }

    suspend fun exportCardsCsv(): String {
        val general = isGeneralActive()
        val (cards, paths) = cardsToExport(general)
        return if (general) Csv.exportGeneral(cards, paths) else Csv.export(cards, paths)
    }

    suspend fun exportBackupJson(): String = json.encodeToString(currentBackupData())

    /** Every table as a full backup. Call it inside a transaction when the rows must form one consistent state. */
    private suspend fun currentBackupData(): BackupData {
        return BackupData(
            exportedAt = System.currentTimeMillis(),
            languagePairs = db.languagePairDao().getAll(),
            decks = db.deckDao().getAll(),
            cards = db.cardDao().getAllCards(),
            schedules = db.cardScheduleDao().getAll(),
            tags = db.tagDao().getAllTags(),
            cardTags = db.tagDao().getAllCrossRefs(),
            cardLinks = db.cardLinkDao().getAll(),
            reviewLogs = db.reviewLogDao().getAll(),
            readingBooks = db.readingDao().getAllBooks(),
            readingChapters = db.readingDao().getAllChapters()
        )
    }

    /**
     * Snapshot + recovery backup. **Must run inside a database transaction**: the write lock it holds keeps every other
     * writer out, so the snapshot is one consistent state and nothing changes between it and the caller's next step.
     * File-system effects are not undone by a rollback: a published backup stays (it is a valid copy of data that is
     * then still current). Throws [RecoveryBackupException] when nothing could be published.
     */
    /**
     * The recovery backup of the current data, made **inside** the caller's write transaction (M2: Merge and Group,
     * `DeckOperations.reorganize`): under the write lock, so it is exactly the state the operation then changes.
     */
    internal suspend fun recoveryBackupInTransaction(operation: RecoveryOperation): RecoveryBackup = createRecoveryBackupInTransaction(operation)

    private suspend fun createRecoveryBackupInTransaction(operation: RecoveryOperation): RecoveryBackup {
        val store = checkNotNull(recoveryBackups)
        check(db.openHelper.writableDatabase.inTransaction()) { "the recovery snapshot must be taken inside the transaction" }
        val snapshot = currentBackupData()
        store.cleanUpIncomplete() // safe: creations are serialised by this transaction's write lock
        return store.create(snapshot, operation, estimatedBackupBytes(snapshot))
    }

    /** A generous size estimate for the free-space check (pretty-printed JSON). */
    private fun estimatedBackupBytes(b: BackupData): Long =
        2_000L * b.cards.size + 300L * (b.schedules.size + b.reviewLogs.size + b.cardTags.size + b.cardLinks.size + b.tags.size + b.decks.size) +
            b.readingChapters.sumOf { 2L * it.content.length + 500 } + 64 * 1024

    // ---------------------------------------------------------------- previews (B2.6)

    /** A preview, or why there is none. */
    sealed interface PreviewResult {
        data class Ready(val preview: TransferPreview) : PreviewResult
        data class Refused(val problem: FileProblem) : PreviewResult
        /** Another restore, merge or import is running: a preview would wait for it, so none is made. */
        data object Busy : PreviewResult
    }

    private val busyNow: Boolean get() = DataOperations.running.value != null

    private suspend fun preview(
        operation: TransferOperation,
        source: TransferSource,
        choices: TransferChoices,
        retain: Boolean,
        digest: String?,
        sizeBytes: Long?
    ): TransferPreview = db.withTransaction {
        val workspace = settingsRepository.currentActivePairId()
        val computation = engine.compute(source, choices, workspace)
        val overview = engine.overview(source, computation, workspace)
        TransferPreview(operation, choices, computation, overview, if (retain) source else null, digest, sizeBytes)
    }

    // ---------------------------------------------------------------- card files

    /** What a card file is read as. */
    enum class CardFileFormat {
        /** A JSON card export (or a bare list of cards) — or, when it is not JSON, CSV. */
        CARDS,
        /** Anki's "Notes in Plain Text": `front <tab> back [<tab> tags]`, `#` header lines ignored, HTML stripped. */
        ANKI_TEXT
    }

    /**
     * Previews importing the card file [text] into the active workspace (see [cardFileSource]): its decks at their paths,
     * cards already there kept as they are. Nothing is written.
     */
    suspend fun previewCardFile(text: String, format: CardFileFormat, choices: TransferChoices = TransferChoices()): PreviewResult =
        if (busyNow) PreviewResult.Busy else previewCardFileNow(text, format, choices)

    private suspend fun previewCardFileNow(text: String, format: CardFileFormat, choices: TransferChoices): PreviewResult {
        val rows = when (format) {
            CardFileFormat.ANKI_TEXT -> parseAnkiText(text)
            CardFileFormat.CARDS -> try {
                val trimmed = text.trimStart()
                if (trimmed.startsWith("{") || trimmed.startsWith("[")) parseCardsJson(text, json) else Csv.parse(text)
            } catch (e: LegacyMeaningException) {
                return PreviewResult.Refused(e.problem)
            } catch (e: Exception) {
                null
            }
        } ?: return PreviewResult.Refused(FileProblem.NotACardFile)
        val defaultType = if (isGeneralActive()) CardType.FREEFORM else CardType.VOCABULARY
        val source = cardFileSource(rows, defaultType)
        return PreviewResult.Ready(preview(TransferOperation.IMPORT_CARDS, source, choices, retain = true, digest = null, sizeBytes = null))
    }

    /** The same card file with other [choices] (the parsed file is kept by the preview). */
    suspend fun previewAgain(preview: TransferPreview, choices: TransferChoices): TransferPreview {
        val source = checkNotNull(preview.retained) { "only a card file or a selection is kept by its preview" }
        return preview(preview.operation, source, choices, retain = true, digest = null, sizeBytes = null)
    }

    /**
     * Imports what [preview] showed (a card file, or a selection of a selective export): atomically, and — with
     * [SafetyBackup.CREATE] — after saving a recovery backup of the data inside the same transaction, as a merge does.
     * Refused ([TransferOutcome.Stale]) if the data changed since the preview.
     */
    suspend fun importCardFile(preview: TransferPreview, safetyBackup: SafetyBackup = SafetyBackup.SKIP, progress: (Phase) -> Unit = {}): ImportResult =
        exclusive(DataOperations.Kind.IMPORT, preview.operation) {
            val source = checkNotNull(preview.retained) { "a card-file or selection preview keeps its source" }
            if (safetyBackup == SafetyBackup.CREATE && recoveryBackups == null) return@exclusive ImportResult(preview.operation, TransferOutcome.RecoveryUnavailable)
            val caller = currentCoroutineContext()[Job]
            runToCompletion { commitAdding(preview.operation, source, preview, safetyBackup, caller, progress) }
        }

    /** Imports a JSON card export with the default choices (tests and simple callers). */
    suspend fun importJson(text: String): ImportResult = importWithDefaults(text, CardFileFormat.CARDS)

    /** Imports CSV with the default choices (tests and simple callers). */
    suspend fun importCsv(text: String): ImportResult = importWithDefaults(text, CardFileFormat.CARDS)

    /** Imports an Anki text export with the default choices (tests and simple callers). */
    suspend fun importAnkiTsv(text: String): ImportResult = importWithDefaults(text, CardFileFormat.ANKI_TEXT)

    private suspend fun importWithDefaults(text: String, format: CardFileFormat): ImportResult =
        exclusive(DataOperations.Kind.IMPORT, TransferOperation.IMPORT_CARDS) {
            when (val p = previewCardFileNow(text, format, TransferChoices())) {
                is PreviewResult.Refused -> ImportResult(TransferOperation.IMPORT_CARDS, TransferOutcome.Refused(p.problem))
                PreviewResult.Busy -> ImportResult(TransferOperation.IMPORT_CARDS, TransferOutcome.Busy)
                is PreviewResult.Ready ->
                    if (!p.preview.isResolved) ImportResult(TransferOperation.IMPORT_CARDS, TransferOutcome.Unresolved)
                    else commitAdding(TransferOperation.IMPORT_CARDS, checkNotNull(p.preview.retained), p.preview, SafetyBackup.SKIP, currentCoroutineContext()[Job]) {}
            }
        }

    private fun parseAnkiText(text: String): List<CardExportDto> = text.lineSequence()
        .map { it.trimEnd('\r') }
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { line ->
            val cols = line.split('\t')
            val front = stripHtml(cols.getOrElse(0) { "" })
            if (front.isBlank()) return@mapNotNull null
            CardExportDto(
                deck = "Anki Import",
                word = front,
                meaning = stripHtml(cols.getOrElse(1) { "" }),
                tags = cols.getOrElse(2) { "" }
                    .split(' ', ',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            )
        }
        .toList()

    private fun stripHtml(value: String): String = value
        .replace(Regex("<[^>]*>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .replace(Regex("\\s+"), " ")
        .trim()

    // ---------------------------------------------------------------- merge (B2.6: hierarchical, HD-18)

    /**
     * Test seam only: called after each card a merge adds (with its 0-based index among the added cards), so tests can
     * inject a failure or a cancellation part-way through. Always null in the app.
     */
    @VisibleForTesting
    internal var mergeObserver: (suspend (Int) -> Unit)? = null

    /**
     * Test seam only: called inside the transaction of a restore or a merge **after its last cancellation checkpoint**.
     * A cancellation arriving from here on can no longer roll the operation back. Always null in the app.
     */
    @VisibleForTesting
    internal var pointOfNoReturnObserver: (suspend () -> Unit)? = null

    /** Test seam only: called after a merge's transaction committed, before its result is returned. Always null in the app. */
    @VisibleForTesting
    internal var mergeCommittedObserver: (suspend () -> Unit)? = null

    /**
     * Previews merging the full backup read from [source] into the current data. Nothing is written. Every workspace and
     * deck of the backup lands at its place (its matching workspace; its path, empty and mixed decks included), cards
     * already in their deck are kept as they are (never overwritten), and added cards bring their schedule, review
     * history, tags and links. A workspace or deck without a single match waits for [choices].
     */
    suspend fun previewMerge(source: BackupSource, sizeBytes: Long?, choices: TransferChoices = TransferChoices()): PreviewResult =
        if (busyNow) PreviewResult.Busy else previewMergeNow(source, sizeBytes, choices)

    private suspend fun previewMergeNow(source: BackupSource, sizeBytes: Long?, choices: TransferChoices): PreviewResult {
        val (check, digest) = inspectDigested(source, sizeBytes)
        val backup = when (check) {
            is FullBackupCheck.Invalid -> return PreviewResult.Refused(check.problem)
            is FullBackupCheck.Valid -> check.backup
        }
        val zeroReferences = backup.zeroIdReferenceProblems()
        if (zeroReferences.isNotEmpty()) return PreviewResult.Refused(FileProblem.ZeroIdReferences(zeroReferences))
        // The backup is not kept: it is read again at the commit (and recognised by its digest).
        return PreviewResult.Ready(preview(TransferOperation.MERGE, backup.toTransferSource(), choices, retain = false, digest = digest, sizeBytes = sizeBytes))
    }

    /**
     * Merges the full backup read from [source] exactly as [preview] showed it — **atomically**: every workspace, deck,
     * card, schedule, review record, tag, link and reading chapter it adds is written in one transaction, so a failure or
     * cancellation part-way leaves the data exactly as it was. Refused ([TransferOutcome.Stale]) when the file or the
     * data changed since the preview (it is planned again inside the transaction and compared).
     *
     * With [SafetyBackup.CREATE] the recovery backup is taken inside the same transaction, so it is exactly the data the
     * merge started from. Like a restore, the transaction runs to its end once started; cancellation is honoured at a
     * checkpoint after each card, and a merge that committed is never reported as failed or cancelled.
     */
    suspend fun mergeBackup(
        source: BackupSource,
        sizeBytes: Long?,
        safetyBackup: SafetyBackup,
        preview: TransferPreview,
        progress: (Phase) -> Unit = {}
    ): ImportResult = exclusive(DataOperations.Kind.MERGE, TransferOperation.MERGE) {
        mergeBackupNow(source, sizeBytes, safetyBackup, preview, progress)
    }

    /** Previews and merges [text] with [choices] (tests and simple callers); [TransferOutcome.Unresolved] if choices are missing. */
    suspend fun mergeBackupJson(text: String, safetyBackup: SafetyBackup, choices: TransferChoices = TransferChoices()): ImportResult =
        exclusive(DataOperations.Kind.MERGE, TransferOperation.MERGE) {
            val source = BackupSource.of(text)
            when (val p = previewMergeNow(source, text.length.toLong(), choices)) {
                is PreviewResult.Refused -> ImportResult(TransferOperation.MERGE, TransferOutcome.Refused(p.problem))
                PreviewResult.Busy -> ImportResult(TransferOperation.MERGE, TransferOutcome.Busy)
                is PreviewResult.Ready ->
                    if (!p.preview.isResolved) ImportResult(TransferOperation.MERGE, TransferOutcome.Unresolved)
                    else mergeBackupNow(source, text.length.toLong(), safetyBackup, p.preview) {}
            }
        }

    private suspend fun mergeBackupNow(
        source: BackupSource,
        sizeBytes: Long?,
        safetyBackup: SafetyBackup,
        preview: TransferPreview,
        progress: (Phase) -> Unit
    ): ImportResult {
        progress(Phase.CHECKING)
        if (!preview.isResolved) return ImportResult(TransferOperation.MERGE, TransferOutcome.Unresolved)
        // Validate first (as a full restore does), so no recovery backup is made for a file that is not a backup.
        val (check, digest) = inspectDigested(source, sizeBytes)
        val backup = when (check) {
            is FullBackupCheck.Invalid -> return ImportResult(TransferOperation.MERGE, TransferOutcome.Refused(check.problem))
            is FullBackupCheck.Valid -> check.backup
        }
        if (digest != preview.digest) return ImportResult(TransferOperation.MERGE, TransferOutcome.Stale)
        val zeroReferences = backup.zeroIdReferenceProblems()
        if (zeroReferences.isNotEmpty()) return ImportResult(TransferOperation.MERGE, TransferOutcome.Refused(FileProblem.ZeroIdReferences(zeroReferences)))
        if (safetyBackup == SafetyBackup.CREATE && recoveryBackups == null) {
            return ImportResult(TransferOperation.MERGE, TransferOutcome.RecoveryUnavailable)
        }
        val caller = currentCoroutineContext()[Job]
        return runToCompletion { commitAdding(TransferOperation.MERGE, backup.toTransferSource(), preview, safetyBackup, caller, progress) }
    }

    /** The preview no longer describes what the commit would write. */
    private class StalePreviewException : IllegalStateException("the preview is stale")

    /**
     * The commit of a merge or an import: plans [source] again inside the write transaction, refuses unless it is
     * [preview]'s plan, then (optionally) saves the recovery backup and writes. Everything or nothing.
     */
    private suspend fun commitAdding(
        operation: TransferOperation,
        source: TransferSource,
        preview: TransferPreview,
        safetyBackup: SafetyBackup,
        caller: Job?,
        progress: (Phase) -> Unit
    ): ImportResult {
        val observe = mergeObserver
        var recovery: RecoveryBackup? = null
        val counts = try {
            db.withTransaction {
                DatasetGeneration.checkCaller()
                caller?.ensureActive()
                val fresh = engine.compute(source, preview.choices, settingsRepository.currentActivePairId())
                if (!fresh.isResolved || fresh != preview.computation) throw StalePreviewException()
                if (safetyBackup == SafetyBackup.CREATE) {
                    progress(Phase.SAVING_RECOVERY_BACKUP)
                    recovery = createRecoveryBackupInTransaction(if (operation == TransferOperation.MERGE) RecoveryOperation.MERGE else RecoveryOperation.IMPORT)
                }
                caller?.ensureActive()
                progress(if (operation == TransferOperation.MERGE) Phase.MERGING else Phase.IMPORTING)
                val counts = engine.execute(source, fresh) { index ->
                    observe?.invoke(index)
                    caller?.ensureActive() // checkpoint: cancelling here rolls the whole operation back
                }
                caller?.ensureActive()
                pointOfNoReturnObserver?.invoke()
                counts
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e // rolled back
            val outcome = when (e) {
                is StalePreviewException, is StaleDatasetException -> TransferOutcome.Stale
                is RecoveryBackupException -> TransferOutcome.RecoveryBackupFailed(e.reason)
                else -> TransferOutcome.Failed(e::class.java.simpleName)
            }
            return ImportResult(operation, outcome, recovery)
        }
        runCatching { mergeCommittedObserver?.invoke() }
        return ImportResult(operation, TransferOutcome.Added(counts), recovery)
    }

    // ---------------------------------------------------------------- restore

    /**
     * Runs [block] (a restore or a merge, which checks its caller's cancellation only at its own checkpoints) to its end
     * without cancellation. Its outcome is returned **even if the caller was cancelled meanwhile**: a committed
     * operation is never reported as cancelled.
     *
     * `withContext(NonCancellable)` alone does not ensure that. Room runs a transaction in a coroutine that is a child of
     * this scope. When [block] returns while that child is still finishing, the scope hands its result back through a
     * *cancellable* resumption, and a caller cancelled by then would receive a CancellationException instead, although
     * the transaction committed.
     *
     * A cancellation that [block] itself ends with (at a checkpoint, after rolling back) still reaches the caller.
     */
    private suspend fun <T> runToCompletion(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        try {
            withContext(NonCancellable) { outcome = runCatching { block() } }
        } catch (e: CancellationException) {
            if (outcome == null) throw e
        }
        return outcome!!.getOrThrow()
    }

    /** A point in [restoreBackupJson], reported to [restoreObserver]. */
    enum class RestoreStage {
        /** Inside the transaction, before anything is deleted. */
        STARTED,
        /** The recovery backup is published (or was not requested); nothing is deleted yet. */
        RECOVERY_BACKUP,
        /** Every table emptied (still inside the transaction). */
        CLEARED,
        LANGUAGE_PAIRS, DECKS, CARDS, TAGS, CARD_TAGS, CARD_LINKS, SCHEDULES, REVIEW_LOGS, READING_BOOKS,
        /** The last insert; only the commit follows. */
        READING_CHAPTERS,
        /** After the commit, before the preference step. */
        COMMITTED
    }

    /**
     * Test seam only: called at each [RestoreStage], so tests can inject a failure or a cancellation at a precise point
     * and prove the outcome. Always null in the app.
     */
    @VisibleForTesting
    internal var restoreObserver: (suspend (RestoreStage) -> Unit)? = null

    /**
     * Replaces the whole database with the contents of a full backup file — **atomically**.
     *
     * 1. The file must be recognisable as a full backup ([checkFullBackup]: not `{}`, not unrelated JSON, not a card
     *    export or selective export, a supported format version) and consistent ([restoreProblems]). Otherwise nothing
     *    is touched. Malformed deck parent links (older data) are repaired as the v9 → v10 migration repairs them
     *    ([repairedDecks]); the result says how many.
     * 2. A backup without learning data is only restored when [allowEmptyBackup] is set (after the user confirmed);
     *    otherwise the result asks for that confirmation and nothing is touched.
     * 3. The stored deck exclusions are marked invalid ([SettingsRepository.beginFullRestore]); if even that fails, the
     *    restore stops here.
     * 4. Emptying every table and inserting the backup happen in **one** transaction. Cancellation is honoured only at
     *    checkpoints *before* the commit; the transaction itself always runs to its end (commit or rollback), so its
     *    outcome is known exactly. Any failure or cancellation rolls everything back and restores the exclusions.
     * 5. After the commit, one atomic preference write drops the old exclusions and switches to the restored workspace.
     *    A committed restore is always reported as a success — also when that write fails (the marker then keeps the
     *    old exclusions ignored, and the next launch finishes the step).
     *
     * Failures return an unsuccessful [ImportResult] (the current data was not changed); cancellation before the commit is
     * rethrown.
     */
    private suspend fun restoreBackupNow(
        source: BackupSource,
        sizeBytes: Long?,
        safetyBackup: SafetyBackup,
        allowEmptyBackup: Boolean,
        progress: (Phase) -> Unit,
        operation: RecoveryOperation
    ): ImportResult {
        progress(Phase.CHECKING)
        val op = if (operation == RecoveryOperation.RECOVERY) TransferOperation.RECOVERY_RESTORE else TransferOperation.RESTORE
        val backup = when (val check = inspectBackup(source, sizeBytes)) {
            is FullBackupCheck.Invalid -> return ImportResult(op, TransferOutcome.Refused(check.problem))
            is FullBackupCheck.Valid -> check.backup
        }
        val problems = backup.restoreProblems()
        if (problems.isNotEmpty()) return ImportResult(op, TransferOutcome.Refused(FileProblem.MissingReferences(problems)))
        if (!backup.hasLearningData && !allowEmptyBackup) return ImportResult(op, TransferOutcome.EmptyBackup)

        // Guarantee at least one language pair so restored decks always have a valid workspace.
        val pairs = backup.languagePairs.ifEmpty {
            listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = System.currentTimeMillis()))
        }
        if (safetyBackup == SafetyBackup.CREATE && recoveryBackups == null) return ImportResult(op, TransferOutcome.RecoveryUnavailable)
        val decks = repairedDecks(backup.decks)
        val caller = currentCoroutineContext()[Job]
        return runToCompletion { replaceDatabase(backup, pairs, decks, caller, safetyBackup, progress, operation, op) }
    }

    /**
     * The backup's decks as v10 stores them (B2.3): malformed parent links — missing, self, other-workspace, loops —
     * repaired exactly as the v9 → v10 migration repairs a database ([HierarchyRepair]), every valid link kept at any
     * depth, nothing else changed; ordered parents first, because the parent key (`NO ACTION`) is checked after every
     * insert.
     *
     * The ids are distinct here ([restoreProblems] refused repeated ones). A deck id of 0 means "not set" (the insert
     * gives such a deck a new id, `BACKUP_IDENTITY_VALIDATION.md` §2), so no stored deck will have the id 0: planning
     * gives it a placeholder id that nothing refers to, and a link to 0 is a missing parent.
     */
    private fun repairedDecks(decks: List<DeckEntity>): RepairedDecks {
        var placeholder = minOf(0L, decks.minOfOrNull { minOf(it.id, it.parentId ?: 0L) } ?: 0L)
        val planningIds = LongArray(decks.size) { i -> if (decks[i].id == 0L) --placeholder else decks[i].id }
        val plan = HierarchyRepair.plan(decks.mapIndexed { i, d -> d.toDeckRecord().copy(id = planningIds[i]) })
        val indexByPlanningId = HashMap<Long, Int>(decks.size * 2).apply { planningIds.forEachIndexed { i, id -> put(id, i) } }
        val ordered = plan.parentsFirst().map { id -> decks[indexByPlanningId.getValue(id)].copy(parentId = plan.repairedParentOf(id)) }
        check(ordered.size == decks.size) { "the repaired decks are not the backup's decks" }
        return RepairedDecks(ordered, plan.changes.size)
    }

    private class RepairedDecks(val rows: List<DeckEntity>, val repairedLinks: Int)

    /**
     * Steps 3–5 of [restoreBackupJson]; runs non-cancellably and checks [caller] only before the commit. With
     * [SafetyBackup.CREATE] the first step inside the transaction is the recovery backup of the data about to be
     * replaced; if it cannot be published, the transaction rolls back before anything is deleted.
     */
    private suspend fun replaceDatabase(
        backup: BackupData,
        pairs: List<LanguagePairEntity>,
        decks: RepairedDecks,
        caller: Job?,
        safetyBackup: SafetyBackup,
        progress: (Phase) -> Unit,
        operation: RecoveryOperation,
        op: TransferOperation
    ): ImportResult {
        val observe = restoreObserver
        try {
            caller?.ensureActive()
            settingsRepository.beginFullRestore()
        } catch (e: Exception) {
            if (e is CancellationException) throw e // nothing written that matters: the marker only hides exclusions
            return ImportResult(op, TransferOutcome.SettingsUnavailable)
        }

        var recovery: RecoveryBackup? = null
        var advanced: DatasetGeneration.Advance? = null
        val failure: Exception? = try {
            db.withTransaction {
                suspend fun step(stage: RestoreStage) {
                    observe?.invoke(stage)
                    caller?.ensureActive() // honour cancellation only before the commit
                }
                step(RestoreStage.STARTED)
                if (safetyBackup == SafetyBackup.CREATE) {
                    progress(Phase.SAVING_RECOVERY_BACKUP)
                    recovery = createRecoveryBackupInTransaction(operation)
                }
                step(RestoreStage.RECOVERY_BACKUP)
                progress(Phase.REPLACING)
                clearAllTablesInCurrentTransaction()
                step(RestoreStage.CLEARED)
                db.languagePairDao().insertAll(pairs)
                step(RestoreStage.LANGUAGE_PAIRS)
                db.deckDao().insertAll(decks.rows) // parents first: the parent key holds after every insert
                step(RestoreStage.DECKS)
                db.cardDao().insertAll(backup.cards)
                step(RestoreStage.CARDS)
                db.tagDao().insertAllTags(backup.tags)
                step(RestoreStage.TAGS)
                db.tagDao().insertAllCrossRefs(backup.cardTags)
                step(RestoreStage.CARD_TAGS)
                db.cardLinkDao().insertAll(backup.cardLinks)
                step(RestoreStage.CARD_LINKS)
                db.cardScheduleDao().insertAll(backup.schedules)
                step(RestoreStage.SCHEDULES)
                db.reviewLogDao().insertAll(backup.reviewLogs)
                step(RestoreStage.REVIEW_LOGS)
                // Books before chapters: chapters have a foreign key to their book.
                db.readingDao().insertAllBooks(backup.readingBooks)
                step(RestoreStage.READING_BOOKS)
                db.readingDao().insertAllChapters(backup.readingChapters)
                // From here on, writes prepared against the replaced data are refused. This transaction holds the write
                // lock until it commits, so no other write can run in between; undone below if we roll back. Screens are
                // told only after the commit (publish).
                advanced = DatasetGeneration.advance()
                step(RestoreStage.READING_CHAPTERS)
                pointOfNoReturnObserver?.invoke()
            }
            null
        } catch (e: Exception) {
            e
        }

        if (failure != null) {
            advanced?.let { DatasetGeneration.rollBack(it) }
            // Rolled back: the old database is intact, so its exclusions are valid again. If this write fails too, the
            // marker stays and the exclusions are dropped at the next launch (safe direction; no learning data affected).
            runCatching { settingsRepository.abortFullRestore() }
            if (failure is CancellationException) throw failure
            val outcome = if (failure is RecoveryBackupException) TransferOutcome.RecoveryBackupFailed(failure.reason)
            else TransferOutcome.Failed(failure::class.java.simpleName)
            // A recovery backup published before the failure stays: it is a valid copy of the (unchanged) data.
            return ImportResult(op, outcome, recovery)
        }

        // Committed. From here on the restore is a success, whatever happens to the caller or the preference write.
        advanced?.let { DatasetGeneration.publish(it) }
        runCatching { observe?.invoke(RestoreStage.COMMITTED) }
        progress(Phase.FINISHING)
        val preferencesDone = runCatching { settingsRepository.completeFullRestore(pairs.first().id) }.isSuccess
        return ImportResult(
            op,
            TransferOutcome.Restored(
                cards = backup.cards.size,
                decks = backup.decks.size,
                workspaces = pairs.size,
                reviewRecords = backup.reviewLogs.size,
                books = backup.readingBooks.size,
                chapters = backup.readingChapters.size,
                repairedLinks = decks.repairedLinks,
                workspaceSelected = preferencesDone
            ),
            recovery
        )
    }

    /**
     * Empties every table of the database **inside the caller's transaction** (unlike `RoomDatabase.clearAllTables`,
     * which commits on its own). The list is read from the schema, so a table added later is cleared too.
     */
    private fun clearAllTablesInCurrentTransaction() {
        val sqlite = db.openHelper.writableDatabase
        check(sqlite.inTransaction()) { "must run inside the restore transaction" }
        val tables = sqlite.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT IN ('room_master_table', 'android_metadata')"
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        tables.forEach { sqlite.execSQL("DELETE FROM `$it`") }
    }
}

private fun CardWithDetails.toExportDto(deckPath: List<String>): CardExportDto = CardExportDto(
    deck = deckPath.lastOrNull().orEmpty(),
    deckPath = deckPath,
    cardType = card.cardType,
    word = card.word,
    partOfSpeech = card.partOfSpeech,
    phonetic = card.phonetic,
    pronunciationHint = card.pronunciationHint,
    meaning = card.meaning,
    englishDefinition = card.englishDefinition,
    examples = card.examples,
    synonyms = card.synonyms,
    antonyms = card.antonyms,
    collocations = card.collocations,
    wordForms = card.wordForms,
    notes = card.notes,
    source = card.source,
    imageUri = card.imageUri,
    languageCode = card.languageCode,
    tags = tags.map { it.name }
)

/**
 * Cards of a JSON card export: a `CardsExport` object or a bare list (as before), with Lexico 1a's `persianMeaning`
 * read as the meaning ([withLegacyMeaningResolved]; `back` and `answer` are the meaning's other accepted names). Null
 * when the text is not such a file; throws [LegacyMeaningException] for a 1a card that cannot be read safely.
 */
internal fun parseCardsJson(text: String, json: Json): List<CardExportDto>? {
    val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return null
    val meaningKeys = listOf("meaning", "back", "answer")
    val resolved = when (root) {
        is JsonArray -> root.withLegacyMeaningsResolved(meaningKeys)
        is JsonObject -> (root["cards"] as? JsonArray)?.let { JsonObject(root + ("cards" to it.withLegacyMeaningsResolved(meaningKeys))) } ?: root
        else -> root
    }
    return runCatching { json.decodeFromJsonElement<CardsExport>(resolved).cards }
        .recoverCatching { json.decodeFromJsonElement<List<CardExportDto>>(resolved) }
        .getOrNull()
}

/** Cards of a CSV card export (see [Csv.parse]); for tests. */
internal fun parseCardsCsv(text: String): List<CardExportDto> = Csv.parse(text)

/** Minimal RFC 4180–style CSV reader/writer for card data. */
private object Csv {

    private val HEADER = listOf(
        "deck", "word", "partOfSpeech", "phonetic", "pronunciationHint", "meaning",
        "englishDefinition", "examples", "synonyms", "antonyms", "collocations", "notes",
        "source", "tags", "cardType", "deckPath"
    )

    /** Clean Front/Back export for GENERAL workspaces (re-importable as-is). */
    private val GENERAL_HEADER = listOf("Front", "Back", "Deck", "Tags", "Deck path")

    fun exportGeneral(cards: List<CardWithDetails>, paths: Map<Long, List<String>>): String {
        val sb = StringBuilder()
        sb.append(GENERAL_HEADER.joinToString(",") { escape(it) }).append('\n')
        for (cwd in cards) {
            val c = cwd.card
            val path = paths[c.deckId].orEmpty()
            val row = listOf(
                c.word,
                c.meaning,
                path.lastOrNull().orEmpty(),
                cwd.tags.joinToString("; ") { it.name },
                DeckPathText.encode(path)
            )
            sb.append(row.joinToString(",") { escape(it) }).append('\n')
        }
        return sb.toString()
    }

    fun export(cards: List<CardWithDetails>, paths: Map<Long, List<String>>): String {
        val sb = StringBuilder()
        sb.append(HEADER.joinToString(",") { escape(it) }).append('\n')
        for (cwd in cards) {
            val c = cwd.card
            val path = paths[c.deckId].orEmpty()
            val row = listOf(
                path.lastOrNull().orEmpty(),
                c.word,
                c.partOfSpeech,
                c.phonetic,
                c.pronunciationHint,
                c.meaning,
                c.englishDefinition,
                c.examples.joinToString(" | ") { "${it.text} :: ${it.translation}" },
                c.synonyms.joinToString("; "),
                c.antonyms.joinToString("; "),
                c.collocations.joinToString("; "),
                c.notes,
                c.source,
                cwd.tags.joinToString("; ") { it.name },
                c.cardType,
                DeckPathText.encode(path)
            )
            sb.append(row.joinToString(",") { escape(it) }).append('\n')
        }
        return sb.toString()
    }

    /** Column names that mean the card's front / back, besides the native "word" / "meaning". */
    private val FRONT_NAMES = listOf("word", "front", "question", "term")
    private val BACK_NAMES = listOf("meaning", "back", "answer", "definition")

    /**
     * Reads cards from CSV. Besides the full Yamora layout this accepts simple Q&A files: a header
     * of `Front,Back` / `Question,Answer` (optionally with `Deck` and `Tags`), or no header at all —
     * then the columns are taken as Front, Back, Deck, Tags. No POS/phonetic/example columns needed.
     */
    fun parse(text: String): List<CardExportDto> {
        val rows = parseRows(text)
        if (rows.isEmpty()) return emptyList()
        val first = rows.first().map { it.trim().lowercase() }
        val hasHeader = first.any { it in FRONT_NAMES }
        val header = if (hasHeader) first else listOf("front", "back", "deck", "tags")
        val body = if (hasHeader) rows.drop(1) else rows

        fun index(vararg names: String): Int =
            names.firstNotNullOfOrNull { n -> header.indexOf(n.lowercase()).takeIf { it >= 0 } } ?: -1

        val di = index("deck"); val wi = index(*FRONT_NAMES.toTypedArray()); val pi = index("partOfSpeech")
        val phi = index("phonetic"); val hi = index("pronunciationHint"); val mi = index(*BACK_NAMES.toTypedArray())
        val defi = index("englishDefinition"); val exi = index("examples"); val syi = index("synonyms")
        val ai = index("antonyms"); val ci = index("collocations"); val ni = index("notes")
        val si = index("source"); val ti = index("tags"); val cti = index("cardType")
        val dpi = index("deckPath", "deck path")
        // Lexico 1a's name for the meaning column (B2.0.3); read only, resolved with the current one (resolveMeaning).
        val li = if (hasHeader) header.indexOf(LEGACY_MEANING.lowercase()) else -1

        return body.mapIndexedNotNull { n, cols ->
            fun col(i: Int) = if (i in cols.indices) cols[i] else ""
            val word = col(wi).trim()
            if (word.isBlank()) return@mapIndexedNotNull null
            val meaning = if (li < 0) col(mi).trim()
            else resolveMeaning(word, if (mi >= 0) col(mi).trim() else null, col(li).trim(), position = n + 1)
            CardExportDto(
                deck = col(di).trim(),
                deckPath = if (dpi >= 0) DeckPathText.decode(col(dpi)) else emptyList(),
                cardType = col(cti).trim(),
                word = word,
                partOfSpeech = col(pi).trim(),
                phonetic = col(phi).trim(),
                pronunciationHint = col(hi).trim(),
                meaning = meaning,
                englishDefinition = col(defi).trim(),
                examples = parseExamples(col(exi)),
                synonyms = splitList(col(syi)),
                antonyms = splitList(col(ai)),
                collocations = splitList(col(ci)),
                notes = col(ni).trim(),
                source = col(si).trim(),
                tags = col(ti).split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
    }

    private fun splitList(value: String): List<String> =
        value.split(";").map { it.trim() }.filter { it.isNotEmpty() }

    private fun parseExamples(value: String): List<Example> =
        value.split("|").mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val bits = trimmed.split("::", limit = 2)
            Example(bits.getOrElse(0) { "" }.trim(), bits.getOrElse(1) { "" }.trim())
        }

    private fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }

    private fun parseRows(text: String): List<List<String>> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        var field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            when {
                inQuotes -> when {
                    ch == '"' && i + 1 < normalized.length && normalized[i + 1] == '"' -> {
                        field.append('"'); i++
                    }
                    ch == '"' -> inQuotes = false
                    else -> field.append(ch)
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> { row.add(field.toString()); field = StringBuilder() }
                ch == '\n' -> { row.add(field.toString()); rows.add(row); row = mutableListOf(); field = StringBuilder() }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.filter { cols -> cols.any { it.isNotBlank() } }
    }
}

/**
 * A deck path in one CSV cell (B2.6): the names, top level first, joined by " › ". A "›" or "\\" inside a name is
 * written "\\›" or "\\\\", so any name round-trips. Spreadsheet-friendly: "Spanish › Grammar › Verbs".
 */
internal object DeckPathText {
    private const val SEPARATOR = " › "

    fun encode(path: List<String>): String =
        path.joinToString(SEPARATOR) { it.replace("\\", "\\\\").replace("›", "\\›") }

    fun decode(text: String): List<String> {
        val names = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '\\' && i + 1 < text.length -> { current.append(text[i + 1]); i += 2; continue }
                ch == '›' -> {
                    names += current.toString()
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        names += current.toString()
        return names.map { it.trim() }.filter { it.isNotEmpty() }
    }
}
