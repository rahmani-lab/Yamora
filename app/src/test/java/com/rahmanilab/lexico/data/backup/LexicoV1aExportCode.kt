package com.rahmanilab.lexico.data.backup

import com.rahmanilab.lexico.data.local.entity.DeckEntity
import com.rahmanilab.lexico.data.local.relation.CardWithDetails
import com.rahmanilab.lexico.domain.model.Example
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Lexico v1a export code, extracted VERBATIM from app/src/main/java/com/rahmanilab/lexico/data/backup/
// ImportExportRepository.kt at commit 469b388 (a copy of that whole file is in the test resources, and
// LexicoV1aProvenanceTest checks that each block below occurs in it unchanged). The rest of that file needs the v1a
// database and is not compiled. Only LexicoV1aExport at the end is not historical: it calls the verbatim code the way
// v1a's exportBackupJson / exportCardsJson / exportCardsCsv did, with a fixed export time.

// ---- BEGIN VERBATIM: toExportDto
private fun CardWithDetails.toExportDto(deckName: String): CardExportDto = CardExportDto(
    deck = deckName,
    word = card.word,
    partOfSpeech = card.partOfSpeech,
    phonetic = card.phonetic,
    pronunciationHint = card.pronunciationHint,
    persianMeaning = card.persianMeaning,
    englishDefinition = card.englishDefinition,
    examples = card.examples,
    synonyms = card.synonyms,
    antonyms = card.antonyms,
    collocations = card.collocations,
    notes = card.notes,
    source = card.source,
    imageUri = card.imageUri,
    languageCode = card.languageCode,
    tags = tags.map { it.name }
)
// ---- END VERBATIM: toExportDto

// ---- BEGIN VERBATIM: Csv
/** Minimal RFC 4180–style CSV reader/writer for card data. */
private object Csv {

    private val HEADER = listOf(
        "deck", "word", "partOfSpeech", "phonetic", "pronunciationHint", "persianMeaning",
        "englishDefinition", "examples", "synonyms", "antonyms", "collocations", "notes",
        "source", "tags"
    )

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
                c.persianMeaning,
                c.englishDefinition,
                c.examples.joinToString(" | ") { "${it.text} :: ${it.translation}" },
                c.synonyms.joinToString("; "),
                c.antonyms.joinToString("; "),
                c.collocations.joinToString("; "),
                c.notes,
                c.source,
                cwd.tags.joinToString("; ") { it.name }
            )
            sb.append(row.joinToString(",") { escape(it) }).append('\n')
        }
        return sb.toString()
    }

    fun parse(text: String): List<CardExportDto> {
        val rows = parseRows(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun index(name: String) = header.indexOf(name.lowercase())

        val di = index("deck"); val wi = index("word"); val pi = index("partOfSpeech")
        val phi = index("phonetic"); val hi = index("pronunciationHint"); val mi = index("persianMeaning")
        val defi = index("englishDefinition"); val exi = index("examples"); val syi = index("synonyms")
        val ai = index("antonyms"); val ci = index("collocations"); val ni = index("notes")
        val si = index("source"); val ti = index("tags")

        return rows.drop(1).mapNotNull { cols ->
            fun col(i: Int) = if (i in cols.indices) cols[i] else ""
            val word = col(wi).trim()
            if (word.isBlank()) return@mapNotNull null
            CardExportDto(
                deck = col(di).trim(),
                word = word,
                partOfSpeech = col(pi).trim(),
                phonetic = col(phi).trim(),
                pronunciationHint = col(hi).trim(),
                persianMeaning = col(mi).trim(),
                englishDefinition = col(defi).trim(),
                examples = parseExamples(col(exi)),
                synonyms = splitList(col(syi)),
                antonyms = splitList(col(ai)),
                collocations = splitList(col(ci)),
                notes = col(ni).trim(),
                source = col(si).trim(),
                tags = splitList(col(ti))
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
// ---- END VERBATIM: Csv

/** Not historical: v1a's three exports, as its ImportExportRepository wrote them, with a fixed export time. */
internal object LexicoV1aExport {

    // ---- BEGIN VERBATIM: json (ImportExportRepository.json)
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    // ---- END VERBATIM: json

    /** Like `exportBackupJson()`: the full backup. */
    fun fullBackup(backup: BackupData): String = json.encodeToString(backup)

    /** Like `exportCardsJson()`. */
    fun cardsJson(exportedAt: Long, cards: List<CardWithDetails>, decks: Map<Long, DeckEntity>): String {
        val dtos = cards.map { it.toExportDto(decks[it.card.deckId]?.name.orEmpty()) }
        return json.encodeToString(CardsExport(exportedAt = exportedAt, cards = dtos))
    }

    /** Like `exportCardsCsv()`. */
    fun cardsCsv(cards: List<CardWithDetails>, decks: Map<Long, DeckEntity>): String = Csv.export(cards, decks)
}
