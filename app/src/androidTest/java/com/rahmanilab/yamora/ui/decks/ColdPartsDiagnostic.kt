package com.rahmanilab.yamora.ui.decks

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.AwakeDeviceRule
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.ThreadCpu
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** DIAGNOSTIC ONLY (verify/b2.4e-cold-profile, never merged): the cold first composition of parts of the focused view. */
@RunWith(AndroidJUnit4::class)
class ColdPartsDiagnostic {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:org.junit.Rule
    val rules: RuleChain = RuleChain.outerRule(AwakeDeviceRule()).around(compose)

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Test
    fun coldPart(): Unit = IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s ->
        HierarchyTestEnv(s.repository).use { e ->
            val part = InstrumentationRegistry.getArguments().getString("part") ?: "full"
            val now = System.currentTimeMillis()
            runBlocking {
                val decks = ArrayList<DeckEntity>()
                var id = 1L
                repeat(250) { t ->
                    val top = id++
                    decks += DeckEntity(id = top, name = "Book $t", createdAt = now - top, languagePairId = e.pair)
                    repeat(19) { k -> decks += DeckEntity(id = id, name = "Unit $t.$k", createdAt = now - id, languagePairId = e.pair, parentId = top); id++ }
                }
                e.db.deckDao().insertAll(decks)
                val cards = decks.flatMapIndexed { i, d ->
                    listOf(com.rahmanilab.yamora.data.local.entity.CardEntity(id = 2L * i + 1, deckId = d.id, word = "w${d.id}a", meaning = "m", createdAt = now, updatedAt = now),
                        com.rahmanilab.yamora.data.local.entity.CardEntity(id = 2L * i + 2, deckId = d.id, word = "w${d.id}b", meaning = "m", createdAt = now, updatedAt = now))
                }
                e.db.cardDao().insertAll(cards)
                e.db.cardScheduleDao().insertAll(cards.mapIndexed { i, c ->
                    if (i % 2 == 0) com.rahmanilab.yamora.data.local.entity.CardScheduleEntity(cardId = c.id, state = "NEW", dueAt = now)
                    else com.rahmanilab.yamora.data.local.entity.CardScheduleEntity(cardId = c.id, state = "REVIEW", dueAt = now - 3_600_000, repetitions = 2, intervalDays = 3)
                })
            }
            val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
            val book = stats.first { it.name == "Book 0" }.id
            val m = DeckTreeModel.build(stats, e.pair, emptySet())
            val ready = decksReadyState(m, 0, emptySet(), FontClass.NORMAL, "Persian → English", com.rahmanilab.yamora.domain.model.WorkspaceMode.LANGUAGE, TodayReview(5_000, 20), 20, 20, focusDeckId = book)
            val actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {})
            var show by mutableStateOf(false)
            compose.setContent {
                YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                    if (part == "full") {
                        DeckFocusContent(state = if (show) ready else DecksUiState.Loading, actions = actions, onUp = {}, onBackToList = {}, onExpandAll = {}, onCollapseAll = {})
                    } else Scaffold(topBar = { TopAppBar(title = { Text("") }) }) { pad ->
                        if (!show) Box(Modifier.padding(pad))
                        else Box(Modifier.padding(pad).fillMaxSize().testTag("focus-header")) {
                            LazyColumn {
                                items(ready.rows, key = { it.deckId }) { row ->
                                    when (part) {
                                        "rows" -> DeckRow(row, topLevelDeck = false, compactStudy = false, large = false, studyEnabled = true, actions = actions, canAddSubDeck = false)
                                        "skeleton" -> Column(Modifier.padding(12.dp)) {
                                            Text(row.name, style = MaterialTheme.typography.titleSmall)
                                            Text(deckMeta(row), style = MaterialTheme.typography.bodyMedium)
                                            ProgressBar(fraction = row.subtree.learnedFraction, height = 3.dp)
                                        }
                                        "buttons" -> Row { StudyButton(row, labelled = false, enabled = true, onClick = {}); DeckMoreMenu(row, false, actions) }
                                        "flow" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Text(row.name); Text("2") }
                                        "texts" -> Column(Modifier.padding(12.dp)) { Text(row.name); Text(row.name) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            compose.waitForIdle()
            val cpu = ThreadCpu.ofThisProcess()
            cpu.start()
            val t = System.nanoTime()
            compose.runOnIdle { show = true }
            compose.waitForIdle()
            compose.onNodeWithTag("focus-header").assertExists()
            val ms = (System.nanoTime() - t) / 1e6
            Log.i("YamoraTestMetrics", "DIAGNOSTIC part=$part cold frame %.1f ms; ${cpu.summary()}".format(ms))
            Unit
        }
    }
}
