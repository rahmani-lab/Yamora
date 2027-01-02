package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.repository.DeckReorganizationPlanner
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeActions
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeFlow
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.tree.FontClass

/** M2: the Merge or Group flow's states built from the fixed [DecksSamples], for screenshots and UI tests. */
object ReorganizeSamples {

    val noActions = ReorganizeActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {})

    /**
     * The flow of [c] at [step], with the decks named in [pick] selected ([subtree]: with their sub-decks, else the scope
     * that applies, none for a mixed deck in Merge mode), every deck expanded. At the preview, the preview comes from the
     * real planner over the sample's decks, with one card id per card.
     */
    fun view(
        c: DecksSamples.Collection, font: FontClass, step: ReorganizeStep, kind: ReorganizationKind,
        pick: List<String> = emptyList(), subtree: List<String> = emptyList()
    ): DecksViewModel.ReorganizeView {
        val m = c.model
        var ui = ReorganizeFlow.chooseKind(ReorganizeFlow.open(DecksSamples.WS, 0, null), kind, m)
        for (name in pick) ui = ReorganizeFlow.toggle(ui, c.id(name), m)
        for (name in subtree) ui = ReorganizeFlow.setScope(ui, c.id(name), DeckScope.SUBTREE, m)
        ui = ui.copy(step = step, expanded = m.parentIds().toSet())
        if (step >= ReorganizeStep.FORM) {
            ui = ui.copy(
                name = if (kind == ReorganizationKind.MERGE) "Vocabulary (all)" else "Languages",
                deleteEmptied = if (kind == ReorganizationKind.MERGE) true else null
            )
        }
        if (step == ReorganizeStep.PREVIEW) {
            val forest = m.forest()
            val records = forest.preOrder(DecksSamples.WS).map { forest.record(it)!! }
            var next = 1L
            val cards = records.associate { r -> r.id to List(m.header(r.id)!!.direct.total) { next++ } }
            val plan = DeckReorganizationPlanner.plan(records, cards, emptySet(), ReorganizeFlow.request(ui), 0)
            ui = ui.copy(preview = (plan as ReorganizationPlan.Ready).preview)
        }
        return DecksViewModel.ReorganizeView(ui, ReorganizeFlow.rows(ui, m, font, null), ReorganizeFlow.summary(ui, m))
    }
}
