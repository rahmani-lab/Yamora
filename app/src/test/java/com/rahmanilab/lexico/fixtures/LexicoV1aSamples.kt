package com.rahmanilab.lexico.fixtures

import com.rahmanilab.lexico.data.backup.BackupData
import com.rahmanilab.lexico.data.backup.LexicoV1aExport
import com.rahmanilab.lexico.data.local.entity.CardEntity
import com.rahmanilab.lexico.data.local.entity.CardScheduleEntity
import com.rahmanilab.lexico.data.local.entity.CardTagCrossRef
import com.rahmanilab.lexico.data.local.entity.DeckEntity
import com.rahmanilab.lexico.data.local.entity.ReviewLogEntity
import com.rahmanilab.lexico.data.local.entity.TagEntity
import com.rahmanilab.lexico.data.local.relation.CardWithDetails
import com.rahmanilab.lexico.domain.model.Example

/**
 * Not historical: the sample collection the B2.0.3 fixtures are made from, built with the **Lexico v1a** classes
 * (commit 469b388) and written by v1a's own export code ([LexicoV1aExport]). It covers what a v1a user could have:
 * Persian meanings (with ZWNJ, Persian digits and punctuation), mixed RTL/LTR text with a direction mark, Latin
 * diacritics and an emoji, CSV-hostile commas, quotes and line breaks, an **empty** meaning (v1a allowed it), tags,
 * schedules and review history.
 */
object LexicoV1aSamples {

    const val EXPORTED_AT = 1_753_254_000_000L
    private const val T = 1_753_000_000_000L

    val decks = listOf(
        DeckEntity(id = 1, name = "Persian basics", description = "واژه‌های پایه", createdAt = T),
        DeckEntity(id = 2, name = "Phrasal verbs, idioms", description = "", createdAt = T + 1)
    )

    val cards = listOf(
        CardEntity(
            id = 1, deckId = 1, word = "resilient", partOfSpeech = "adjective", phonetic = "/rɪˈzɪliənt/",
            pronunciationHint = "ri-ZIL-ee-uhnt", persianMeaning = "مقاوم، دارای توان بازیابی",
            englishDefinition = "Able to recover quickly after difficulty.",
            examples = listOf(
                Example("Children are often more resilient than adults.", "کودکان اغلب از بزرگسالان انعطاف‌پذیرترند."),
                Example("A resilient economy bounces back.", "اقتصاد مقاوم به‌سرعت بازمی‌گردد.")
            ),
            synonyms = listOf("tough", "hardy"), antonyms = listOf("fragile"), collocations = listOf("resilient economy"),
            notes = "در مقالات مهندسی هم به کار می‌رود.", source = "Newspaper article", createdAt = T + 10, updatedAt = T + 20
        ),
        CardEntity(
            id = 2, deckId = 2, word = "look up to", partOfSpeech = "phrasal verb",
            persianMeaning = "به کسی احترام گذاشتن؛ او را الگو قرار دادن",
            notes = "He said \"hi\", then\nleft — a comma, quotes and a line break.", source = "Film, season 2",
            languageCode = "en-GB", createdAt = T + 11, updatedAt = T + 21
        ),
        CardEntity(
            id = 3, deckId = 1, word = "naïve", partOfSpeech = "adjective", persianMeaning = "ساده‌لوح، زودباور",
            notes = "Persian: «ساده‌لوح» (adj.) 🙂", createdAt = T + 12, updatedAt = T + 22
        ),
        CardEntity(id = 4, deckId = 1, word = "café", persianMeaning = "", notes = "Meaning left empty.", createdAt = T + 13, updatedAt = T + 23),
        CardEntity(
            id = 5, deckId = 1, word = "set", partOfSpeech = "verb / noun", persianMeaning = "۱. قرار دادن\n۲. مجموعه",
            examples = listOf(Example("Set the table.", "میز را بچین.")), createdAt = T + 14, updatedAt = T + 24
        ),
        CardEntity(
            id = 6, deckId = 2, word = "Zürich", persianMeaning = "زوریخ (‏شهری در Switzerland‏)",
            imageUri = "content://media/external/images/media/42", createdAt = T + 15, updatedAt = T + 25
        )
    )

    val schedules = listOf(
        CardScheduleEntity(cardId = 1, state = "REVIEW", dueAt = T + 86_400_000, repetitions = 3, intervalDays = 6, easeFactor = 2.6, lastReviewedAt = T + 30),
        CardScheduleEntity(cardId = 2, state = "LEARNING", dueAt = T + 600_000, learningStepIndex = 1, lastReviewedAt = T + 31),
        CardScheduleEntity(cardId = 3, dueAt = T), CardScheduleEntity(cardId = 4, dueAt = T),
        CardScheduleEntity(cardId = 5, dueAt = T), CardScheduleEntity(cardId = 6, dueAt = T)
    )

    val tags = listOf(TagEntity(id = 1, name = "واژگان"), TagEntity(id = 2, name = "phrasal"))
    val cardTags = listOf(CardTagCrossRef(1, 1), CardTagCrossRef(2, 2), CardTagCrossRef(3, 1), CardTagCrossRef(5, 1))
    val reviewLogs = listOf(
        ReviewLogEntity(id = 1, cardId = 1, rating = 3, reviewedAt = T + 30, previousIntervalDays = 1, nextIntervalDays = 6, responseTimeMillis = 4_200),
        ReviewLogEntity(id = 2, cardId = 2, rating = 1, reviewedAt = T + 31, previousIntervalDays = 0, nextIntervalDays = 0)
    )

    /** What v1a's `getAllWithDetails()` returned for these cards. */
    fun cardsWithDetails(): List<CardWithDetails> = cards.map { card ->
        CardWithDetails(
            card = card,
            schedule = schedules.firstOrNull { it.cardId == card.id },
            tags = cardTags.filter { it.cardId == card.id }.map { ref -> tags.first { it.id == ref.tagId } }
        )
    }

    /** As v1a's `exportBackupJson()` built it (its `version` default, 1). */
    fun fullBackup(): String = LexicoV1aExport.fullBackup(
        BackupData(
            exportedAt = EXPORTED_AT, decks = decks, cards = cards, schedules = schedules,
            tags = tags, cardTags = cardTags, reviewLogs = reviewLogs
        )
    )

    fun cardsJson(): String = LexicoV1aExport.cardsJson(EXPORTED_AT, cardsWithDetails(), decks.associateBy { it.id })

    fun cardsCsv(): String = LexicoV1aExport.cardsCsv(cardsWithDetails(), decks.associateBy { it.id })
}
