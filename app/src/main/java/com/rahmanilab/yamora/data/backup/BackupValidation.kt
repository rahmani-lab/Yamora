package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Why a full backup cannot be restored, checked **before** the database is touched. Empty when it can.
 *
 * It checks exactly the relationships the database enforces with foreign keys (a card's deck, a schedule's / review
 * log's / tag link's / card link's card, a tag link's tag, a chapter's book), so it rejects only backups that the
 * restore could never insert — every backup that restored before still restores — plus repeated deck ids (HD-16),
 * which the REPLACE insert would otherwise resolve silently. Soft references that the database does not enforce (a
 * deck's workspace, a reading book's or chapter's deck) are deliberately not checked here. Structured (B2.6): the UI
 * words each [ReferenceProblem].
 *
 * A deck's **parent** is enforced since schema v10 (B2.3), but a malformed one is not a reason to refuse an older
 * backup: the restore repairs it exactly as the v9 → v10 migration does (`HierarchyRepair`) and says so. Messages hold
 * counts only, never names or card contents.
 *
 * **The id 0** (B2.3, `BACKUP_IDENTITY_VALIDATION.md` §2): a deck, card, tag or reading book whose generated id is 0 has
 * no identity yet (the insert gives it a new one), so nothing can refer to it. A reference to 0 is therefore a reference
 * to a record that is not in the backup: refused here like any other, before anything is written. (Before B2.3 such a
 * backup also failed, only later and less clearly, at the foreign key.) A deck's parent 0 is a missing parent, repaired.
 */
fun BackupData.restoreProblems(): List<ReferenceProblem> {
    fun Iterable<Long>.identities(): Set<Long> = filterTo(HashSet()) { it != 0L }
    val deckIds = decks.map { it.id }.identities()
    val repeatedDecks = repeatedDeckIds()
    val cardIds = cards.map { it.id }.identities()
    val tagIds = tags.map { it.id }.identities()
    val bookIds = readingBooks.map { it.id }.identities()
    val problems = ArrayList<ReferenceProblem>()
    fun check(count: Int, kind: ReferenceKind) { if (count > 0) problems += ReferenceProblem(kind, count) }
    check(repeatedDecks.size, ReferenceKind.REPEATED_DECK_ID)
    check(cards.count { it.deckId !in deckIds }, ReferenceKind.CARD_TO_DECK)
    check(schedules.count { it.cardId !in cardIds }, ReferenceKind.SCHEDULE_TO_CARD)
    check(reviewLogs.count { it.cardId !in cardIds }, ReferenceKind.REVIEW_LOG_TO_CARD)
    check(cardTags.count { it.cardId !in cardIds || it.tagId !in tagIds }, ReferenceKind.TAG_LINK_TO_CARD_OR_TAG)
    check(cardLinks.count { it.cardId !in cardIds || it.linkedCardId !in cardIds }, ReferenceKind.CARD_LINK_TO_CARD)
    check(readingChapters.count { it.bookId !in bookIds }, ReferenceKind.CHAPTER_TO_BOOK)
    return problems
}

/**
 * References to the id 0, which identifies no record (B2.3): a card's deck, a schedule's, review log's, tag link's or card
 * link's card, a tag link's tag, a chapter's book. A **merge** resolves references by id inside the file, and a generated
 * id of 0 means "not set" and may repeat, so such a reference would attach the card, its schedule or its tags to every
 * record without an id (or to whichever came last). The merge refuses the file instead. Genuine exports never hold these
 * references. Non-zero references to records missing from the file keep their established merge handling (cards go to
 * an "Imported" deck; a schedule or tag link for a card not in the file is not used). Counts only.
 */
fun BackupData.zeroIdReferenceProblems(): List<ReferenceProblem> {
    val problems = ArrayList<ReferenceProblem>()
    fun check(count: Int, kind: ReferenceKind) { if (count > 0) problems += ReferenceProblem(kind, count) }
    check(cards.count { it.deckId == 0L }, ReferenceKind.CARD_TO_DECK)
    check(schedules.count { it.cardId == 0L }, ReferenceKind.SCHEDULE_TO_CARD)
    check(reviewLogs.count { it.cardId == 0L }, ReferenceKind.REVIEW_LOG_TO_CARD)
    check(cardTags.count { it.cardId == 0L || it.tagId == 0L }, ReferenceKind.TAG_LINK_TO_CARD_OR_TAG)
    check(cardLinks.count { it.cardId == 0L || it.linkedCardId == 0L }, ReferenceKind.CARD_LINK_TO_CARD)
    check(readingChapters.count { it.bookId == 0L }, ReferenceKind.CHAPTER_TO_BOOK)
    return problems
}

/**
 * Deck ids this backup names more than once, ascending (HD-16). A deck is identified by its id, so restoring such a file
 * would let one record silently replace the others (the insert is REPLACE) and merging it would pick one record's name
 * for the cards of all of them. Only a damaged or hand-edited file can hold this: the database never does. The file is
 * refused — never deduplicated.
 */
fun BackupData.repeatedDeckIds(): List<Long> {
    val seen = HashSet<Long>(decks.size * 2)
    val repeated = sortedSetOf<Long>()
    for (deck in decks) if (!seen.add(deck.id)) repeated += deck.id
    return repeated.toList()
}

/** The newest full-backup format this app writes and reads ([BackupData.version]). */
const val CURRENT_FULL_BACKUP_VERSION = 3

/**
 * Keys present in **every** full backup ever written (Lexico v1 through Yamora; all were encoded with
 * `encodeDefaults = true`). A document without all of them is not a full backup, however it parses.
 */
private val FULL_BACKUP_KEYS = listOf("decks", "cards", "schedules", "tags", "cardTags", "reviewLogs")

/** Result of recognising a full-backup file before anything is restored. */
sealed interface FullBackupCheck {
    data class Valid(val backup: BackupData) : FullBackupCheck
    data class Invalid(val problem: FileProblem) : FullBackupCheck
}

/**
 * Recognises a full backup. Unlike decoding straight into [BackupData] — whose fields all have defaults, so `{}` or any
 * unrelated JSON object would decode as an *empty* backup and wipe the database — this requires the structure every
 * real full backup has: a JSON object with an integer `version` this app supports and all of [FULL_BACKUP_KEYS] as arrays.
 * Other Yamora / LingoDo files are named in the reason so the user can pick the right import.
 */
fun checkFullBackup(text: String, json: Json): FullBackupCheck {
    val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
        ?: return FullBackupCheck.Invalid(FileProblem.NotAFullBackup)
    if (root["format"].let { it is JsonPrimitive && it.isString }) return FullBackupCheck.Invalid(FileProblem.SelectiveExport)
    val missing = FULL_BACKUP_KEYS.filter { root[it] !is JsonArray }
    if (missing.isNotEmpty()) {
        val cardExport = root["cards"] is JsonArray && root["decks"] == null
        return FullBackupCheck.Invalid(if (cardExport) FileProblem.CardExport else FileProblem.NotAFullBackup)
    }
    val version = (root["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        ?: return FullBackupCheck.Invalid(FileProblem.NotAFullBackup)
    if (version > CURRENT_FULL_BACKUP_VERSION) return FullBackupCheck.Invalid(FileProblem.NewerFormat(version))
    if (version < 1) return FullBackupCheck.Invalid(FileProblem.UnknownFormat(version))
    // Decoded with the same reader as the streaming path (Lexico 1a's `persianMeaning` included), so both agree.
    val backup = try {
        json.decodeFromJsonElement(StrictFullBackup.serializer(), root).toBackupData(version)
    } catch (e: LegacyMeaningException) {
        return FullBackupCheck.Invalid(e.problem)
    } catch (e: Exception) {
        return FullBackupCheck.Invalid(FileProblem.Damaged)
    }
    backup.identityProblem()?.let { return FullBackupCheck.Invalid(it) }
    return FullBackupCheck.Valid(backup)
}

/** Whether a backup holds any learning data. Restoring one that does not would leave an empty database. */
val BackupData.hasLearningData: Boolean
    get() = decks.isNotEmpty() || cards.isNotEmpty() || reviewLogs.isNotEmpty() || readingBooks.isNotEmpty()

// ---------------------------------------------------------------- reading a full backup without loading it as text

/** Something a full backup can be read from — more than once if needed (a user's file, a recovery backup, a string). */
fun interface BackupSource {
    fun open(): InputStream

    companion object {
        fun of(text: String): BackupSource = BackupSource { text.byteInputStream() }
        fun of(file: File): BackupSource = BackupSource { file.inputStream() }
    }
}

/** Stops a long read with a CancellationException as soon as [job] is cancelled (checked on every read). */
internal class CancellableInputStream(input: InputStream, private val job: Job?) : FilterInputStream(input) {
    override fun read(): Int {
        job?.ensureActive()
        return super.read()
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        job?.ensureActive()
        return super.read(b, off, len)
    }
}

/**
 * The structure every full backup has, as **required** fields: decoding into it fails for `{}`, unrelated JSON, card
 * exports, selective exports, a missing or non-integer `version`, or wrong types — exactly what [checkFullBackup]
 * rejects — but straight from a stream, without holding the file as text or as a JSON tree.
 */
@Serializable
private class StrictFullBackup(
    /** A primitive, so a quoted `"3"` can be rejected as [checkFullBackup] does (the stream decoder would accept it). */
    val version: JsonPrimitive,
    val exportedAt: Long = 0L,
    val languagePairs: List<LanguagePairEntity> = emptyList(),
    val decks: List<DeckEntity>,
    /** Cards of a Lexico 1a backup name the meaning `persianMeaning` ([BackupCardSerializer]). */
    val cards: List<@Serializable(with = BackupCardSerializer::class) CardEntity>,
    val schedules: List<CardScheduleEntity>,
    val tags: List<TagEntity>,
    val cardTags: List<CardTagCrossRef>,
    val cardLinks: List<CardLinkCrossRef> = emptyList(),
    val reviewLogs: List<ReviewLogEntity>,
    val readingBooks: List<ReadingBookEntity> = emptyList(),
    val readingChapters: List<ReadingChapterEntity> = emptyList(),
    /** Selective exports carry a string `format`; a full backup never does (rejected as [checkFullBackup] does). */
    val format: JsonElement? = null
) {
    fun toBackupData(version: Int) = BackupData(
        version, exportedAt, languagePairs, decks, cards, schedules, tags, cardTags, cardLinks, reviewLogs, readingBooks, readingChapters
    )
}

/** Below this size a rejected file is re-read as a JSON tree only to name what it is (card export, selective export…). */
private const val DETAILED_REASON_MAX_BYTES = 2L * 1024 * 1024

/**
 * Reads and recognises a full backup from [source] by **streaming** (peak memory ≈ the decoded entities, not the file
 * text plus a JSON tree). Accepts and rejects exactly what [checkFullBackup] does; for small rejected files the reason
 * is the same detailed one. [sizeBytes] is the file size when known.
 */
@OptIn(ExperimentalSerializationApi::class)
fun readFullBackup(source: BackupSource, json: Json, sizeBytes: Long?): FullBackupCheck {
    val strict = try {
        source.open().buffered().use { json.decodeFromStream(StrictFullBackup.serializer(), it) }
    } catch (e: Exception) {
        // A Lexico 1a card with two different meanings: the refusal names the card, whatever the file size.
        if (e is LegacyMeaningException) return FullBackupCheck.Invalid(e.problem)
        // Cancellation (and anything unexpected) is not a verdict on the file: let it propagate.
        if (e !is SerializationException && e !is IllegalArgumentException && e !is IOException) throw e
        val detailed = if (sizeBytes != null && sizeBytes <= DETAILED_REASON_MAX_BYTES) {
            runCatching { source.open().use { it.readBytes().decodeToString() } }.getOrNull()
                ?.let { (checkFullBackup(it, json) as? FullBackupCheck.Invalid)?.problem }
        } else null
        return FullBackupCheck.Invalid(detailed ?: FileProblem.NotAFullBackup)
    }
    if (strict.format.let { it is JsonPrimitive && it.isString }) return FullBackupCheck.Invalid(FileProblem.SelectiveExport)
    val version = strict.version.takeUnless { it.isString }?.intOrNull
        ?: return FullBackupCheck.Invalid(FileProblem.NotAFullBackup)
    if (version > CURRENT_FULL_BACKUP_VERSION) return FullBackupCheck.Invalid(FileProblem.NewerFormat(version))
    if (version < 1) return FullBackupCheck.Invalid(FileProblem.UnknownFormat(version))
    val backup = strict.toBackupData(version)
    // The same check, in the same place in the order, as checkFullBackup: both readers keep giving one verdict. Every
    // table's identities, not only the decks' (BackupIdentity.kt).
    backup.identityProblem()?.let { return FullBackupCheck.Invalid(it) }
    return FullBackupCheck.Valid(backup)
}
