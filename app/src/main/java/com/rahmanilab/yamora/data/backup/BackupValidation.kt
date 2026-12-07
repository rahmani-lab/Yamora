package com.rahmanilab.yamora.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Why a full backup cannot be restored, checked **before** the database is touched. Empty when it can.
 *
 * It checks exactly the relationships the database enforces with foreign keys (a card's deck, a schedule's / review
 * log's / tag link's / card link's card, a tag link's tag, a chapter's book), so it rejects only backups that the
 * restore could never insert — every backup that restored before still restores. Soft references that the database
 * does not enforce (a deck's parent, a deck's workspace, a reading book's or chapter's deck) are deliberately not
 * checked here. Messages hold counts only, never names or card contents.
 */
fun BackupData.restoreProblems(): List<String> {
    val deckIds = decks.mapTo(HashSet()) { it.id }
    val cardIds = cards.mapTo(HashSet()) { it.id }
    val tagIds = tags.mapTo(HashSet()) { it.id }
    val bookIds = readingBooks.mapTo(HashSet()) { it.id }
    val problems = ArrayList<String>()
    fun check(count: Int, what: String) { if (count > 0) problems += "$count $what" }
    check(cards.count { it.deckId !in deckIds }, "card(s) refer to a deck that is not in the backup")
    check(schedules.count { it.cardId !in cardIds }, "schedule(s) refer to a card that is not in the backup")
    check(reviewLogs.count { it.cardId !in cardIds }, "review log(s) refer to a card that is not in the backup")
    check(cardTags.count { it.cardId !in cardIds || it.tagId !in tagIds }, "tag link(s) refer to a card or tag that is not in the backup")
    check(cardLinks.count { it.cardId !in cardIds || it.linkedCardId !in cardIds }, "card link(s) refer to a card that is not in the backup")
    check(readingChapters.count { it.bookId !in bookIds }, "reading chapter(s) refer to a book that is not in the backup")
    return problems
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
    data class Invalid(val reason: String) : FullBackupCheck
}

/**
 * Recognises a full backup. Unlike decoding straight into [BackupData] — whose fields all have defaults, so `{}` or any
 * unrelated JSON object would decode as an *empty* backup and wipe the database — this requires the structure every
 * real full backup has: a JSON object with an integer `version` this app supports and all of [FULL_BACKUP_KEYS] as arrays.
 * Other Yamora / LingoDo files are named in the reason so the user can pick the right import.
 */
fun checkFullBackup(text: String, json: Json): FullBackupCheck {
    val notABackup = "This file is not a Yamora full backup"
    val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
        ?: return FullBackupCheck.Invalid("$notABackup.")
    if (root["format"].let { it is JsonPrimitive && it.isString }) {
        return FullBackupCheck.Invalid("$notABackup; it is a selective export (use Import selection).")
    }
    val missing = FULL_BACKUP_KEYS.filter { root[it] !is JsonArray }
    if (missing.isNotEmpty()) {
        val reason = if (root["cards"] is JsonArray && root["decks"] == null) "; it is a card export (use Import cards)." else "."
        return FullBackupCheck.Invalid(notABackup + reason)
    }
    val version = (root["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        ?: return FullBackupCheck.Invalid("$notABackup.")
    if (version > CURRENT_FULL_BACKUP_VERSION) {
        return FullBackupCheck.Invalid("This backup was made by a newer version of the app (format $version); update the app to restore it.")
    }
    if (version < 1) return FullBackupCheck.Invalid("$notABackup (unknown format $version).")
    val backup = runCatching { json.decodeFromJsonElement(BackupData.serializer(), root) }.getOrNull()
        ?: return FullBackupCheck.Invalid("The backup file is damaged and cannot be read.")
    return FullBackupCheck.Valid(backup)
}

/** Whether a backup holds any learning data. Restoring one that does not would leave an empty database. */
val BackupData.hasLearningData: Boolean
    get() = decks.isNotEmpty() || cards.isNotEmpty() || reviewLogs.isNotEmpty() || readingBooks.isNotEmpty()
