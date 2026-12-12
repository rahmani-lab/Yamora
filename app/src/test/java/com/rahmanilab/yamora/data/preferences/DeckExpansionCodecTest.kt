package com.rahmanilab.yamora.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B2.4a: the stored form of the remembered expanded decks — bounded, tolerant of unreadable text. */
class DeckExpansionCodecTest {

    @Test
    fun encodesAndDecodesPerWorkspace() {
        val s = DeckExpansionState.empty(7).with(1, listOf(10, 11, 10)).with(2, listOf(500))
        assertEquals(listOf(10L, 11L), s.ids(1))
        assertEquals("2|7|1:10,11;2:500", s.encode())
        assertEquals(s, DeckExpansionState.decode(s.encode()))
        assertEquals(DeckExpansionState.empty(3), DeckExpansionState.decode("2|3|"))
        assertEquals(emptyList<Long>(), s.with(1, emptyList()).ids(1))
        assertEquals(setOf(2L), s.with(1, emptyList()).byWorkspace.keys)
    }

    @Test
    fun unreadableTextIsTreatedAsNothingRemembered() {
        for (bad in listOf(null, "", "1|7|1:10", "2|x|1:10", "2|7|1:10,a", "2|7|:10", "2|7")) assertNull(bad, DeckExpansionState.decode(bad))
    }

    @Test
    fun eachWorkspaceKeepsAtMostTheMostRecentTwoThousand() {
        val many = (1L..2_500L).toList()
        val s = DeckExpansionState.empty(1).with(9, many)
        assertEquals(DeckExpansionState.MAX_PER_WORKSPACE, s.ids(9).size)
        assertEquals(501L, s.ids(9).first())
        assertEquals(2_500L, s.ids(9).last())
        assertEquals(s, DeckExpansionState.decode(s.encode()))
    }

    @Test
    fun onlyExistingWorkspacesAreKept() {
        val s = DeckExpansionState.empty(1).with(1, listOf(1)).with(2, listOf(2)).with(3, listOf(3))
        assertEquals(setOf(1L, 3L), s.onlyWorkspaces(setOf(1, 3, 4)).byWorkspace.keys)
    }
}
