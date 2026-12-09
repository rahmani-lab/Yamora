package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/**
 * **Lexico 1a compatibility (B2.0.3), read-only.** The first Lexico builds (commit 469b388, database v1 "1a") called a
 * card's meaning `persianMeaning`, in all three of their files: the full backup (`cards[].persianMeaning`), the JSON
 * card export (`cards[].persianMeaning`) and the CSV card export (a `persianMeaning` column). Those files are read here
 * as if the field were `meaning`. Nothing is ever *written* under the old name: exports and backups keep their current
 * format.
 *
 * Deterministic rule, for one card, when the old name is present ([resolveMeaning]):
 * * only the old name, or the current one empty → the old value;
 * * the old value empty → the current value;
 * * both the same (ignoring surrounding spaces) → the current value;
 * * both non-empty and different → the **whole file is refused** with a [LegacyMeaningException] naming the card;
 *   nothing is restored, merged or imported. Neither meaning is ever dropped silently.
 *
 * An old value that is not text (a number, `null`, an object…) makes the file malformed: refused the same way.
 */
internal const val LEGACY_MEANING = "persianMeaning"

/** A Lexico 1a file that cannot be read safely (two different meanings for one card, or a malformed one). */
class LegacyMeaningException(message: String) : SerializationException(message)

/**
 * The meaning of the card [card] (named in messages, [where] adds its place in the file), from its [current] meaning
 * (null when the file has none) and its [legacy] `persianMeaning`. See the rule above.
 */
internal fun resolveMeaning(card: String, current: String?, legacy: String, where: String = ""): String = when {
    current == null -> legacy
    current.isBlank() -> if (legacy.isBlank()) current else legacy
    legacy.isBlank() -> current
    current.trim() == legacy.trim() -> current
    else -> throw LegacyMeaningException(
        "The card \"$card\"$where has two different meanings (in \"meaning\" and in the older \"persianMeaning\"). " +
            "Keep one of them in the file and try again."
    )
}

/**
 * One card object of a JSON file: when it has `persianMeaning`, returns it with that resolved into `meaning` (and the
 * current-name keys [currentKeys] — `meaning` and any aliases the reader also accepts — replaced by it); otherwise
 * returns it unchanged.
 */
internal fun JsonObject.withLegacyMeaningResolved(currentKeys: List<String>): JsonObject {
    val legacyElement = this[LEGACY_MEANING] ?: return this
    val card = (this["word"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "?"
    fun text(key: String, element: JsonElement): String =
        (element as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw LegacyMeaningException("The card \"$card\" has a \"$key\" that is not text.")

    val legacy = text(LEGACY_MEANING, legacyElement)
    val current = currentKeys.mapNotNull { key -> this[key]?.let { text(key, it) } }.firstOrNull { it.isNotBlank() }
        ?: currentKeys.firstNotNullOfOrNull { key -> this[key]?.let { text(key, it) } }
    val meaning = resolveMeaning(card, current, legacy)
    return JsonObject(filterKeys { it != LEGACY_MEANING && it !in currentKeys } + ("meaning" to JsonPrimitive(meaning)))
}

/** Every card object in [cards] resolved as in [withLegacyMeaningResolved]; anything else is left for the decoder. */
internal fun JsonArray.withLegacyMeaningsResolved(currentKeys: List<String>): JsonArray =
    JsonArray(map { (it as? JsonObject)?.withLegacyMeaningResolved(currentKeys) ?: it })

/** Reads a card of a full backup, accepting Lexico 1a's `persianMeaning` (decoding only; writing is unchanged). */
internal object BackupCardSerializer : JsonTransformingSerializer<CardEntity>(CardEntity.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        (element as? JsonObject)?.withLegacyMeaningResolved(listOf("meaning")) ?: element
}
