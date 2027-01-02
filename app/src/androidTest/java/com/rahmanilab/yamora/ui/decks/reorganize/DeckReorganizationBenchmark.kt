package com.rahmanilab.yamora.ui.decks.reorganize

import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.repository.DeckReorganizer
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationOutcome
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.AwakeDeviceRule
import com.rahmanilab.yamora.testsupport.DeviceConditions
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **M2, D-4: Merge and Group timings, measured and reported, not gated** (`M2_DESIGN_PROPOSAL.md` §2.9). Gating them
 * later would be a new gate, which needs the owner's approval. Every run checks its result, so a wrong outcome fails.
 *
 * Data: 250 top-level decks with 19 sub-decks each (5,000 decks), 2 cards per deck (10,000 cards with schedules), as in
 * the gated list benchmark; in-memory database, isolated settings.
 *
 * Reported against these targets: the selection screen ready ≤ 300 ms for 5,000 decks (its rows and selection bar, then
 * its frame, composed in the open dialog as after Next); a preview for 5,000 selected decks and 10,000 cards ≤ 300 ms;
 * a reorganization of 10,000 cards ≤ 1 s (it runs off the main thread). Opening the dialog's window is reported for
 * context. CI runs it in the debug build.
 */
@RunWith(AndroidJUnit4::class)
class DeckReorganizationBenchmark {

    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(AwakeDeviceRule()).around(compose)

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun metric(label: String, value: String) = Log.i("YamoraTestMetrics", "M2 reorganize, 5,000 decks: $label: $value")

    private fun ms(nanos: Long) = nanos / 1_000_000.0
    private fun fmt(v: Double) = "%.1f ms".format(v)
    private fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]

    private inline fun <T> timed(block: () -> T): Pair<Double, T> {
        val t = System.nanoTime()
        val r = block()
        return ms(System.nanoTime() - t) to r
    }

    private fun keepScreenOn() = compose.activityRule.scenario.onActivity { DeviceConditions.keepScreenOn(it) }

    private fun seed(e: HierarchyTestEnv) {
        val now = System.currentTimeMillis()
        runBlocking {
            val decks = ArrayList<DeckEntity>(5_000)
            var id = 1L
            repeat(250) { t ->
                val top = id++
                decks += DeckEntity(id = top, name = "Book $t", createdAt = now - top, languagePairId = e.pair)
                repeat(19) { k -> decks += DeckEntity(id = id, name = "Unit $t.$k", createdAt = now - id, languagePairId = e.pair, parentId = top); id++ }
            }
            e.db.deckDao().insertAll(decks)
            val cards = decks.flatMapIndexed { i, d ->
                listOf(CardEntity(id = 2L * i + 1, deckId = d.id, word = "w${d.id}a", meaning = "m", createdAt = now, updatedAt = now),
                    CardEntity(id = 2L * i + 2, deckId = d.id, word = "w${d.id}b", meaning = "m", createdAt = now, updatedAt = now))
            }
            e.db.cardDao().insertAll(cards)
            e.db.cardScheduleDao().insertAll(cards.mapIndexed { i, c ->
                if (i % 2 == 0) CardScheduleEntity(cardId = c.id, state = "NEW", dueAt = now)
                else CardScheduleEntity(cardId = c.id, state = "REVIEW", dueAt = now - 3_600_000, repetitions = 2, intervalDays = 3)
            })
        }
    }

    private fun <T> env(block: (HierarchyTestEnv, DeckReorganizer) -> T): T {
        val dir = File(ctx.noBackupFilesDir, "bench-reorganize-${UUID.randomUUID()}")
        try {
            return IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { e ->
                    seed(e)
                    val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
                    block(e, DeckReorganizer(e.operations, e.settings, ImportExportRepository(e.db, e.decks, e.cards, e.settings, store)))
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Every top-level deck selected with its sub-decks: 5,000 decks, 10,000 cards. */
    private fun everything(kind: ReorganizationKind, m: DeckTreeModel): ReorganizeUi {
        var ui = ReorganizeFlow.chooseKind(ReorganizeFlow.open(m.workspaceId, 0, null), kind, m)
        for (top in m.rows(emptySet())) {
            ui = ReorganizeFlow.toggle(ui, top.deckId, m)
            ui = ReorganizeFlow.setScope(ui, top.deckId, DeckScope.SUBTREE, m)
        }
        return ui
    }

    @Test
    fun selectionScreenPreviewAndMerge(): Unit = env { e, reorganizer ->
        keepScreenOn()
        val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
        val m = DeckTreeModel.build(stats, e.pair, emptySet())
        val selected = everything(ReorganizationKind.MERGE, m).copy(step = ReorganizeStep.SELECT, expanded = m.parentIds().toSet())

        // 1. The selection screen: its rows (every deck expanded, every deck selected) and its bar, then its frame.
        fun view(): DecksViewModel.ReorganizeView =
            DecksViewModel.ReorganizeView(selected, ReorganizeFlow.rows(selected, m, FontClass.NORMAL, null), ReorganizeFlow.summary(selected, m))
        val (stateCold, first) = timed { view() }
        assertEquals(5_000, first.rows.size)
        assertEquals(10_000, first.summary.cards)
        assertTrue(first.summary.canProceed)
        var shown by mutableStateOf<DecksViewModel.ReorganizeView?>(null)
        val none = ReorganizeActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {})
        compose.setContent {
            YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) { shown?.let { DeckReorganizeDialog(it, none) } }
        }
        compose.waitForIdle()
        // Step 1 (the operation), as the flow opens: its dialog window is then in place, as it is when Next is tapped.
        val operation = DecksViewModel.ReorganizeView(
            selected.copy(step = ReorganizeStep.OPERATION), emptyList(), ReorganizeFlow.summary(selected, m)
        )
        fun openWindow(): Double {
            compose.runOnIdle { shown = null }
            compose.waitForIdle()
            val t = System.nanoTime()
            compose.runOnIdle { shown = operation }
            compose.waitForIdle()
            compose.onNodeWithTag("reorganize-kind-merge").assertExists()
            return ms(System.nanoTime() - t)
        }
        /** Next from step 1: the selection step composed in the open dialog, from its state to an idle frame. */
        fun next(v: DecksViewModel.ReorganizeView): Double {
            compose.runOnIdle { shown = operation }
            compose.waitForIdle()
            val t = System.nanoTime()
            compose.runOnIdle { shown = v }
            compose.waitForIdle()
            compose.onNodeWithTag("reorganize-list").assertExists()
            return ms(System.nanoTime() - t)
        }
        val windowCold = openWindow()
        val frameCold = next(first)
        val warm = (1..5).map { val (s, v) = timed { view() }; s + next(v) }
        metric("the flow's dialog window opened (step 1), first run (context)", fmt(windowCold))
        metric("selection state (5,000 rows, every deck selected), first run", fmt(stateCold))
        metric("selection step composed after Next, first run", fmt(frameCold))
        metric("selection screen ready, first run (target ≤ 300 ms on API 26)", fmt(stateCold + frameCold))
        metric("selection screen ready, median of 5 (target ≤ 300 ms on API 26)", fmt(median(warm)))
        compose.runOnIdle { shown = null }
        compose.waitForIdle()

        // 2. The preview: planned as one snapshot from the stored rows and exclusions (a read transaction).
        val request = ReorganizeFlow.request(selected.copy(name = "Everything", deleteEmptied = true))
        val (previewCold, plan) = timed { runBlocking { reorganizer.preview(request) } }
        val preview = (plan as ReorganizationPlan.Ready).preview
        assertEquals(10_000, preview.movedCardIds.size)
        assertEquals(5_000, preview.deletedDecks.size)
        val previewWarm = median((1..5).map { timed { runBlocking { reorganizer.preview(request) } }.first })
        metric("preview, 5,000 selected decks and 10,000 cards, first run (target ≤ 300 ms)", fmt(previewCold))
        metric("preview, median of 5 (target ≤ 300 ms)", fmt(previewWarm))

        // 3. The merge: 10,000 cards into the new deck and the 5,000 emptied decks deleted, in one write transaction.
        val (mergeTime, result) = timed { runBlocking { reorganizer.reorganize(preview, recoveryBackup = false) } }
        val done = result.outcome as ReorganizationOutcome.Done
        assertEquals(10_000, runBlocking { e.db.cardDao().countInDeck(done.newDeckId) })
        assertEquals(1, e.allDecks().size)
        metric("merge of 10,000 cards, 5,000 emptied decks deleted (target ≤ 1 s)", fmt(mergeTime))
        metric("device conditions", DeviceConditions.describe())
        Unit
    }

    @Test
    fun groupWithAndWithoutItsRecoveryBackup() {
        fun group(backup: Boolean): Double = env { e, reorganizer ->
            val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
            val m = DeckTreeModel.build(stats, e.pair, emptySet())
            val request = ReorganizeFlow.request(everything(ReorganizationKind.GROUP, m).copy(name = "Library"))
            val preview = (runBlocking { reorganizer.preview(request) } as ReorganizationPlan.Ready).preview
            assertEquals(250, preview.movingDecks.size)
            val (t, result) = timed { runBlocking { reorganizer.reorganize(preview, recoveryBackup = backup) } }
            val done = result.outcome as ReorganizationOutcome.Done
            assertEquals(backup, done.recoveryBackup != null)
            assertEquals(250, e.allDecks().count { it.parentId == done.newDeckId })
            t
        }
        val plain = group(backup = false)
        val withBackup = group(backup = true)
        metric("group of 250 decks (5,000 decks and 10,000 cards move with them) (target ≤ 1 s)", fmt(plain))
        metric("group of 250 decks with its recovery backup (the backup included; context)", fmt(withBackup))
    }
}
