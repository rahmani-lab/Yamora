package com.rahmanilab.yamora.data.backup

import androidx.annotation.VisibleForTesting
import androidx.room.withTransaction
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.domain.model.CardType
import com.rahmanilab.yamora.domain.model.Example
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Imports and exports card data and full backups.
 *
 * The UI drives all file access through the Storage Access Framework, so exports can be written to
 * (and imports read from) any location the user picks — including cloud providers such as Google
 * Drive or Dropbox, which is how Yamora offers "cloud backup" without bundling any account SDK.
 */
class ImportExportRepository(
    private val db: YamoraDatabase,
    private val deckRepository: DeckRepository,
    private val cardRepository: CardRepository,
    private val settingsRepository: com.rahmanilab.yamora.data.preferences.SettingsRepository
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ---------------------------------------------------------------- exports

    /** The workspace the user is currently in, or null on a fresh install. */
    private suspend fun activeWorkspace(): LanguagePairEntity? {
        val id = settingsRepository.currentActivePairId()
        return db.languagePairDao().getById(id) ?: db.languagePairDao().getAll().firstOrNull()
    }

    private suspend fun isGeneralActive(): Boolean =
        activeWorkspace()?.mode == WorkspaceMode.GENERAL.name

    /** Cards to export: everything in language mode, only the active workspace's cards in general mode. */
    private suspend fun cardsToExport(general: Boolean): Pair<List<CardWithDetails>, Map<Long, DeckEntity>> {
        val allDecks = db.deckDao().getAll()
        val all = db.cardDao().getAllWithDetails()
        if (!general) return all to allDecks.associateBy { it.id }
        val pairId = activeWorkspace()?.id
        val decks = allDecks.filter { it.languagePairId == pairId }.associateBy { it.id }
        return all.filter { it.card.deckId in decks } to decks
    }

    suspend fun exportCardsJson(): String {
        val general = isGeneralActive()
        val (cards, decks) = cardsToExport(general)
        val now = System.currentTimeMillis()
        if (general) {
            // Clean Front/Back; cardType is kept so the file round-trips.
            val dtos = cards.map {
                GeneralCardDto(
                    front = it.card.word,
                    back = it.card.meaning,
                    deck = decks[it.card.deckId]?.name.orEmpty(),
                    tags = it.tags.map { t -> t.name },
                    cardType = it.card.cardType
                )
            }
            return json.encodeToString(GeneralCardsExport(exportedAt = now, cards = dtos))
        }
        val dtos = cards.map { it.toExportDto(decks[it.card.deckId]?.name.orEmpty()) }
        return json.encodeToString(CardsExport(exportedAt = now, cards = dtos))
    }

    suspend fun exportCardsCsv(): String {
        val general = isGeneralActive()
        val (cards, decks) = cardsToExport(general)
        return if (general) Csv.exportGeneral(cards, decks) else Csv.export(cards, decks)
    }

    suspend fun exportBackupJson(): String {
        val backup = BackupData(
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
        return json.encodeToString(backup)
    }

    // ---------------------------------------------------------------- imports

    suspend fun importJson(text: String): ImportResult {
        val cards = runCatching { json.decodeFromString<CardsExport>(text).cards }
            .recoverCatching { json.decodeFromString<List<CardExportDto>>(text) }
            .getOrNull()
            ?: return ImportResult(0, 0, "Could not parse the JSON file.", success = false)
        return addCards(cards)
    }

    suspend fun importCsv(text: String): ImportResult {
        val cards = runCatching { Csv.parse(text) }.getOrNull()
            ?: return ImportResult(0, 0, "Could not parse the CSV file.", success = false)
        return addCards(cards)
    }

    /**
     * Imports Anki's "Notes in Plain Text" export: tab-separated `front <tab> back [<tab> tags]`,
     * with `#`-prefixed header lines ignored and basic HTML stripped from fields.
     */
    suspend fun importAnkiTsv(text: String): ImportResult {
        val cards = text.lineSequence()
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
        return addCards(cards)
    }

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

    private suspend fun addCards(dtos: List<CardExportDto>): ImportResult {
        var imported = 0
        var skipped = 0
        // Import into the active workspace; match existing decks by name within it. In a GENERAL
        // workspace rows become plain Front/Back (free-form) cards unless the file says otherwise.
        val pairId = settingsRepository.currentActivePairId()
        val defaultType = if (isGeneralActive()) CardType.FREEFORM else CardType.VOCABULARY
        val decksByName = db.deckDao().getAll()
            .filter { it.languagePairId == pairId }
            .associateBy { it.name.lowercase() }
            .toMutableMap()

        for (dto in dtos) {
            if (dto.word.isBlank()) {
                skipped++
                continue
            }
            val deckName = dto.deck.ifBlank { "Imported" }
            val deckId = decksByName[deckName.lowercase()]?.id ?: run {
                val id = deckRepository.createDeck(deckName, "", pairId)
                deckRepository.getDeck(id)?.let { decksByName[deckName.lowercase()] = it }
                id
            }
            // Duplicate = same deck + word + part of speech; another part of speech is a new card.
            if (cardRepository.addCardIfNew(dto.toEntity(deckId, defaultType), dto.tags) == null) {
                skipped++
                continue
            }
            imported++
        }
        return ImportResult(imported, skipped, "Imported $imported card(s); skipped $skipped (blank or duplicate word + part of speech).")
    }

    // ---------------------------------------------------------------- restore

    /**
     * Non-destructive counterpart to [restoreBackupJson]: appends a backup's contents to the current
     * database instead of replacing it. Decks are matched by name within the active language pair
     * (created when missing) and cards whose word + part of speech already exist in the target deck are skipped, so
     * merging the same file twice never duplicates anything. Each imported card keeps its own
     * learning schedule, with ids remapped to the newly inserted rows.
     */
    suspend fun mergeBackupJson(text: String): ImportResult {
        val backup = runCatching { json.decodeFromString<BackupData>(text) }.getOrNull()
            ?: return ImportResult(0, 0, "Could not parse the backup file.", success = false)

        val pairId = settingsRepository.currentActivePairId()
        val decksById = backup.decks.associateBy { it.id }
        val schedulesByCard = backup.schedules.associateBy { it.cardId }
        val tagNamesById = backup.tags.associate { it.id to it.name }
        val tagNamesByCard: Map<Long, List<String>> = backup.cardTags
            .groupBy { it.cardId }
            .mapValues { (_, refs) -> refs.mapNotNull { tagNamesById[it.tagId] } }

        val existingDecks = db.deckDao().getAll()
            .filter { it.languagePairId == pairId }
            .associateBy { it.name.lowercase() }
            .toMutableMap()

        var imported = 0
        var skipped = 0
        for (card in backup.cards) {
            if (card.word.isBlank()) {
                skipped++
                continue
            }
            val deckName = decksById[card.deckId]?.name?.takeIf { it.isNotBlank() } ?: "Imported"
            val deckId = existingDecks[deckName.lowercase()]?.id ?: run {
                val id = deckRepository.createDeck(deckName, "", pairId)
                deckRepository.getDeck(id)?.let { existingDecks[deckName.lowercase()] = it }
                id
            }
            // Already present (same word + part of speech in the deck) — merge never overwrites.
            val newId = cardRepository.addCardIfNew(
                card.copy(id = 0, deckId = deckId),
                tagNamesByCard[card.id].orEmpty()
            )
            if (newId == null) {
                skipped++
                continue
            }
            // Carry the card's progress across, pointing the schedule at the new row.
            schedulesByCard[card.id]?.let { db.cardScheduleDao().upsert(it.copy(cardId = newId)) }
            imported++
        }
        val chapters = mergeReading(backup)
        return ImportResult(
            imported, skipped,
            "Merged $imported card(s); skipped $skipped duplicate(s)." +
                if (chapters > 0) " Added $chapters reading chapter(s)." else ""
        )
    }

    /**
     * Appends a backup's Reading library: books are matched by title (created when missing) and a
     * chapter is added only when its book has no chapter with the same title. Returns the number
     * of chapters added.
     */
    private suspend fun mergeReading(backup: BackupData): Int {
        if (backup.readingBooks.isEmpty()) return 0
        val dao = db.readingDao()
        val now = System.currentTimeMillis()
        var added = 0
        db.withTransaction {
            // Merged books land in the active workspace and are matched against its own library only.
            val workspaceId = settingsRepository.currentActivePairId()
            val booksByTitle = dao.getAllBooks().filter { it.workspaceId == workspaceId }
                .associateBy { it.title.trim().lowercase() }.toMutableMap()
            for (book in backup.readingBooks) {
                val key = book.title.trim().lowercase()
                val bookId = booksByTitle[key]?.id ?: dao.insertBook(
                    book.copy(id = 0, createdAt = now, updatedAt = now, deckId = null, workspaceId = workspaceId)
                ).also { booksByTitle[key] = book.copy(id = it) }
                val existingTitles = dao.getChapters(bookId).map { it.title.trim().lowercase() }.toMutableSet()
                var next = dao.maxOrderIndex(bookId) + 1
                backup.readingChapters
                    .filter { it.bookId == book.id }
                    .sortedBy { it.orderIndex }
                    .forEach { chapter ->
                        if (existingTitles.add(chapter.title.trim().lowercase())) {
                            dao.insertChapter(chapter.copy(id = 0, bookId = bookId, orderIndex = next++, createdAt = now, updatedAt = now, deckId = null))
                            added++
                        }
                    }
            }
        }
        return added
    }

    /** A point in [restoreBackupJson]'s transaction, reported to [restoreObserver]. */
    enum class RestoreStage {
        /** Inside the transaction, before anything is deleted. */
        STARTED,
        /** Every table emptied (still inside the transaction). */
        CLEARED,
        LANGUAGE_PAIRS, DECKS, CARDS, TAGS, CARD_TAGS, CARD_LINKS, SCHEDULES, REVIEW_LOGS, READING_BOOKS,
        /** The last insert; the transaction commits right after. */
        READING_CHAPTERS
    }

    /**
     * Test seam only: called at each [RestoreStage] inside the restore transaction, so tests can inject a failure or a
     * cancellation at a precise point and prove the rollback. Always null in the app.
     */
    @VisibleForTesting
    internal var restoreObserver: (suspend (RestoreStage) -> Unit)? = null

    /**
     * Replaces the whole database with the contents of a full backup file — **atomically**.
     *
     * 1. The file is parsed and validated first (see [restoreProblems]); nothing is touched when it is malformed or
     *    would violate the database's relationships.
     * 2. Emptying every table and inserting the backup happen in **one** transaction. Any failure — a database error, an
     *    exception, or cancellation — rolls the whole transaction back, so the existing data stays exactly as it was.
     * 3. Only after the commit is the active workspace switched to the restored one (a preference, outside the
     *    database); that step is not cancellable, so a committed restore always finishes it, and if the preference
     *    write fails the result is still a success that asks the user to pick the workspace.
     *
     * Failures are returned as an unsuccessful [ImportResult] stating that the current data was not changed;
     * cancellation is rethrown.
     */
    suspend fun restoreBackupJson(text: String): ImportResult {
        val backup = runCatching { json.decodeFromString<BackupData>(text) }.getOrNull()
            ?: return ImportResult(0, 0, "Could not parse the backup file. Your current data was not changed.", success = false)

        val problems = backup.restoreProblems()
        if (problems.isNotEmpty()) {
            return ImportResult(
                0, 0,
                "This backup can't be restored: ${problems.joinToString("; ")}. Your current data was not changed.",
                success = false
            )
        }

        // Guarantee at least one language pair so restored decks always have a valid workspace.
        val pairs = backup.languagePairs.ifEmpty {
            listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = System.currentTimeMillis()))
        }

        try {
            db.withTransaction {
                val observe = restoreObserver
                observe?.invoke(RestoreStage.STARTED)
                clearAllTablesInCurrentTransaction()
                observe?.invoke(RestoreStage.CLEARED)
                db.languagePairDao().insertAll(pairs)
                observe?.invoke(RestoreStage.LANGUAGE_PAIRS)
                db.deckDao().insertAll(backup.decks)
                observe?.invoke(RestoreStage.DECKS)
                db.cardDao().insertAll(backup.cards)
                observe?.invoke(RestoreStage.CARDS)
                db.tagDao().insertAllTags(backup.tags)
                observe?.invoke(RestoreStage.TAGS)
                db.tagDao().insertAllCrossRefs(backup.cardTags)
                observe?.invoke(RestoreStage.CARD_TAGS)
                db.cardLinkDao().insertAll(backup.cardLinks)
                observe?.invoke(RestoreStage.CARD_LINKS)
                db.cardScheduleDao().insertAll(backup.schedules)
                observe?.invoke(RestoreStage.SCHEDULES)
                db.reviewLogDao().insertAll(backup.reviewLogs)
                observe?.invoke(RestoreStage.REVIEW_LOGS)
                // Books before chapters: chapters have a foreign key to their book.
                db.readingDao().insertAllBooks(backup.readingBooks)
                observe?.invoke(RestoreStage.READING_BOOKS)
                db.readingDao().insertAllChapters(backup.readingChapters)
                observe?.invoke(RestoreStage.READING_CHAPTERS)
            }
        } catch (e: CancellationException) {
            throw e // rolled back; cancellation is not a failure to report
        } catch (e: Exception) {
            return ImportResult(
                0, 0,
                "Restore failed (${e::class.java.simpleName}). Your current data was not changed.",
                success = false
            )
        }

        // Committed. Switching the active workspace is a preference write outside the database transaction; if it
        // fails the restore itself has still succeeded, so say so instead of reporting a failure.
        val switched = withContext(NonCancellable) {
            runCatching { settingsRepository.setActivePairId(pairs.first().id) }.isSuccess
        }
        val note = if (switched) "" else " Choose the restored workspace in Settings."
        return ImportResult(backup.cards.size, 0, "Restored ${backup.cards.size} card(s) from backup.$note")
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

private fun CardWithDetails.toExportDto(deckName: String): CardExportDto = CardExportDto(
    deck = deckName,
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

private fun CardExportDto.toEntity(deckId: Long, defaultType: CardType): CardEntity = CardEntity(
    deckId = deckId,
    cardType = CardType.entries.firstOrNull { it.name.equals(cardType.trim(), ignoreCase = true) }
        ?.name ?: defaultType.name,
    word = word.trim(),
    partOfSpeech = partOfSpeech,
    phonetic = phonetic,
    pronunciationHint = pronunciationHint,
    meaning = meaning,
    englishDefinition = englishDefinition,
    examples = examples,
    synonyms = synonyms,
    antonyms = antonyms,
    collocations = collocations,
    wordForms = wordForms,
    notes = notes,
    source = source,
    imageUri = imageUri,
    languageCode = languageCode,
    createdAt = 0L,
    updatedAt = 0L
)

/** Minimal RFC 4180–style CSV reader/writer for card data. */
private object Csv {

    private val HEADER = listOf(
        "deck", "word", "partOfSpeech", "phonetic", "pronunciationHint", "meaning",
        "englishDefinition", "examples", "synonyms", "antonyms", "collocations", "notes",
        "source", "tags", "cardType"
    )

    /** Clean Front/Back export for GENERAL workspaces (re-importable as-is). */
    private val GENERAL_HEADER = listOf("Front", "Back", "Deck", "Tags")

    fun exportGeneral(cards: List<CardWithDetails>, decks: Map<Long, DeckEntity>): String {
        val sb = StringBuilder()
        sb.append(GENERAL_HEADER.joinToString(",") { escape(it) }).append('\n')
        for (cwd in cards) {
            val c = cwd.card
            val row = listOf(
                c.word,
                c.meaning,
                decks[c.deckId]?.name.orEmpty(),
                cwd.tags.joinToString("; ") { it.name }
            )
            sb.append(row.joinToString(",") { escape(it) }).append('\n')
        }
        return sb.toString()
    }

    fun export(cards: List<CardWithDetails>, decks: Map<Long, DeckEntity>): String {
        val sb = StringBuilder()
        sb.append(HEADER.joinToString(",") { escape(it) }).append('\n')
        for (cwd in cards) {
            val c = cwd.card
            val row = listOf(
                decks[c.deckId]?.name.orEmpty(),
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
                c.cardType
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

        return body.mapNotNull { cols ->
            fun col(i: Int) = if (i in cols.indices) cols[i] else ""
            val word = col(wi).trim()
            if (word.isBlank()) return@mapNotNull null
            CardExportDto(
                deck = col(di).trim(),
                cardType = col(cti).trim(),
                word = word,
                partOfSpeech = col(pi).trim(),
                phonetic = col(phi).trim(),
                pronunciationHint = col(hi).trim(),
                meaning = col(mi).trim(),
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
