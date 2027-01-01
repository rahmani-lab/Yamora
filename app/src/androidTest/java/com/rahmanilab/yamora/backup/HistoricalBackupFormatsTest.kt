package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.added
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.restored
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Every historical backup shape, restored and merged (B2.6, M1).** The synthetic backups of
 * `androidTest/assets/historical-backups/` — one per schema, v1a to v10, each with exactly that schema's columns — restore
 * with every card, schedule and review record, and merge into existing data hierarchically: the matching top deck is
 * merged into, Unit › Lesson recreated below it (from v3; top level before, as those schemas had no hierarchy), the card
 * already there kept, the studied card's progress and history carried. Merging again adds nothing. Isolated in-memory
 * databases and preferences.
 */
@RunWith(AndroidJUnit4::class)
class HistoricalBackupFormatsTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val labels = listOf("v1a", "v1b", "v2", "v3", "v4", "v5", "v6", "v7", "v8", "v9", "v10")
    private val nested = setOf("v3", "v4", "v5", "v6", "v7", "v8", "v9", "v10")

    private fun asset(label: String): String =
        InstrumentationRegistry.getInstrumentation().context.assets.open("historical-backups/$label.json").use { it.readBytes().decodeToString() }

    private fun rig(block: (HierarchyTestEnv, ImportExportRepository) -> Unit) {
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                runBlocking {
                    env.db.languagePairDao().insert(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"))
                    env.settings.setActivePairId(1L)
                }
                block(env, ImportExportRepository(env.db, env.decks, env.cards, env.settings))
            }
        }
    }

    private fun HierarchyTestEnv.pathOf(deckId: Long): String {
        val decks = runBlocking { db.deckDao().getAll() }.associateBy { it.id }
        return generateSequence(decks[deckId]) { d -> d.parentId?.let { decks[it] } }.map { it.name }.toList().reversed().joinToString(" / ")
    }

    @Test
    fun everyHistoricalShapeRestores() {
        for (label in labels) rig { env, repo ->
            val result = runBlocking { repo.restoreBackupJson(asset(label), SafetyBackup.SKIP) }
            assertTrue("$label: ${result.message}", result.success)
            assertEquals(label, 3, result.restored.cards)
            assertEquals(label, 3, result.restored.decks)
            assertEquals(label, 2, result.restored.reviewRecords)
            val card = runBlocking { env.db.cardDao().getAllCards() }.single { it.word == "resilient" }
            assertEquals("$label: the meaning", "tough", card.meaning)
            assertEquals(label, if (label in nested) "Book / Unit / Lesson" else "Lesson", env.pathOf(card.deckId))
            assertEquals(label, 12, runBlocking { env.db.cardScheduleDao().getByCardId(card.id) }!!.intervalDays)
        }
    }

    @Test
    fun everyHistoricalShapeMergesHierarchically() {
        for (label in labels) rig { env, repo ->
            // Here already: the top deck "Book" with the card "calm".
            runBlocking {
                env.db.deckDao().insert(DeckEntity(id = 500, name = "Book", createdAt = 1, languagePairId = 1))
                env.db.cardDao().insert(CardEntity(id = 5000, deckId = 500, word = "calm", meaning = "mine", createdAt = 1, updatedAt = 1))
            }
            val result = runBlocking { repo.mergeBackupJson(asset(label), SafetyBackup.SKIP) }
            assertTrue("$label: ${result.message}", result.success)
            val counts = result.added
            assertEquals(label, 2, counts.cardsAdded)
            assertEquals("$label: calm is here already", 1, counts.cardsAlreadyThere)
            assertEquals(label, 1, counts.decksMerged)
            assertEquals(label, 2, counts.decksCreated)
            assertEquals("$label: the studied card's history", 2, counts.reviewRecords)
            val cards = runBlocking { env.db.cardDao().getAllCards() }
            assertEquals("$label: calm kept as it was", "mine", cards.single { it.word == "calm" }.meaning)
            val resilient = cards.single { it.word == "resilient" }
            assertEquals(label, if (label in nested) "Book / Unit / Lesson" else "Lesson", env.pathOf(resilient.deckId))
            assertEquals(label, if (label in nested) "Book / Unit" else "Unit", env.pathOf(cards.single { it.word == "brave" }.deckId))
            assertEquals(label, 12, runBlocking { env.db.cardScheduleDao().getByCardId(resilient.id) }!!.intervalDays)
            assertEquals(label, 2, runBlocking { env.db.reviewLogDao().getAll() }.count { it.cardId == resilient.id })

            val again = runBlocking { repo.mergeBackupJson(asset(label), SafetyBackup.SKIP) }
            assertTrue("$label again: ${again.message}", again.success)
            assertEquals("$label again", 0, again.added.cardsAdded)
            assertEquals("$label again", 0, again.added.decksCreated)
        }
    }
}
