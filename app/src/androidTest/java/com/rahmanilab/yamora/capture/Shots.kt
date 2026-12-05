package com.rahmanilab.yamora.capture

import android.graphics.Bitmap
import android.graphics.Rect
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import java.io.File
import java.io.FileOutputStream

/** EXPERIMENT ONLY (never merged): real device-screen screenshots and measured element bounds. */
object Shots {
    private fun dir(): File {
        val inst = InstrumentationRegistry.getInstrumentation()
        return File(inst.targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
    }

    fun save(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        Thread.sleep(1500)
        val bmp = inst.uiAutomation.takeScreenshot() ?: error("no screenshot")
        FileOutputStream(File(dir(), "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun walk(n: AccessibilityNodeInfo?, depth: Int, out: StringBuilder, d: Float) {
        if (n == null) return
        val r = Rect(); n.getBoundsInScreen(r)
        val text = (n.text ?: n.contentDescription ?: "").toString().replace("\n", " ")
        if (text.isNotEmpty() || n.isClickable || n.isScrollable) {
            out.append("  ".repeat(depth)).append(n.className).append(" | ").append(text).append(" | clickable=").append(n.isClickable)
                .append(" scrollable=").append(n.isScrollable)
                .append(" | dp=[").append("%.1f,%.1f,%.1f,%.1f".format(java.util.Locale.ROOT, r.left / d, r.top / d, r.right / d, r.bottom / d)).append("] h=")
                .append("%.1f".format(java.util.Locale.ROOT, r.height() / d)).append('\n')
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, out, d)
    }

    /** Writes window insets and the bounds (in dp) of every labelled or clickable node of the focused window. */
    fun measure(activity: MainActivity, name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val out = StringBuilder()
        val v = activity.window.decorView
        val ins = ViewCompat.getRootWindowInsets(v)
        val dm = activity.resources.displayMetrics
        val sb = ins?.getInsets(WindowInsetsCompat.Type.statusBars())
        val nb = ins?.getInsets(WindowInsetsCompat.Type.navigationBars())
        val cut = ins?.displayCutout
        out.append("screenDp=${dm.widthPixels / dm.density}x${dm.heightPixels / dm.density} density=${dm.density} fontScale=${activity.resources.configuration.fontScale} layoutDir=${activity.resources.configuration.layoutDirection} locale=${activity.resources.configuration.locales[0]}\n")
        out.append("statusBarTopDp=${(sb?.top ?: 0) / dm.density} navBarBottomDp=${(nb?.bottom ?: 0) / dm.density} navigation_mode=${Settings.Secure.getInt(activity.contentResolver, "navigation_mode", -1)} cutoutTopDp=${(cut?.safeInsetTop ?: 0) / dm.density}\n")
        // The first accessibility query after a launch can return an empty tree; retry until Home's nodes are there.
        var tries = 0
        var root = inst.uiAutomation.rootInActiveWindow
        while ((root == null || root.childCount == 0) && tries < 8) { Thread.sleep(700); root = inst.uiAutomation.rootInActiveWindow; tries++ }
        out.append("accessibilityTries=$tries\n")
        walk(root, 0, out, dm.density)
        File(dir(), "measure-$name.txt").writeText(out.toString())
    }
}
