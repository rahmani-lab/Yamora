package com.rahmanilab.yamora.domain.transfer

import com.rahmanilab.yamora.domain.decks.DeckSiblingNames
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DepthAdvisory
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair

/*
 * B2.6 (M1): how an imported hierarchy lands in the current data — the one planner behind the full-backup merge (HD-18),
 * the selective import of a bundle and the import of a card file with deck paths.
 *
 * Pure Kotlin: no Room, no Android. The repository reads the source and the current data, asks the planner, shows the
 * plan as the preview, and executes exactly that plan inside the write transaction after planning again there and
 * comparing (the preview and the committed result agree, OD-9; a changed plan is refused as stale).
 *
 * Rules (owner, 2026-12-31, OD-9; HIERARCHICAL_DECKS_CONSULTATION.md §11.7):
 * * an imported hierarchy is never flattened: every deck keeps its parent, at any depth, empty and mixed decks included;
 * * a source workspace goes to the existing workspace of the same kind (mode, and languages or name), when exactly one
 *   exists; otherwise it **must be chosen** (a new workspace, or an existing one of the same mode): "ask for a target
 *   when there is no single match" (OD-9, approved 2026-12-31);
 * * a source deck lands at its path: into the existing deck of the same name under the same (mapped) parent, when
 *   exactly one exists and no other source deck claims it; as a new deck when none exists; and **must be chosen** when
 *   several exist or several source decks would meet in one existing deck. A deck below a new deck is always new;
 * * nothing here overwrites anything: the planner only decides where things go.
 */

/** A workspace, of the source or of the current data. [mode] is the stored `WorkspaceMode` name. */
data class TransferWorkspace(val id: Long, val mode: String, val sourceCode: String, val targetCode: String, val name: String)

/**
 * A deck of the source. [parentId] is as stored (it may be missing, self, in another workspace or in a loop: repaired
 * here exactly as a restore repairs, [HierarchyRepair]). With [matchAnywhere] (a legacy card file that names a deck but
 * not its path) a top-level source deck matches a same-named deck at any depth of the target workspace.
 */
data class TransferDeck(
    val id: Long,
    val parentId: Long?,
    val workspaceId: Long,
    val name: String,
    val matchAnywhere: Boolean = false,
    /** Orders siblings as the source shows them (newest first, as the Decks screen does). */
    val createdAt: Long = 0L
)

/** Where a source workspace goes: an existing workspace, or a new one. */
sealed interface WorkspaceTarget {
    data class Existing(val workspaceId: Long) : WorkspaceTarget
    data object New : WorkspaceTarget
}

/** The user's choice for an ambiguous (or any) source deck: into one existing deck, or a separate new deck. */
sealed interface DeckChoice {
    data class Into(val deckId: Long) : DeckChoice
    data object Separate : DeckChoice
}

/** The user's choices, by source id. Absent: the planner's default, if there is one. */
data class TransferChoices(
    val workspaces: Map<Long, WorkspaceTarget> = emptyMap(),
    val decks: Map<Long, DeckChoice> = emptyMap()
)

/** Where a new deck's parent is. */
sealed interface NewParent {
    /** The top level of the target workspace. */
    data object TopLevel : NewParent
    /** An existing deck of the target workspace. */
    data class ExistingDeck(val deckId: Long) : NewParent
    /** A deck this import creates (by its source id). */
    data class CreatedDeck(val sourceDeckId: Long) : NewParent
}

/** What happens to one source workspace. */
data class WorkspacePlan(
    /** The source workspace id (as the decks name it). */
    val sourceWorkspaceId: Long,
    /** The source workspace, or null when the source does not describe it (a legacy backup, a card file, a bundle). */
    val source: TransferWorkspace?,
    /**
     * Existing workspaces it may go into: of the same kind (mode, and languages or name) when there are any, otherwise
     * every workspace of the same mode. Ascending ids.
     */
    val candidates: List<Long>,
    /** Where it goes; null while it must be chosen. */
    val target: WorkspaceTarget?,
    val reason: WorkspaceReason
)

enum class WorkspaceReason {
    /** Exactly one existing workspace of the same kind. */
    MATCHED,
    /** No existing workspace of the same kind: the user chooses a new one or an existing one of the same mode. */
    NO_MATCH,
    /** The source does not describe its workspace: the destination's default (the active workspace). */
    DEFAULT_WORKSPACE,
    /** The user chose. */
    CHOSEN,
    /** Several of the same kind: the user must choose. */
    AMBIGUOUS,
    /** The user's choice is not a valid destination (another kind, or gone): it must be chosen again. */
    INVALID_CHOICE
}

/** What happens to one source deck. */
data class DeckPlan(
    val sourceDeckId: Long,
    /** Its parent in the source after the repair, or null at the top level. */
    val sourceParentId: Long?,
    val sourceWorkspaceId: Long,
    val name: String,
    val action: DeckAction
)

sealed interface DeckAction {
    /** A new deck under [parent]. [chosen]: the user chose a separate deck although a same-named one exists. */
    data class Create(val parent: NewParent, val chosen: Boolean = false) : DeckAction
    /** Into an existing deck. [chosen]: by the user's choice rather than by a unique match. */
    data class MergeInto(val deckId: Long, val chosen: Boolean) : DeckAction
    /** Must be chosen: [candidates] are the existing decks it could go into (or a separate new deck). */
    data class Ambiguous(val candidates: List<Long>, val parent: NewParent) : DeckAction
    /** Waits for a choice further up (its workspace or an ancestor deck). */
    data object Blocked : DeckAction
}

/** The whole plan. Equal plans mean the same import (the preview and the commit compare them). */
data class TransferPlan(
    val workspaces: List<WorkspacePlan>,
    /** In the source's pre-order: every parent before its children. */
    val decks: List<DeckPlan>,
    /** Source links repaired before planning ([HierarchyRepair]), as a count. */
    val repairedLinks: Int,
    /** The deepest level a created or merged deck will be at (1 = top level), or 0 when there is none. */
    val deepestLevel: Int
) {
    /** True when every workspace and deck has a destination: the import can run. */
    val isResolved: Boolean
        get() = workspaces.all { it.target != null } && decks.none { it.action is DeckAction.Ambiguous || it.action is DeckAction.Blocked }

    /** The choices still to make. */
    val pendingWorkspaces: List<WorkspacePlan> get() = workspaces.filter { it.target == null }
    val pendingDecks: List<DeckPlan> get() = decks.filter { it.action is DeckAction.Ambiguous }

    val decksCreated: Int get() = decks.count { it.action is DeckAction.Create }
    val decksMerged: Int get() = decks.count { it.action is DeckAction.MergeInto }
    val workspacesCreated: Int get() = workspaces.count { it.target == WorkspaceTarget.New }

    /** Beyond the soft level limit ([DepthAdvisory.SOFT_LEVEL_LIMIT]) after the import: advisory only. */
    val beyondSoftLevelLimit: Boolean get() = deepestLevel > DepthAdvisory.SOFT_LEVEL_LIMIT

    private val byId: Map<Long, DeckPlan> by lazy { decks.associateBy { it.sourceDeckId } }

    fun deck(sourceDeckId: Long): DeckPlan? = byId[sourceDeckId]

    /** The source path of names to [sourceDeckId], top level first (computed on demand: it is long in deep sources). */
    fun sourcePathOf(sourceDeckId: Long): List<String> {
        val names = ArrayList<String>()
        var at = byId[sourceDeckId]
        while (at != null) {
            names += at.name
            at = at.sourceParentId?.let { byId[it] }
        }
        return names.asReversed()
    }
}

/** The current data the plan is made against. */
class TransferDestination(
    val workspaces: List<TransferWorkspace>,
    /** Every current deck (all workspaces). The database keeps them well-formed (v10). */
    val decks: List<DeckRecord>,
    /** Where content without a described workspace goes (the active workspace). */
    val defaultWorkspaceId: Long
)

object HierarchicalImportPlanner {

    /** The workspace modes, as stored. */
    private const val GENERAL = "GENERAL"

    /** The key two deck names match by: the same one the sibling-name check uses (B2.5, decision 1.7). */
    fun nameKey(name: String): String = DeckSiblingNames.key(name)

    /**
     * Plans [sourceWorkspaces] and [sourceDecks] against [destination] with [choices]. [alsoWorkspaces] are source
     * workspaces that hold no deck but other content (reading books): they are planned too. Iterative at any depth
     * (HD-14) and cycle-safe; never emits a deck as its own parent (HD-15).
     */
    fun plan(
        sourceWorkspaces: List<TransferWorkspace>,
        sourceDecks: List<TransferDeck>,
        destination: TransferDestination,
        choices: TransferChoices = TransferChoices(),
        alsoWorkspaces: Collection<Long> = emptyList()
    ): TransferPlan {
        // ---- The source hierarchy, repaired as a restore repairs it: missing, self, cross-workspace or looping parents
        //      become top level. Its pre-order lists every parent before its children.
        val repair = HierarchyRepair.plan(sourceDecks.map { DeckRecord(it.id, it.parentId, it.workspaceId, it.name, it.createdAt) })
        val source = repair.forest
        val sourceById = sourceDecks.associateBy { it.id }
        val describedWorkspaces = sourceWorkspaces.associateBy { it.id }

        // ---- The destination.
        val target = DeckForest.build(destination.decks)
        val targetWorkspaces = destination.workspaces.associateBy { it.id }
        // (workspace, parent or null, name key) -> existing decks, and (workspace, name key) -> existing decks anywhere.
        val children = HashMap<Triple<Long, Long?, String>, MutableList<Long>>()
        val anywhere = HashMap<Pair<Long, String>, MutableList<Long>>()
        // Ascending ids: a stable order for the candidates of a question (and so for equal plans).
        for (id in target.preOrder().sorted()) {
            val record = target.record(id) ?: continue
            val key = nameKey(record.name)
            children.getOrPut(Triple(record.workspaceId, target.parentOf(id), key)) { ArrayList() } += id
            anywhere.getOrPut(record.workspaceId to key) { ArrayList() } += id
        }

        // ---- Workspaces: every source workspace a deck belongs to, in the order the decks first name them.
        val workspaceOrder = LinkedHashSet<Long>()
        for (id in source.preOrder()) source.record(id)?.let { workspaceOrder += it.workspaceId }
        workspaceOrder += alsoWorkspaces
        val workspacePlans = workspaceOrder.map { wsId -> planWorkspace(wsId, describedWorkspaces[wsId], destination, targetWorkspaces, choices) }
        val workspacePlanById = workspacePlans.associateBy { it.sourceWorkspaceId }

        // ---- Decks, parents first. First pass: each deck's natural destination; second: claims on one existing deck.
        data class Draft(val id: Long, val workspaceId: Long, val parent: NewParent?, val candidates: List<Long>?)

        val outcome = HashMap<Long, DeckAction>(source.size * 2)
        val drafts = ArrayList<Draft>(source.size)
        val order = source.preOrder()
        // First pass: the parent's outcome decides the child's place.
        for (id in order) {
            val record = source.record(id) ?: continue
            val ws = workspacePlanById.getValue(record.workspaceId)
            val wsTarget = ws.target
            val sourceParent = source.parentOf(id)
            val parent: NewParent? = when {
                wsTarget == null -> null // the workspace waits for a choice
                sourceParent == null -> NewParent.TopLevel
                else -> when (val p = outcome[sourceParent]) {
                    is DeckAction.Create -> NewParent.CreatedDeck(sourceParent)
                    is DeckAction.MergeInto -> NewParent.ExistingDeck(p.deckId)
                    else -> null // ambiguous or blocked above
                }
            }
            if (parent == null) {
                outcome[id] = DeckAction.Blocked
                drafts += Draft(id, record.workspaceId, null, null)
                continue
            }
            // Below a new deck, or in a new workspace, nothing exists to match: a new deck.
            val candidates: List<Long> = when {
                wsTarget == WorkspaceTarget.New || parent is NewParent.CreatedDeck -> emptyList()
                else -> {
                    val wsId = (wsTarget as WorkspaceTarget.Existing).workspaceId
                    val key = nameKey(record.name)
                    val matchAnywhere = sourceById[id]?.matchAnywhere == true && parent == NewParent.TopLevel
                    if (matchAnywhere) anywhere[wsId to key].orEmpty()
                    else children[Triple(wsId, (parent as? NewParent.ExistingDeck)?.deckId, key)].orEmpty()
                }
            }
            drafts += Draft(id, record.workspaceId, parent, candidates)
            outcome[id] = decide(id, parent, candidates, choices, claimed = false)
        }
        // Second pass: two source decks meeting in one existing deck by default is an unintended merge — ask instead.
        // (A deck whose outcome changes here had no new children planned under it yet only if it was a MergeInto by
        // default; its children were planned against that existing deck, so they are re-planned below.)
        val defaultClaims = HashMap<Long, Int>()
        for (d in drafts) {
            val a = outcome[d.id]
            if (a is DeckAction.MergeInto && !a.chosen) defaultClaims.merge(a.deckId, 1, Int::plus)
        }
        val contested = defaultClaims.filterValues { it > 1 }.keys
        if (contested.isNotEmpty()) {
            // Re-plan from the first contested deck on, in pre-order, with the contested defaults turned into questions.
            for (d in drafts) {
                val record = source.record(d.id) ?: continue
                val ws = workspacePlanById.getValue(record.workspaceId)
                val sourceParent = source.parentOf(d.id)
                val parent: NewParent? = when {
                    ws.target == null -> null
                    sourceParent == null -> NewParent.TopLevel
                    else -> when (val p = outcome[sourceParent]) {
                        is DeckAction.Create -> NewParent.CreatedDeck(sourceParent)
                        is DeckAction.MergeInto -> NewParent.ExistingDeck(p.deckId)
                        else -> null
                    }
                }
                if (parent == null) {
                    outcome[d.id] = DeckAction.Blocked
                    continue
                }
                val candidates = if (parent is NewParent.CreatedDeck || ws.target == WorkspaceTarget.New) emptyList()
                else if (parent == d.parent) d.candidates.orEmpty()
                else {
                    val wsId = (ws.target as WorkspaceTarget.Existing).workspaceId
                    children[Triple(wsId, (parent as? NewParent.ExistingDeck)?.deckId, nameKey(record.name))].orEmpty()
                }
                val claimed = candidates.size == 1 && candidates[0] in contested
                outcome[d.id] = decide(d.id, parent, candidates, choices, claimed)
            }
        }

        // ---- The result, in pre-order, with the deepest level any created or merged deck reaches.
        val createdLevel = HashMap<Long, Int>()
        var deepest = 0
        val deckPlans = order.mapNotNull { id ->
            val record = source.record(id) ?: return@mapNotNull null
            val action = outcome.getValue(id)
            val level = when (action) {
                is DeckAction.MergeInto -> (target.depthOf(action.deckId) ?: 0) + 1
                is DeckAction.Create -> when (val p = action.parent) {
                    NewParent.TopLevel -> 1
                    is NewParent.ExistingDeck -> (target.depthOf(p.deckId) ?: 0) + 2
                    is NewParent.CreatedDeck -> (createdLevel[p.sourceDeckId] ?: 1) + 1
                }
                else -> 0
            }
            if (action is DeckAction.Create) createdLevel[id] = level
            if (level > deepest) deepest = level
            DeckPlan(id, source.parentOf(id), record.workspaceId, record.name, action)
        }
        return TransferPlan(workspacePlans, deckPlans, repair.changes.size, deepest)
    }

    private fun decide(id: Long, parent: NewParent, candidates: List<Long>, choices: TransferChoices, claimed: Boolean): DeckAction {
        when (val choice = choices.decks[id]) {
            is DeckChoice.Into -> if (choice.deckId in candidates) return DeckAction.MergeInto(choice.deckId, chosen = true)
            DeckChoice.Separate -> return DeckAction.Create(parent, chosen = candidates.isNotEmpty())
            null -> Unit
        }
        return when {
            candidates.isEmpty() -> DeckAction.Create(parent)
            candidates.size == 1 && !claimed -> DeckAction.MergeInto(candidates[0], chosen = false)
            else -> DeckAction.Ambiguous(candidates, parent)
        }
    }

    private fun planWorkspace(
        sourceWorkspaceId: Long,
        described: TransferWorkspace?,
        destination: TransferDestination,
        targetWorkspaces: Map<Long, TransferWorkspace>,
        choices: TransferChoices
    ): WorkspacePlan {
        val sameKind = described?.let { sameKind(it, destination.workspaces) }.orEmpty()
        val candidates = if (described == null || sameKind.isNotEmpty()) sameKind
        else destination.workspaces.filter { it.mode == described.mode }.map { it.id }.sorted()
        val choice = choices.workspaces[sourceWorkspaceId]
        if (choice != null) {
            val valid = when (choice) {
                WorkspaceTarget.New -> described != null
                is WorkspaceTarget.Existing -> targetWorkspaces[choice.workspaceId]?.let { described == null || it.mode == described.mode } == true
            }
            return if (valid) WorkspacePlan(sourceWorkspaceId, described, candidates, choice, WorkspaceReason.CHOSEN)
            else WorkspacePlan(sourceWorkspaceId, described, candidates, null, WorkspaceReason.INVALID_CHOICE)
        }
        // Content the source describes no workspace for goes to the active workspace, as it always has — even when that
        // workspace has no row of its own (data from before workspaces had one): the decks carry its id either way.
        if (described == null) {
            return WorkspacePlan(sourceWorkspaceId, null, emptyList(), WorkspaceTarget.Existing(destination.defaultWorkspaceId), WorkspaceReason.DEFAULT_WORKSPACE)
        }
        return when (sameKind.size) {
            0 -> WorkspacePlan(sourceWorkspaceId, described, candidates, null, WorkspaceReason.NO_MATCH)
            1 -> WorkspacePlan(sourceWorkspaceId, described, candidates, WorkspaceTarget.Existing(sameKind[0]), WorkspaceReason.MATCHED)
            else -> WorkspacePlan(sourceWorkspaceId, described, candidates, null, WorkspaceReason.AMBIGUOUS)
        }
    }

    /**
     * Existing workspaces of the same kind as [source]: the same mode, and the same languages (Language Learning) or the
     * same name (General Learning). For Language Learning, a same-named one is preferred when the source has a name.
     */
    fun sameKind(source: TransferWorkspace, existing: List<TransferWorkspace>): List<Long> {
        val sameMode = existing.filter { it.mode == source.mode }.sortedBy { it.id }
        if (source.mode == GENERAL) return sameMode.filter { nameKey(it.name) == nameKey(source.name) }.map { it.id }
        val sameLanguages = sameMode.filter { it.sourceCode == source.sourceCode && it.targetCode == source.targetCode }
        if (sameLanguages.size <= 1 || source.name.isBlank()) return sameLanguages.map { it.id }
        val sameName = sameLanguages.filter { nameKey(it.name) == nameKey(source.name) }
        return (if (sameName.size == 1) sameName else sameLanguages).map { it.id }
    }
}

// ------------------------------------------------------------------------------------------------ cards

/**
 * A card of the source: its source deck and its duplicate key ([CardKey.of]: the same word and part of speech,
 * whatever their case or spacing, are one card in a deck).
 */
data class TransferCard(val id: Long, val deckId: Long, val key: String)

/** Where a deck reference points: an existing deck, or one this import creates (by its source id). */
sealed interface DeckRef {
    data class Existing(val deckId: Long) : DeckRef
    data class Created(val sourceDeckId: Long) : DeckRef
}

sealed interface CardFate {
    /** Added to [deck], with its schedule, review history, tags and links. */
    data class Add(val deck: DeckRef) : CardFate
    /** Already in its deck: the existing card ([existingCardId]) is kept as it is, never overwritten. */
    data class AlreadyThere(val existingCardId: Long) : CardFate
    /** The same card appears earlier in the source and goes to the same deck: added once ([firstSourceCardId]). */
    data class RepeatedInSource(val firstSourceCardId: Long) : CardFate
    /** A blank word: not a card. */
    data object Blank : CardFate
}

/** The cards' part of the plan. Equal for an equal import. */
data class CardPlan(val fates: Map<Long, CardFate>) {
    val added: Int get() = fates.values.count { it is CardFate.Add }
    val alreadyThere: Int get() = fates.values.count { it is CardFate.AlreadyThere }
    val repeatedInSource: Int get() = fates.values.count { it is CardFate.RepeatedInSource }
    val blank: Int get() = fates.values.count { it == CardFate.Blank }
}

/** The duplicate key: the word and the part of speech, trimmed, spaces collapsed, lower-cased (any script). */
object CardKey {
    fun of(word: String, partOfSpeech: String): String = norm(word) + '\u0000' + norm(partOfSpeech)
    fun isBlank(word: String): Boolean = word.isBlank()
    private val spaces = Regex("\\s+")
    private fun norm(s: String): String = s.trim().lowercase().replace(spaces, " ")
}

object CardPlanner {

    /**
     * Each card's fate under a resolved [plan]. [existingKeys] gives, for an existing deck the plan merges into, its
     * cards' keys with their ids (only those decks are asked). Cards of a deck the plan does not place are not listed.
     */
    fun classify(plan: TransferPlan, cards: List<TransferCard>, blank: (Long) -> Boolean, existingKeys: (Long) -> Map<String, Long>): CardPlan {
        require(plan.isResolved) { "the plan still has choices to make" }
        val placed = HashMap<Long, DeckRef>(plan.decks.size * 2)
        for (d in plan.decks) when (val a = d.action) {
            is DeckAction.MergeInto -> placed[d.sourceDeckId] = DeckRef.Existing(a.deckId)
            is DeckAction.Create -> placed[d.sourceDeckId] = DeckRef.Created(d.sourceDeckId)
            else -> Unit
        }
        val existing = HashMap<Long, Map<String, Long>>()
        val seen = HashMap<Pair<DeckRef, String>, Long>()
        val fates = LinkedHashMap<Long, CardFate>(cards.size * 2)
        for (card in cards) {
            val ref = placed[card.deckId] ?: continue
            if (blank(card.id)) {
                fates[card.id] = CardFate.Blank
                continue
            }
            if (ref is DeckRef.Existing) {
                val there = existing.getOrPut(ref.deckId) { existingKeys(ref.deckId) }[card.key]
                if (there != null) {
                    fates[card.id] = CardFate.AlreadyThere(there)
                    continue
                }
            }
            val first = seen.putIfAbsent(ref to card.key, card.id)
            fates[card.id] = if (first != null) CardFate.RepeatedInSource(first) else CardFate.Add(ref)
        }
        return CardPlan(fates)
    }
}
