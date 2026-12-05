package com.rahmanilab.yamora.capture

import android.graphics.Rect
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** EXPERIMENT ONLY (never merged): measures real window insets and the bounds of every on-screen node of Home. */
@RunWith(AndroidJUnit4::class)
class HomeMeasureTest {

    private fun walk(n: AccessibilityNodeInfo?, depth: Int, out: StringBuilder, d: Float) {
        if (n == null) return
        val r = Rect(); n.getBoundsInScreen(r)
        val text = (n.text ?: n.contentDescription ?: "").toString().replace("\n", " ")
        if (text.isNotEmpty() || n.isClickable || n.isScrollable) {
            out.append("  ".repeat(depth)).append(n.className).append(" | ").append(text).append(" | clickable=").append(n.isClickable)
                .append(" scrollable=").append(n.isScrollable)
                .append(" | px=[").append(r.left).append(',').append(r.top).append(',').append(r.right).append(',').append(r.bottom).append("]")
                .append(" | dp=[").append("%.1f,%.1f,%.1f,%.1f".format(r.left / d, r.top / d, r.right / d, r.bottom / d)).append("] h=")
                .append("%.1f".format(r.height() / d)).append('\n')
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, out, d)
    }

    @Test
    fun measure() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = ApplicationProvider.getApplicationContext<YamoraApplication>().container
        val db = c.database
        val dir = File(inst.targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            Thread.sleep(5000)
            runBlocking { db.cardDao().getAllCards().forEach { db.cardDao().deleteById(it.id) } }
            val deckId = runBlocking { c.deckRepository.createDeck("Capture deck", "", 1L) }
            val now = System.currentTimeMillis()
            fun add(n: Int, tag: String, state: String, dueAt: Long) = runBlocking {
                (1..n).forEach { i ->
                    val id = db.cardDao().insert(CardEntity(deckId = deckId, word = "$tag$i", meaning = "m", createdAt = now, updatedAt = now))
                    db.cardScheduleDao().upsert(CardScheduleEntity(cardId = id, state = state, dueAt = dueAt, repetitions = if (state == "NEW") 0 else 3, intervalDays = if (state == "NEW") 0 else 5))
                }
            }
            fun dump(name: String) {
                Thread.sleep(2000)
                val out = StringBuilder()
                sc.onActivity { a ->
                    val v = a.window.decorView
                    val ins = ViewCompat.getRootWindowInsets(v)!!
                    val sb = ins.getInsets(WindowInsetsCompat.Type.statusBars())
                    val nb = ins.getInsets(WindowInsetsCompat.Type.navigationBars())
                    val dm = a.resources.displayMetrics
                    out.append("density=${dm.density} screenPx=${dm.widthPixels}x${dm.heightPixels} screenDp=${dm.widthPixels / dm.density}x${dm.heightPixels / dm.density}\n")
                    out.append("statusBarTopPx=${sb.top} (dp ${sb.top / dm.density}) navBarBottomPx=${nb.bottom} (dp ${nb.bottom / dm.density}) navigation_mode=${Settings.Secure.getInt(a.contentResolver, "navigation_mode", -1)}\n")
                    walk(inst.uiAutomation.rootInActiveWindow, 0, out, dm.density)
                }
                File(dir, "measure-$name.txt").writeText(out.toString())
                Shots.save("shot-$name")
            }
            dump("empty")
            add(18, "d", "REVIEW", now - 3_600_000); add(6, "n", "NEW", now)
            dump("due-and-new")
        }
    }
}
