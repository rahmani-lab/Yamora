package com.rahmanilab.yamora.domain.transfer

import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DepthAdvisory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The hierarchical import planner (B2.6, M1)**, pure: where an imported hierarchy lands (HD-18, OD-9). A hierarchy is
 * never flattened; a unique match is used, none creates, and more than one is a question; a deck below a new deck is
 * new; two source decks never meet in one existing deck by default; malformed sources are repaired, at any depth
 * (HD-14), with no deck its own parent (HD-15).
 */
class HierarchicalImportPlannerTest {

    private fun lang(id: Long, from: String = "en", to: String = "es", name: String = "") = TransferWorkspace(id, "LANGUAGE", from, to, name)
    private fun general(id: Long, name: String) = TransferWorkspace(id, "GENERAL", "en", "en", name)
    private fun src(id: Long, name: String, parent: Long? = null, ws: Long = 10, anywhere: Boolean = false) = TransferDeck(id, parent, ws, name, anywhere)
    private fun dst(id: Long, name: String, parent: Long? = null, ws: Long = 1) = DeckRecord(id, parent, ws, name, id)
    private fun destination(decks: List<DeckRecord> = emptyList(), workspaces: List<TransferWorkspace> = listOf(lang(1)), default: Long = 1) =
        TransferDestination(workspaces, decks, default)

    private fun TransferPlan.action(id: Long): DeckAction = deck(id)!!.action

    /** A backup's Spanish workspace: Book › (Unit 1 › Verbs, Unit 2 (empty)), and Notes (cards and a child). */
    private val spanish = listOf(
        src(100, "Book"), src(101, "Unit 1", 100), src(102, "Verbs", 101), src(103, "Unit 2", 100),
        src(110, "Notes"), src(111, "Idioms", 110)
    )

    @Test
    fun hd18_aNestedHierarchyIsRecreatedAtEveryDepthWithEmptyAndMixedDecks() {
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination())
        assertTrue(plan.isResolved)
        assertEquals(WorkspaceTarget.Existing(1), plan.workspaces.single().target)
        assertEquals(WorkspaceReason.MATCHED, plan.workspaces.single().reason)
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(100))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(100)), plan.action(101))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(101)), plan.action(102))
        assertEquals("an empty deck is kept", DeckAction.Create(NewParent.CreatedDeck(100)), plan.action(103))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(110)), plan.action(111))
        assertEquals(6, plan.decksCreated)
        assertEquals(listOf("Book", "Unit 1", "Verbs"), plan.sourcePathOf(102))
        assertEquals(3, plan.deepestLevel)
        val position = plan.decks.withIndex().associate { (i, d) -> d.sourceDeckId to i }
        for (d in plan.decks) d.sourceParentId?.let { assertTrue("parents first", position.getValue(it) < position.getValue(d.sourceDeckId)) }
    }

    @Test
    fun aDeckAtTheSamePathIsMergedIntoAndItsChildrenAreMatchedBelowIt() {
        val current = listOf(dst(1, "book"), dst(2, "UNIT 1", 1), dst(3, "Other", 1))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current))
        assertEquals(DeckAction.MergeInto(1, chosen = false), plan.action(100))
        assertEquals(DeckAction.MergeInto(2, chosen = false), plan.action(101))
        assertEquals("below a merged deck, a missing one is created there", DeckAction.Create(NewParent.ExistingDeck(2)), plan.action(102))
        assertEquals(DeckAction.Create(NewParent.ExistingDeck(1)), plan.action(103))
        assertEquals(2, plan.decksMerged)
        assertEquals(4, plan.decksCreated)
        assertEquals(3, plan.deepestLevel)
    }

    @Test
    fun aSameNamedDeckElsewhereIsNotAMatch() {
        // "Verbs" exists, but under another parent: the path decides, not the name.
        val current = listOf(dst(1, "Book"), dst(5, "Grammar"), dst(6, "Verbs", 5))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current))
        assertEquals(DeckAction.MergeInto(1, chosen = false), plan.action(100))
        assertEquals(DeckAction.Create(NewParent.ExistingDeck(1)), plan.action(101))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(101)), plan.action(102))
    }

    @Test
    fun twoExistingSameNamedSiblingsMakeAQuestionAndTheSubtreeWaits() {
        val current = listOf(dst(1, "Book"), dst(2, "Book"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current))
        assertFalse(plan.isResolved)
        assertEquals(DeckAction.Ambiguous(listOf(1, 2), NewParent.TopLevel), plan.action(100))
        assertEquals(DeckAction.Blocked, plan.action(101))
        assertEquals(DeckAction.Blocked, plan.action(102))
        assertEquals(listOf(100L), plan.pendingDecks.map { it.sourceDeckId })

        val into = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current), TransferChoices(decks = mapOf(100L to DeckChoice.Into(2))))
        assertTrue(into.isResolved)
        assertEquals(DeckAction.MergeInto(2, chosen = true), into.action(100))
        assertEquals(DeckAction.Create(NewParent.ExistingDeck(2)), into.action(101))

        val separate = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current), TransferChoices(decks = mapOf(100L to DeckChoice.Separate)))
        assertTrue(separate.isResolved)
        assertEquals(DeckAction.Create(NewParent.TopLevel, chosen = true), separate.action(100))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(100)), separate.action(101))
    }

    @Test
    fun aChoiceOfADeckThatIsNotACandidateIsNotUsed() {
        val current = listOf(dst(1, "Book"), dst(2, "Book"), dst(3, "Elsewhere"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current), TransferChoices(decks = mapOf(100L to DeckChoice.Into(3))))
        assertTrue(plan.action(100) is DeckAction.Ambiguous)
    }

    @Test
    fun twoSourceDecksNeverMeetInOneExistingDeckByDefault() {
        val decks = listOf(src(1, "Verbs"), src(2, "verbs"), src(3, "Child", 2))
        val current = listOf(dst(50, "Verbs"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks, destination(current))
        assertEquals(DeckAction.Ambiguous(listOf(50), NewParent.TopLevel), plan.action(1))
        assertEquals(DeckAction.Ambiguous(listOf(50), NewParent.TopLevel), plan.action(2))
        assertEquals(DeckAction.Blocked, plan.action(3))

        val chosen = HierarchicalImportPlanner.plan(
            listOf(lang(10)), decks, destination(current),
            TransferChoices(decks = mapOf(1L to DeckChoice.Into(50), 2L to DeckChoice.Separate))
        )
        assertTrue(chosen.isResolved)
        assertEquals(DeckAction.MergeInto(50, chosen = true), chosen.action(1))
        assertEquals(DeckAction.Create(NewParent.TopLevel, chosen = true), chosen.action(2))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(2)), chosen.action(3))
    }

    @Test
    fun identicalSourceSiblingsWithNothingToMatchAreBothCreated() {
        val decks = listOf(src(1, "Unit"), src(2, "Unit"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks, destination())
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(1))
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(2))
    }

    // ---------------------------------------------------------------- workspaces

    @Test
    fun aWorkspaceWithoutAMatchMustBeChosenAndANewOneHoldsEverythingAsNew() {
        val workspaces = listOf(lang(1), general(2, "Biology"), lang(3, "fa", "en"))
        val open = HierarchicalImportPlanner.plan(listOf(lang(10, "en", "de")), spanish, destination(listOf(dst(1, "Book")), workspaces))
        val ws = open.workspaces.single()
        assertEquals(WorkspaceReason.NO_MATCH, ws.reason)
        assertEquals(null, ws.target)
        assertEquals("every workspace of the same mode is offered", listOf(1L, 3L), ws.candidates)
        assertFalse(open.isResolved)
        assertTrue(open.decks.all { it.action == DeckAction.Blocked })

        val plan = HierarchicalImportPlanner.plan(
            listOf(lang(10, "en", "de")), spanish, destination(listOf(dst(1, "Book")), workspaces), TransferChoices(mapOf(10L to WorkspaceTarget.New))
        )
        assertEquals(WorkspaceTarget.New, plan.workspaces.single().target)
        assertEquals("nothing to match in a new workspace", DeckAction.Create(NewParent.TopLevel), plan.action(100))
        assertEquals(1, plan.workspacesCreated)

        val into = HierarchicalImportPlanner.plan(
            listOf(lang(10, "en", "de")), spanish, destination(listOf(dst(1, "Book")), workspaces), TransferChoices(mapOf(10L to WorkspaceTarget.Existing(1)))
        )
        assertEquals("chosen: matched like any other", DeckAction.MergeInto(1, chosen = false), into.action(100))
    }

    @Test
    fun severalWorkspacesOfTheSameKindMustBeChosen() {
        val workspaces = listOf(lang(1, name = ""), lang(2, name = "Travel"), lang(3, "en", "de"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(workspaces = workspaces))
        val ws = plan.workspaces.single()
        assertEquals(WorkspaceReason.AMBIGUOUS, ws.reason)
        assertEquals(listOf(1L, 2L), ws.candidates)
        assertEquals(null, ws.target)
        assertTrue(plan.decks.all { it.action == DeckAction.Blocked })

        val chosen = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(workspaces = workspaces), TransferChoices(mapOf(10L to WorkspaceTarget.Existing(2))))
        assertEquals(WorkspaceTarget.Existing(2), chosen.workspaces.single().target)
        assertTrue(chosen.isResolved)
    }

    @Test
    fun aNamedLanguageWorkspacePrefersTheSameNamedOne() {
        val workspaces = listOf(lang(1, name = ""), lang(2, name = "Travel"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10, name = "travel")), spanish, destination(workspaces = workspaces))
        assertEquals(WorkspaceTarget.Existing(2), plan.workspaces.single().target)
    }

    @Test
    fun generalWorkspacesMatchByName() {
        val workspaces = listOf(general(1, "Biology"), general(2, "History"), lang(3))
        val plan = HierarchicalImportPlanner.plan(listOf(general(10, "history")), spanish, destination(workspaces = workspaces))
        assertEquals(WorkspaceTarget.Existing(2), plan.workspaces.single().target)
    }

    @Test
    fun aChoiceOfAnotherKindOfWorkspaceIsRefused() {
        val workspaces = listOf(general(1, "Biology"), lang(2))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(workspaces = workspaces), TransferChoices(mapOf(10L to WorkspaceTarget.Existing(1))))
        assertEquals(WorkspaceReason.INVALID_CHOICE, plan.workspaces.single().reason)
        assertFalse(plan.isResolved)
    }

    @Test
    fun undescribedWorkspacesGoToTheDefaultWorkspace() {
        // A legacy backup without workspaces, a card file or a bundle: the active workspace.
        val plan = HierarchicalImportPlanner.plan(emptyList(), spanish, destination(workspaces = listOf(lang(1), lang(2, "en", "de")), default = 2))
        assertEquals(WorkspaceTarget.Existing(2), plan.workspaces.single().target)
        assertEquals(WorkspaceReason.DEFAULT_WORKSPACE, plan.workspaces.single().reason)
    }

    @Test
    fun severalSourceWorkspacesArePlannedEachOnItsOwn() {
        val decks = spanish + listOf(src(200, "Biology basics", ws = 20))
        val workspaces = listOf(lang(1), general(2, "Science"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10), general(20, "Science")), decks, destination(listOf(dst(9, "Biology basics", ws = 2)), workspaces))
        assertEquals(listOf(WorkspaceTarget.Existing(1), WorkspaceTarget.Existing(2)), plan.workspaces.map { it.target })
        assertEquals(DeckAction.MergeInto(9, chosen = false), plan.action(200))
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(100))
    }

    @Test
    fun aWorkspaceWithOnlyBooksIsPlannedToo() {
        val plan = HierarchicalImportPlanner.plan(
            listOf(lang(10), lang(20, "en", "fr")), spanish, destination(workspaces = listOf(lang(1))), alsoWorkspaces = listOf(20L, 10L)
        )
        assertEquals(listOf(10L, 20L), plan.workspaces.map { it.sourceWorkspaceId })
        assertEquals(WorkspaceReason.NO_MATCH, plan.workspaces[1].reason)
    }

    // ---------------------------------------------------------------- malformed sources and depth

    @Test
    fun hd15_aSelfParentedDeckBecomesTopLevelAndIsNeverItsOwnParent() {
        val decks = listOf(src(1, "Self", parent = 1), src(2, "Child", 1))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks, destination())
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(1))
        assertEquals(DeckAction.Create(NewParent.CreatedDeck(1)), plan.action(2))
        assertEquals(1, plan.repairedLinks)
        for (d in plan.decks) {
            val a = d.action
            assertFalse(a is DeckAction.Create && a.parent == NewParent.CreatedDeck(d.sourceDeckId))
        }
    }

    @Test
    fun loopsMissingAndCrossWorkspaceParentsAreRepairedAsARestoreRepairsThem() {
        val decks = listOf(
            src(1, "A", 2), src(2, "B", 1), // a loop
            src(3, "Orphan", 999), // a missing parent
            src(4, "Foreign", 5, ws = 10), src(5, "Other workspace", ws = 20)
        )
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10), lang(20, "en", "fr")), decks, destination(workspaces = listOf(lang(1), lang(2, "en", "fr"))))
        assertEquals(3, plan.repairedLinks)
        assertEquals(listOf(WorkspaceTarget.Existing(1), WorkspaceTarget.Existing(2)), plan.workspaces.map { it.target })
        assertTrue(plan.isResolved)
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(3))
        assertEquals(DeckAction.Create(NewParent.TopLevel), plan.action(4))
        assertEquals(5, plan.decks.size)
    }

    @Test
    fun hd14_aVeryDeepChainIsPlannedIterativelyAndFlaggedBeyondTheSoftLimit() {
        val n = 100_000
        val decks = (1..n).map { i -> src(i.toLong(), "L$i", if (i == 1) null else (i - 1).toLong()) }
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks, destination())
        assertEquals(n, plan.decks.size)
        assertEquals(n, plan.deepestLevel)
        assertTrue(plan.beyondSoftLevelLimit)
        assertEquals(DeckAction.Create(NewParent.CreatedDeck((n - 1).toLong())), plan.action(n.toLong()))
    }

    @Test
    fun theDeepestLevelCountsTheExistingDepth() {
        val current = (1..DepthAdvisory.SOFT_LEVEL_LIMIT).map { i -> dst(i.toLong(), "Book", if (i == 1) null else (i - 1).toLong()) }
        val decks = (1..DepthAdvisory.SOFT_LEVEL_LIMIT + 1).map { i -> src(1000L + i, "Book", if (i == 1) null else 1000L + i - 1) }
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks, destination(current))
        assertEquals(DepthAdvisory.SOFT_LEVEL_LIMIT + 1, plan.deepestLevel)
        assertTrue(plan.beyondSoftLevelLimit)
        assertEquals(DepthAdvisory.SOFT_LEVEL_LIMIT, plan.decksMerged)
    }

    // ---------------------------------------------------------------- legacy card files

    @Test
    fun aLegacyDeckNameMatchesAUniqueDeckAtAnyDepth() {
        val current = listOf(dst(1, "Spanish"), dst(2, "Grammar", 1), dst(3, "Verbs", 2))
        val plan = HierarchicalImportPlanner.plan(emptyList(), listOf(src(1000, "verbs", anywhere = true)), destination(current))
        assertEquals(DeckAction.MergeInto(3, chosen = false), plan.action(1000))

        val two = current + dst(4, "Verbs")
        val ambiguous = HierarchicalImportPlanner.plan(emptyList(), listOf(src(1000, "Verbs", anywhere = true)), destination(two))
        assertEquals(DeckAction.Ambiguous(listOf(3, 4), NewParent.TopLevel), ambiguous.action(1000))

        val none = HierarchicalImportPlanner.plan(emptyList(), listOf(src(1000, "New", anywhere = true)), destination(current))
        assertEquals(DeckAction.Create(NewParent.TopLevel), none.action(1000))
    }

    @Test
    fun namesAreMatchedAsTheSiblingCheckMatchesThem() {
        val current = listOf(dst(1, "كتاب"), dst(2, "  Unit   1 "))
        val decks = listOf(src(10, "کتاب"), src(11, "unit 1"))
        val plan = HierarchicalImportPlanner.plan(listOf(lang(10)), decks.map { it.copy(workspaceId = 10) }, destination(current))
        assertEquals(DeckAction.MergeInto(1, chosen = false), plan.action(10))
    }

    // ---------------------------------------------------------------- preview equals commit

    @Test
    fun theSameInputsGiveAnEqualPlanAndAChangedDestinationDoesNot() {
        val current = listOf(dst(1, "Book"))
        val a = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current))
        val b = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current))
        assertEquals(a, b)
        val changed = HierarchicalImportPlanner.plan(listOf(lang(10)), spanish, destination(current + dst(2, "Unit 1", 1)))
        assertNotEquals(a, changed)
    }
}
