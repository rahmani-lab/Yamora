package com.rahmanilab.yamora.capture

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream

/** EXPERIMENT ONLY (never merged): saves a real screenshot of the device screen as a PNG. */
object Shots {
    fun save(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        Thread.sleep(1500)
        val bmp = inst.uiAutomation.takeScreenshot() ?: error("no screenshot")
        val dir = File(inst.targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
