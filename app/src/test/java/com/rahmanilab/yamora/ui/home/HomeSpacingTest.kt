package com.rahmanilab.yamora.ui.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The adaptive vertical spacing of Home: bounded, proportional, and exactly the compact layout when there is no room. */
class HomeSpacingTest {

    private val c = HomeSpacing.Compact

    private fun spacing(slack: Float, rows: Int = 2, heroPad: Boolean = true, add: Boolean = true) =
        HomeSpacing.forSlack(slack, rows, heroPad, add)

    /** Total height added over the compact layout, counting each part as often as the layout uses it. */
    private fun added(s: HomeSpacing, rows: Int = 2, heroPad: Boolean = true, add: Boolean = true): Float {
        fun d(a: Dp, b: Dp) = a.value - b.value
        var total = d(s.top, c.top) + d(s.wordmarkRow, c.wordmarkRow) + d(s.wordmarkToSwitcher, c.wordmarkToSwitcher) +
            d(s.switcherMinHeight, c.switcherMinHeight) + d(s.switcherToHero, c.switcherToHero) +
            d(s.countsToStart, c.countsToStart) + d(s.startMinHeight, c.startMinHeight) + d(s.heroToGrouped, c.heroToGrouped) +
            d(s.rowVPad, c.rowVPad) * 2 * rows + d(s.addToBottom, c.addToBottom)
        if (heroPad) total += d(s.heroVPad, c.heroVPad) * 2
        if (add) total += d(s.groupedToAdd, c.groupedToAdd) + s.addAnchorGap.value
        if (s.prominentCounts) total += 2f
        return total
    }

    @Test
    fun noSpareHeight_isExactlyTheCompactLayout() {
        assertEquals(c, spacing(0f))
        assertEquals(c, spacing(1.5f))      // inside the safety margin
        assertEquals(c, spacing(-40f))      // content taller than the viewport: it scrolls, spacing stays compact
    }

    @Test
    fun compactValues_matchTheLayoutBeforeAdaptiveSpacing() {
        assertEquals(40.dp, c.wordmarkRow)
        assertEquals(48.dp, c.switcherMinHeight)
        assertEquals(48.dp, c.startMinHeight)
        assertEquals(8.dp, c.rowVPad)           // rows are 64 dp: 48 dp of text plus 2 x 8 dp
        assertEquals(16.dp, c.heroToGrouped)
        assertFalse(c.prominentCounts)
    }

    @Test
    fun neverUsesMoreThanTheSpareHeight() {
        for (slack in listOf(5f, 20f, 60f, 100f, 150f, 200f, 260f, 300f, 400f, 900f)) {
            for (rows in listOf(1, 2)) for (heroPad in listOf(true, false)) for (add in listOf(true, false)) {
                val used = added(spacing(slack, rows, heroPad, add), rows, heroPad, add)
                assertTrue("slack $slack rows $rows heroPad $heroPad add $add used $used", used <= slack + 0.01f)
            }
        }
    }

    @Test
    fun spaceIsSpreadAcrossSections_notPutInOneBlock() {
        val s = spacing(120f)
        // a moderate amount of spare height reaches several sections and none of the caps yet
        assertTrue(s.wordmarkRow > c.wordmarkRow)
        assertTrue(s.switcherToHero > c.switcherToHero)
        assertTrue(s.heroToGrouped > c.heroToGrouped)
        assertTrue(s.rowVPad > c.rowVPad)
        assertTrue(s.groupedToAdd > c.groupedToAdd)
        assertEquals(0.dp, s.addAnchorGap)      // the anchor gap only starts once the sections are full
    }

    @Test
    fun everyPartIsBounded_andAnchorGapIsBounded() {
        val s = spacing(5000f)
        assertEquals(c.top.value + 8f, s.top.value, 0.05f)
        assertEquals(c.wordmarkRow.value + 16f, s.wordmarkRow.value, 0.05f)
        assertEquals(c.switcherMinHeight.value + 8f, s.switcherMinHeight.value, 0.05f)
        assertEquals(c.heroToGrouped.value + 20f, s.heroToGrouped.value, 0.05f)
        assertEquals(c.rowVPad.value + 8f, s.rowVPad.value, 0.05f)      // rows grow from 64 to 80 dp
        assertEquals(c.startMinHeight.value + 4f, s.startMinHeight.value, 0.05f)
        assertEquals(HomeSpacing.ANCHOR_CAP, s.addAnchorGap.value, 0.05f)
        assertTrue(s.prominentCounts)
    }

    @Test
    fun anchorGap_onlyAfterTheSectionsAreFull_andOnlyWithAnAddButton() {
        val maxSections = added(spacing(5000f), add = true) - HomeSpacing.ANCHOR_CAP - 2f
        assertEquals(0f, spacing(maxSections - 10f).addAnchorGap.value, 0.01f)
        assertTrue(spacing(maxSections + 30f).addAnchorGap.value > 20f)
        assertEquals(0.dp, spacing(5000f, add = false).addAnchorGap)
    }

    @Test
    fun growthIsMonotonic_asTheViewportGetsTaller() {
        var previous = 0f
        for (slack in 0..600 step 10) {
            val used = added(spacing(slack.toFloat()))
            assertTrue("slack $slack used $used previous $previous", used + 0.01f >= previous)
            previous = used
        }
    }

    @Test
    fun dueNewNumerals_stepUpOnlyWhenThereIsRoom() {
        assertFalse(spacing(HomeSpacing.PROMINENT_COUNTS_SLACK - 5f).prominentCounts)
        assertTrue(spacing(HomeSpacing.PROMINENT_COUNTS_SLACK + 5f).prominentCounts)
    }

    @Test
    fun generalStudyWorkspace_hasOneRow_andTheSameCaps() {
        val s = spacing(5000f, rows = 1)
        assertEquals(c.rowVPad.value + 8f, s.rowVPad.value, 0.05f)
        assertTrue(added(spacing(100f, rows = 1), rows = 1) <= 100.01f)
    }

    @Test
    fun noAddButton_noHeroPadding_putsNothingInThoseParts() {
        val s = spacing(5000f, heroPad = false, add = false)
        assertEquals(c.heroVPad, s.heroVPad)
        assertEquals(c.groupedToAdd, s.groupedToAdd)
        assertEquals(0.dp, s.addAnchorGap)
    }
}
