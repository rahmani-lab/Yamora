package com.rahmanilab.yamora.ui.decks.tree

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B2.4a: measures the actual presentation engine and search index on the desktop JVM (CI's unit-test job). Prints one
 * line per shape (`B24A-BENCH`). Only generous sanity ceilings are asserted, so slow CI machines don't fail it; the
 * targets of `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §8 are checked on the emulators (`DeckPresentationOnDeviceTest`).
 */
class DeckPresentationBenchmarkTest {

    @Test
    fun measureEveryShape() {
        for (shape in DeckPresentationBench.shapes()) {
            val r = DeckPresentationBench.run(shape)
            println("B24A-BENCH " + DeckPresentationBench.format(r))
            val search = r.metrics.filterKeys { it.startsWith("search \"") }.values.map { it.substringBefore(" ms").toDouble() }
            assertTrue("${shape.label}: a search took ${search.maxOrNull()} ms", search.all { it < 500.0 })
        }
    }
}
