package com.rahmanilab.yamora.ui.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The vertical rhythm of Home.
 *
 * On a small viewport the content is laid out at the [Compact] values, exactly as before. When the viewport is
 * taller than that compact content, [forSlack] hands the spare height out in two stages instead of leaving it as one
 * empty block under the last button:
 *
 * 1. across the sections (wordmark row, workspace switcher, hero, Reading / Smart Practice rows, gaps), in proportion
 *    to a weight, each growing by at most its own cap, so nothing becomes oversized;
 * 2. whatever is still left goes, up to a cap, into the gap above "Add a card", which moves it toward the bottom
 *    navigation.
 *
 * Whatever remains after both stages (very tall viewports) stays below "Add a card". Nothing grows beyond its cap, no
 * text is made smaller and no touch target shrinks. The function is pure so it is unit-tested; the screen measures
 * the real content height and viewport and passes the difference in.
 */
@Immutable
internal data class HomeSpacing(
    /** Space above the wordmark row. */
    val top: Dp,
    val wordmarkRow: Dp,
    val wordmarkToSwitcher: Dp,
    val switcherMinHeight: Dp,
    val switcherToHero: Dp,
    /** Vertical padding above and below the Due / New hero. */
    val heroVPad: Dp,
    val countsToStart: Dp,
    val startMinHeight: Dp,
    val heroToGrouped: Dp,
    /** Vertical padding of each Reading / Smart Practice row. */
    val rowVPad: Dp,
    val groupedToAdd: Dp,
    val addToBottom: Dp,
    /** Extra gap above "Add a card" that moves it toward the bottom navigation on tall viewports. */
    val addAnchorGap: Dp,
    /** Larger Due / New numerals (the existing `displaySmall` role) when there is room. */
    val prominentCounts: Boolean
) {
    companion object {
        /** The compact layout: identical to the layout before adaptive spacing. */
        val Compact = HomeSpacing(
            top = 0.dp, wordmarkRow = 40.dp, wordmarkToSwitcher = 4.dp, switcherMinHeight = 48.dp, switcherToHero = 16.dp,
            heroVPad = 4.dp, countsToStart = 12.dp, startMinHeight = 48.dp, heroToGrouped = 16.dp, rowVPad = 8.dp,
            groupedToAdd = 16.dp, addToBottom = 12.dp, addAnchorGap = 0.dp, prominentCounts = false
        )

        /** Spare height at which the Due / New numerals step up to `displaySmall` (costs 2 dp of line height). */
        internal const val PROMINENT_COUNTS_SLACK = 80f
        private const val PROMINENT_COUNTS_COST = 2f

        /** Never grow the layout into the last few dp: rounding and font metrics must not push it into scrolling. */
        private const val SAFETY_MARGIN = 2f

        /** Cap of the gap above "Add a card" (stage 2). */
        internal const val ANCHOR_CAP = 64f

        /** One growable part of the layout: how far it may grow, its weight, and how many times its growth is counted. */
        private class Part(val cap: Float, val weight: Float, val times: Int)

        /**
         * The spacing for [slackDp] of spare height: the viewport height minus the height of the compact content.
         *
         * @param rowCount Reading / Smart Practice rows (2 in language workspaces, 1 in general-study ones)
         * @param heroHasPadding whether the hero carries vertical padding (the Due / New hero and its loading state)
         * @param hasAddButton whether "Add a card" is shown (not in an empty workspace or while loading)
         */
        fun forSlack(slackDp: Float, rowCount: Int, heroHasPadding: Boolean, hasAddButton: Boolean): HomeSpacing {
            val budget0 = slackDp - SAFETY_MARGIN
            if (budget0 <= 0f) return Compact
            val prominent = budget0 >= PROMINENT_COUNTS_SLACK
            val budget = budget0 - if (prominent) PROMINENT_COUNTS_COST else 0f

            val parts = linkedMapOf(
                "top" to Part(8f, 1f, 1),
                "wordmarkRow" to Part(16f, 1f, 1),
                "wordmarkToSwitcher" to Part(8f, 1f, 1),
                "switcher" to Part(8f, 1f, 1),
                "switcherToHero" to Part(20f, 2f, 1),
                "heroVPad" to Part(10f, 2f, if (heroHasPadding) 2 else 0),
                "countsToStart" to Part(8f, 1f, 1),
                "start" to Part(4f, 0.5f, 1),
                "heroToGrouped" to Part(20f, 2f, 1),
                "rowVPad" to Part(8f, 2f, 2 * rowCount.coerceAtLeast(1)),
                "groupedToAdd" to Part(20f, 2f, if (hasAddButton) 1 else 0),
                "addToBottom" to Part(12f, 1f, 1)
            ).filterValues { it.times > 0 }

            // Stage 1: proportional to weight, each part limited by its cap (water-filling on lambda).
            val maxTotal = parts.values.sumOf { (it.cap * it.times).toDouble() }.toFloat()
            val target = minOf(budget, maxTotal)
            var lo = 0f
            var hi = parts.values.maxOf { it.cap / it.weight }
            repeat(40) {
                val mid = (lo + hi) / 2f
                val used = parts.values.sumOf { (minOf(it.cap, it.weight * mid) * it.times).toDouble() }.toFloat()
                if (used < target) lo = mid else hi = mid
            }
            val lambda = (lo + hi) / 2f
            fun grow(name: String): Float = parts[name]?.let { minOf(it.cap, it.weight * lambda) } ?: 0f
            val used = parts.values.sumOf { (minOf(it.cap, it.weight * lambda) * it.times).toDouble() }.toFloat()

            // Stage 2: what is left (bounded) moves "Add a card" toward the bottom navigation.
            val anchor = if (hasAddButton) (budget - used).coerceIn(0f, ANCHOR_CAP) else 0f

            val c = Compact
            return HomeSpacing(
                top = c.top + grow("top").dp,
                wordmarkRow = c.wordmarkRow + grow("wordmarkRow").dp,
                wordmarkToSwitcher = c.wordmarkToSwitcher + grow("wordmarkToSwitcher").dp,
                switcherMinHeight = c.switcherMinHeight + grow("switcher").dp,
                switcherToHero = c.switcherToHero + grow("switcherToHero").dp,
                heroVPad = c.heroVPad + grow("heroVPad").dp,
                countsToStart = c.countsToStart + grow("countsToStart").dp,
                startMinHeight = c.startMinHeight + grow("start").dp,
                heroToGrouped = c.heroToGrouped + grow("heroToGrouped").dp,
                rowVPad = c.rowVPad + grow("rowVPad").dp,
                groupedToAdd = c.groupedToAdd + grow("groupedToAdd").dp,
                addToBottom = c.addToBottom + grow("addToBottom").dp,
                addAnchorGap = anchor.dp,
                prominentCounts = prominent
            )
        }
    }
}
