package com.rahmanilab.yamora.ui.decks.tree

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4a on the emulators (API 26 and API 36): the actual presentation engine and search index, measured with the same
 * workloads as the JVM benchmark ([DeckPresentationBench]). Every figure is logged as `YamoraTestMetrics` (CI prints
 * them). CI emulators are slower and noisier than phones, so the assertions are the proposal's targets (§8) with
 * headroom; the figures themselves are what the report quotes.
 */
@RunWith(AndroidJUnit4::class)
class DeckPresentationOnDeviceTest {

    private fun ms(v: String) = v.substringBefore(" ms").toDouble()

    @Test
    fun measureEveryShapeOnTheEmulator() {
        val failures = ArrayList<String>()
        for (shape in DeckPresentationBench.shapes()) {
            val r = DeckPresentationBench.run(shape, runs = 5)
            for ((k, v) in r.metrics) Log.i("YamoraTestMetrics", "B2.4a ${shape.label}: $k: $v")
            val m = r.metrics
            for ((k, v) in m) if (k.startsWith("search \"") && ms(v) > 60.0) failures += "${shape.label}: $k $v (target 30 ms)"
            if (ms(m.getValue("search index build")) > 240.0) failures += "${shape.label}: index build ${m["search index build"]} (target 60–120 ms)"
            if (r.decks <= 5_000 && ms(m.getValue("10 expand/collapse toggles")) / 10 > 32.0) failures += "${shape.label}: toggle ${m["10 expand/collapse toggles"]} per 10 (target 16 ms each)"
            // B2.4e (§8): first presentation of the 100-level chain plus 2,000 siblings, target ≤ 50 ms.
            if (shape.label == DeckPresentationBench.CHAIN_AND_SIBLINGS) {
                for (k in listOf(DeckPresentationBench.FIRST_COLLAPSED, DeckPresentationBench.FIRST_EXPANDED)) {
                    if (ms(m.getValue(k)) > 100.0) failures += "${shape.label}: $k ${m[k]} (target 50 ms)"
                }
            }
        }
        assertTrue(failures.joinToString(" || "), failures.isEmpty())
    }
}
