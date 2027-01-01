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
import com.rahmanilab.yamora.domain.model.Example
import com.rahmanilab.yamora.domain.model.WordForm
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNames

/**
 * A single card in a shareable export (CSV/JSON). Decks and tags are referenced by name so the file
 * is portable between installs and easy to hand-edit.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CardExportDto(
    /** The deck's own name (kept for older readers: they place the card by this name only). */
    val deck: String = "",
    /**
     * The deck's whole path, top level first, ending with [deck] (B2.6). Readers place the card at this path, creating
     * missing decks; absent in older files.
     */
    val deckPath: List<String> = emptyList(),
    /** VOCABULARY or FREEFORM; blank = the default of the workspace being imported into. */
    val cardType: String = "",
    // "front"/"question" and "back"/"answer" are accepted too, so simple Q&A files import as-is.
    @JsonNames("front", "question", "term") val word: String = "",
    val partOfSpeech: String = "",
    val phonetic: String = "",
    val pronunciationHint: String = "",
    @JsonNames("back", "answer") val meaning: String = "",
    val englishDefinition: String = "",
    val examples: List<Example> = emptyList(),
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList(),
    val collocations: List<String> = emptyList(),
    val wordForms: List<WordForm> = emptyList(),
    val notes: String = "",
    val source: String = "",
    val imageUri: String? = null,
    val languageCode: String = "en-US",
    val tags: List<String> = emptyList()
)

/** A card in the clean Front/Back export used by GENERAL workspaces. */
@Serializable
data class GeneralCardDto(
    val front: String,
    val back: String,
    val deck: String = "",
    /** The deck's whole path, top level first (B2.6); see [CardExportDto.deckPath]. */
    val deckPath: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val cardType: String = "FREEFORM"
)

/** Export container for a GENERAL workspace; readable again by the normal card importer. */
@Serializable
data class GeneralCardsExport(
    val version: Int = 1,
    val mode: String = "GENERAL",
    val exportedAt: Long = 0L,
    val cards: List<GeneralCardDto> = emptyList()
)

/** Top-level container for a card export. */
@Serializable
data class CardsExport(
    val version: Int = 1,
    val exportedAt: Long = 0L,
    val cards: List<CardExportDto> = emptyList()
)

/**
 * A complete backup snapshot — every table, including schedules and the full review history — so a
 * device transfer or cloud backup loses nothing (and keeps FSRS-ready learning data).
 */
@Serializable
data class BackupData(
    val version: Int = 3,
    val exportedAt: Long = 0L,
    val languagePairs: List<LanguagePairEntity> = emptyList(),
    val decks: List<DeckEntity> = emptyList(),
    val cards: List<CardEntity> = emptyList(),
    val schedules: List<CardScheduleEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val cardTags: List<CardTagCrossRef> = emptyList(),
    /** Concept-cluster links between cards (added in schema v4). */
    val cardLinks: List<CardLinkCrossRef> = emptyList(),
    val reviewLogs: List<ReviewLogEntity> = emptyList(),
    /** The Reading library (added in schema v5); absent in older backups. */
    val readingBooks: List<ReadingBookEntity> = emptyList(),
    val readingChapters: List<ReadingChapterEntity> = emptyList()
)

/**
 * The JSON configuration of full backups (export, restore, merge and recovery backups): pretty-printed, every field
 * written (`encodeDefaults`, which every historical full backup also used), unknown keys ignored when reading.
 */
val FullBackupJson: Json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Recovery backups (B2.0.2): the same format and keys as [FullBackupJson], written without pretty-printing. Only the
 * whitespace differs, so every reader of full backups (restore, merge, older app versions) reads them unchanged; the
 * files are about half the size, which shortens the time the restore holds its write lock.
 */
val CompactBackupJson: Json = Json(FullBackupJson) { prettyPrint = false }
