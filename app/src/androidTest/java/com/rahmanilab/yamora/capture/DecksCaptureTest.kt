package com.rahmanilab.yamora.capture

import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EXPERIMENT ONLY (never merged). Drives the REAL app to the Decks tab with realistic decks written into the app's own
 * database (simple decks, books with lessons, long names, a third nesting level) and takes real screenshots + bounds.
 */
@RunWith(AndroidJUnit4::class)
class DecksCaptureTest {

    private class Spec(val name: String, val desc: String = "", val parent: String? = null, val cards: Int, val due: Int, val new: Int)

    private val spanish = (1..12).map { Spec("Lesson $it — ${listOf("Present tense", "Past tense", "Future", "Ser and estar", "Pronouns", "Articles", "Questions", "Negation", "Commands", "Subjunctive", "Conditionals", "Reported speech")[it - 1]}", "", "Spanish Grammar", 10 + it, it % 4, it % 3) }

    // Created oldest first; the Decks screen lists newest first, so the screen shows: German A1, My Words, the long
    // Persian deck, Spanish Grammar (12 lessons), Biology 101, Anatomy (3 levels), Travel phrases (empty).
    private val specs: List<Spec> = listOf(Spec("Travel phrases", "", null, 0, 0, 0),
        Spec("Anatomy", "", null, 10, 2, 1), Spec("Cardiology", "", "Anatomy", 20, 4, 2), Spec("Valves", "", "Cardiology", 15, 3, 1),
        Spec("Biology 101", "Cell structure, genetics and evolution for the autumn semester", null, 64, 5, 12),
        Spec("Spanish Grammar", "", null, 0, 0, 0)) + spanish + listOf(
        Spec("Persian (Farsi) → Brazilian Portuguese · Medical vocabulary — advanced clinical terms and abbreviations",
            "Cardiology, neurology and pharmacology terms collected from lectures and textbooks, sorted by chapter", null, 210, 31, 9),
        Spec("My Words", "", null, 120, 14, 8),
        Spec("German A1", "Textbook units 1 to 4", null, 6, 1, 0),
        Spec("Lektion 1 — Begrüßung", "", "German A1", 24, 3, 2), Spec("Lektion 2 — Zahlen", "", "German A1", 30, 0, 4),
        Spec("Lektion 3 — Essen und Trinken", "", "German A1", 28, 6, 0), Spec("Lektion 4 — Familie", "", "German A1", 22, 0, 0))

    private fun findAll(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, pred: (AccessibilityNodeInfo) -> Boolean) {
        if (n == null) return
        if (pred(n)) out += n
        for (i in 0 until n.childCount) findAll(n.getChild(i), out, pred)
    }

    private fun root(): AccessibilityNodeInfo? {
        val inst = InstrumentationRegistry.getInstrumentation()
        var r = inst.uiAutomation.rootInActiveWindow
        var t = 0
        while ((r == null || r.childCount == 0) && t < 8) { Thread.sleep(700); r = inst.uiAutomation.rootInActiveWindow; t++ }
        return r
    }

    private fun clickClickableAncestor(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null) { if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true; n = n.parent }
        return false
    }

    @Test
    fun capture() {
        val args = InstrumentationRegistry.getArguments()
        val tag = args.getString("tag") ?: "x"
        val states = (args.getString("states") ?: "empty,populated").split(',').map { it.trim() }
        val c = ApplicationProvider.getApplicationContext<YamoraApplication>().container
        val db = c.database
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            Thread.sleep(5000)
            var act: MainActivity? = null; sc.onActivity { act = it }
            val decksLabel = act!!.getString(R.string.nav_decks)
            val moreLabel = act!!.getString(R.string.action_more)
            val now = System.currentTimeMillis()

            fun wipe() = runBlocking { db.deckDao().getAll().forEach { db.deckDao().delete(it) } }
            fun seed() = runBlocking {
                val ids = HashMap<String, Long>()
                var t = now - 10_000_000L
                specs.forEach { s ->
                    t += 1000   // later in the list = newer = shown first (newest first)
                    val id = db.deckDao().insert(DeckEntity(name = s.name, description = s.desc, createdAt = t, languagePairId = 1L, parentId = s.parent?.let { ids[it] }))
                    ids[s.name] = id
                    for (i in 1..s.cards) {
                        val state = if (i <= s.new) "NEW" else "REVIEW"
                        val due = if (state == "NEW") now else if (i - s.new <= s.due) now - 3_600_000 else now + 3 * 86_400_000L
                        val cid = db.cardDao().insert(CardEntity(deckId = id, word = "${s.name.take(6)}$i", meaning = "m", createdAt = now, updatedAt = now))
                        db.cardScheduleDao().upsert(CardScheduleEntity(cardId = cid, state = state, dueAt = due, repetitions = if (state == "NEW") 0 else 3, intervalDays = if (state == "NEW") 0 else 5))
                    }
                }
            }
            val homeLabel = act!!.getString(R.string.nav_home)
            fun clickNav(label: String) {
                val nodes = ArrayList<AccessibilityNodeInfo>()
                findAll(root(), nodes) { it.text?.toString() == label || it.contentDescription?.toString() == label }
                // the bottom-navigation label is the last matching text on screen
                nodes.lastOrNull()?.let { clickClickableAncestor(it) }
                Thread.sleep(2500)
            }
            fun openDecks() { clickNav(homeLabel); clickNav(decksLabel) }   // via Home so the list is created fresh, at its top
            fun shot(name: String) {
                Thread.sleep(800)
                var a: MainActivity? = null; sc.onActivity { a = it }
                Shots.measure(a!!, "$tag-$name"); Shots.save("$tag-$name")
            }
            fun scrollable(): AccessibilityNodeInfo? { val l = ArrayList<AccessibilityNodeInfo>(); findAll(root(), l) { it.isScrollable }; return l.firstOrNull() }
            fun scroll(forward: Boolean) { scrollable()?.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD); Thread.sleep(1200) }
            fun density() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            fun screenW() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels

            for (s in states) {
                when (s) {
                    "empty" -> { wipe(); openDecks(); shot("empty") }
                    "populated" -> { wipe(); seed(); openDecks(); shot("populated-top") }
                    "scroll" -> { scroll(true); shot("populated-scroll1"); scroll(true); shot("populated-scroll2"); scroll(true); shot("populated-scroll3"); repeat(6) { scroll(false) } }
                    "expanded" -> {
                        // expand the first book (the expand icon is a 48 dp button at the start edge of a book card)
                        val l = ArrayList<AccessibilityNodeInfo>(); findAll(root(), l) { it.isClickable && it.className == "android.widget.Button" }
                        val d = density()
                        // the expand/collapse chevron is a 48 dp icon button (class Button); the floating action button is 56 dp
                        val btn = l.firstOrNull { n -> val r = Rect(); n.getBoundsInScreen(r); r.width() / d in 46f..50f && r.height() / d in 46f..50f }
                        btn?.performAction(AccessibilityNodeInfo.ACTION_CLICK); Thread.sleep(1500); shot("book-expanded")
                        scroll(true); shot("book-expanded-scroll1")
                        repeat(4) { scroll(false) }
                    }
                    "menu" -> {
                        val l = ArrayList<AccessibilityNodeInfo>(); findAll(root(), l) { it.contentDescription?.toString() == moreLabel }
                        l.firstOrNull()?.let { clickClickableAncestor(it) }; Thread.sleep(1200); shot("menu-open")
                        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(800)
                    }
                    else -> error("unknown state $s")
                }
            }
        }
    }
}
