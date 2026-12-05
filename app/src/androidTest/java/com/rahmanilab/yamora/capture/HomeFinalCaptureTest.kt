package com.rahmanilab.yamora.capture

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EXPERIMENT ONLY (never merged). Drives the REAL app (real MainActivity, real navigation shell and bottom bar, real
 * HomeViewModel and database) through Home states and saves a real screenshot plus the measured element bounds of each.
 */
@RunWith(AndroidJUnit4::class)
class HomeFinalCaptureTest {

    @Test
    fun capture() {
        val args = InstrumentationRegistry.getArguments()
        val tag = args.getString("tag") ?: "x"
        val states = (args.getString("states") ?: "empty,due-and-new,caught-up").split(',').map { it.trim() }
        val c = ApplicationProvider.getApplicationContext<YamoraApplication>().container
        val db = c.database
        val lp = c.languagePairRepository
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            Thread.sleep(5000)
            val now = System.currentTimeMillis()

            fun wipe() = runBlocking { db.cardDao().getAllCards().forEach { db.cardDao().deleteById(it.id) } }
            fun deckIn(pair: Long) = runBlocking { c.deckRepository.createDeck("Capture deck $pair", "", pair) }
            fun add(deck: Long, n: Int, tag2: String, state: String, dueAt: Long) = runBlocking {
                (1..n).forEach { i ->
                    val id = db.cardDao().insert(CardEntity(deckId = deck, word = "$tag2$i", meaning = "m", createdAt = now, updatedAt = now))
                    db.cardScheduleDao().upsert(
                        CardScheduleEntity(cardId = id, state = state, dueAt = dueAt, repetitions = if (state == "NEW") 0 else 3, intervalDays = if (state == "NEW") 0 else 5)
                    )
                }
            }
            fun activate(pair: Long) = runBlocking { lp.setActive(pair) }

            val main = 1L
            val deck = deckIn(main)
            for (s in states) {
                wipe()
                activate(main)
                var d = deck
                when (s) {
                    "empty" -> Unit
                    "new-only" -> add(d, 6, "n", "NEW", now)
                    "due-only" -> add(d, 12, "d", "REVIEW", now - 3_600_000)
                    "due-and-new" -> { add(d, 18, "d", "REVIEW", now - 3_600_000); add(d, 6, "n", "NEW", now) }
                    "caught-up" -> add(d, 24, "f", "REVIEW", now + 2 * 86_400_000L)
                    "general" -> {
                        val gen = runBlocking { lp.createWorkspace(WorkspaceMode.GENERAL, "en", "en", "Biology 101") }.id
                        d = deckIn(gen); add(d, 7, "d", "REVIEW", now - 3_600_000); add(d, 4, "n", "NEW", now); activate(gen)
                    }
                    "long-name" -> {
                        val ws = runBlocking { lp.createWorkspace(WorkspaceMode.LANGUAGE, "fa", "pt", "Persian (Farsi) → Brazilian Portuguese · Medical vocabulary") }.id
                        d = deckIn(ws); add(d, 18, "d", "REVIEW", now - 3_600_000); add(d, 6, "n", "NEW", now); activate(ws)
                    }
                    else -> error("unknown state $s")
                }
                Thread.sleep(2000)
                var act: MainActivity? = null; sc.onActivity { act = it }; Shots.measure(act!!, "$tag-$s")
                Shots.save("$tag-$s")
            }
            activate(main)
        }
    }
}
