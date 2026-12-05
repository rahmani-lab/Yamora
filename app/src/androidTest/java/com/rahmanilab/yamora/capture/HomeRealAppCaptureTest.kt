package com.rahmanilab.yamora.capture

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EXPERIMENT ONLY (never merged). Drives the REAL app (MainActivity, real navigation and bottom bar) through the
 * Home states by writing cards into the app's own database, and screenshots the device screen each time.
 */
@RunWith(AndroidJUnit4::class)
class HomeRealAppCaptureTest {

    @Test
    fun captureRealHomeStates() {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("real") == "no") return
        val c = ApplicationProvider.getApplicationContext<YamoraApplication>().container
        val db = c.database
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(5000)
            runBlocking { db.cardDao().getAllCards().forEach { db.cardDao().deleteById(it.id) } }
            val deckId = runBlocking { c.deckRepository.createDeck("Capture deck", "", 1L) }
            val now = System.currentTimeMillis()
            fun add(n: Int, tag: String, state: String, dueAt: Long): List<Long> = runBlocking {
                (1..n).map { i ->
                    val id = db.cardDao().insert(CardEntity(deckId = deckId, word = "$tag$i", meaning = "m", createdAt = now, updatedAt = now))
                    db.cardScheduleDao().upsert(
                        CardScheduleEntity(cardId = id, state = state, dueAt = dueAt, repetitions = if (state == "NEW") 0 else 3, intervalDays = if (state == "NEW") 0 else 5)
                    )
                    id
                }
            }
            fun reschedule(ids: List<Long>, state: String, dueAt: Long) = runBlocking {
                ids.forEach { db.cardScheduleDao().upsert(CardScheduleEntity(cardId = it, state = state, dueAt = dueAt, repetitions = 3, intervalDays = 5)) }
            }

            Shots.save("real-1-empty-workspace")
            val newIds = add(6, "n", "NEW", now)
            Shots.save("real-2-new-only")
            val dueIds = add(18, "d", "REVIEW", now - 3_600_000)
            Shots.save("real-3-due-and-new")
            reschedule(newIds, "REVIEW", now + 3 * 86_400_000L)
            Shots.save("real-4-due-only")
            reschedule(dueIds, "REVIEW", now + 2 * 86_400_000L)
            Shots.save("real-5-caught-up")
        }
    }
}
