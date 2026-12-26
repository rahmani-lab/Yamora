package com.rahmanilab.yamora.testsupport

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.di.AppContainer
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue

/**
 * B2.4e: the 5,000 decks of the in-app benchmarks (250 books of 20, two cards each, half new and half due), added to the
 * **benchmark build's** own active workspace, beside its starter deck. Only for tests that run in the benchmark build
 * (`com.rahmanilab.yamora.benchmark`), whose data belongs to no user. Returns the first book's id ("Book 0").
 */
object BenchmarkDecks {
    const val FIRST_ID = 1_000_000L
    const val BENCHMARK_PACKAGE = "com.rahmanilab.yamora.benchmark"

    suspend fun seed(container: AppContainer): Long {
        // The app's own first-launch work (a workspace and its starter deck) first.
        val deadline = System.currentTimeMillis() + 20_000
        while (!container.settingsRepository.isSeeded() && System.currentTimeMillis() < deadline) delay(100)
        assertTrue("the app's first-launch seeding did not finish", container.settingsRepository.isSeeded())
        val pair = container.settingsRepository.currentActivePairId()
        val db = container.database
        val first = FIRST_ID
        if (db.deckDao().getAll().none { it.id == first }) {
            val now = System.currentTimeMillis()
            val decks = ArrayList<DeckEntity>(5_000)
            var id = first
            repeat(250) { t ->
                val top = id++
                decks += DeckEntity(id = top, name = "Book $t", createdAt = now - (top - first), languagePairId = pair)
                repeat(19) { k ->
                    decks += DeckEntity(id = id, name = "Unit $t.$k", createdAt = now - (id - first), languagePairId = pair, parentId = top); id++
                }
            }
            db.deckDao().insertAll(decks)
            val cards = decks.flatMapIndexed { i, d ->
                listOf(
                    CardEntity(id = first + 2L * i + 1, deckId = d.id, word = "w${d.id}a", meaning = "m", createdAt = now, updatedAt = now),
                    CardEntity(id = first + 2L * i + 2, deckId = d.id, word = "w${d.id}b", meaning = "m", createdAt = now, updatedAt = now)
                )
            }
            db.cardDao().insertAll(cards)
            db.cardScheduleDao().insertAll(cards.mapIndexed { i, c ->
                if (i % 2 == 0) CardScheduleEntity(cardId = c.id, state = "NEW", dueAt = now)
                else CardScheduleEntity(cardId = c.id, state = "REVIEW", dueAt = now - 3_600_000, repetitions = 2, intervalDays = 3)
            })
        }
        return first
    }
}
