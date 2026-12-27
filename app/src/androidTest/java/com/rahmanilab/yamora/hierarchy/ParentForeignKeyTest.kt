package com.rahmanilab.yamora.hierarchy

import com.rahmanilab.yamora.data.repository.ChildDestination
import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.InvalidDeckParentException
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import com.rahmanilab.yamora.testsupport.foreignKeysEnforced
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The `decks.parentId` foreign key (B2.3; HD-08's regression)** on the app's real schema and DAOs: what it enforces,
 * that a violating change rolls back completely, that the repository's operations satisfy it at any depth, and what it
 * cannot see — loops and workspaces — which the repository therefore still validates.
 */
@RunWith(AndroidJUnit4::class)
class ParentForeignKeyTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    private fun HierarchyTestEnv.snapshot() = DatabaseSnapshot.take(db.openHelper.readableDatabase)
    private fun HierarchyTestEnv.parentOf(id: Long) = allDecks().single { it.id == id }.parentId

    /** HD-08 (fixed in B2.3): a self-referencing key with NO ACTION — never CASCADE, never SET NULL — and enforced. */
    @Test
    fun hd08_parentIdIsASelfReferencingNoActionForeignKey() = env { e ->
        val db = e.db.openHelper.readableDatabase
        val keys = db.query("PRAGMA foreign_key_list(`decks`)").use { c ->
            buildList { while (c.moveToNext()) add(listOf("table", "from", "to", "on_update", "on_delete").map { c.getString(c.getColumnIndexOrThrow(it)) }) }
        }
        assertEquals(listOf(listOf("decks", "parentId", "id", "NO ACTION", "NO ACTION")), keys)
        assertTrue(db.foreignKeysEnforced())
    }

    @Test
    fun aParentThatDoesNotExistIsRefusedAndNothingIsWritten() = env { e ->
        e.deck("Existing")
        val before = e.snapshot()
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { e.db.deckDao().insert(DeckEntity(name = "Orphan", createdAt = e.now, languagePairId = e.pair, parentId = 999_999)) }
        }
        assertThrows(SQLiteConstraintException::class.java) {
            e.db.openHelper.writableDatabase.execSQL("UPDATE decks SET parentId = 999999")
        }
        assertEquals(before, e.snapshot())
    }

    /** B2.3 requirement: a deletion that violates the key fails atomically — nothing of it remains, cascades included. */
    @Test
    fun aDeletionThatWouldOrphanASubDeckRollsBackCompletely() = env { e ->
        val top = e.deck("Top")
        val child = e.deck("Child", top)
        val grandchild = e.deck("Grandchild", child)
        for (d in listOf(top, child, grandchild)) e.fill(d)
        val before = e.snapshot()
        val raw = e.db.openHelper.writableDatabase
        raw.beginTransaction()
        val failure = try {
            raw.execSQL("DELETE FROM decks WHERE id = ?", arrayOf<Any?>(grandchild)) // allowed; its cards cascade
            runCatching { raw.execSQL("DELETE FROM decks WHERE id = ?", arrayOf<Any?>(top)) }.exceptionOrNull() // Child still points at Top
        } finally {
            raw.endTransaction() // not successful: everything is rolled back
        }
        assertTrue("refused by the key: $failure", failure is SQLiteConstraintException)
        assertEquals("the first delete and its cascade were rolled back too", before, e.snapshot())
    }

    /** The repository's deletions satisfy the key at any depth: children first, re-attachment before the delete. */
    @Test
    fun theRepositorysDeletionsSatisfyTheKeyAtAnyDepth() = env { e ->
        val chain = e.chain(120)
        val keep = runBlocking { e.operations.previewDeletionKeepingDescendants(chain[60], ChildDestination.DeletedDecksParent, DirectCards.MoveTo(chain[0])) } as DeletionPlan.Ready
        assertEquals(DeletionOutcome.Done, runBlocking { e.operations.delete(keep.preview) })
        assertEquals("the child moved up to the deleted deck's parent", chain[59], e.parentOf(chain[61]))
        val subtree = runBlocking { e.operations.previewSubtreeDeletion(chain[0]) } as DeletionPlan.Ready
        assertEquals(119, subtree.preview.deletedDecks.size)
        assertEquals(DeletionOutcome.Done, runBlocking { e.operations.delete(subtree.preview) })
        assertEquals(emptyList<DeckEntity>(), e.allDecks())
        assertEquals(0, e.cardCount())
    }

    /**
     * The key sees only that a parent exists. A loop or a parent in another workspace passes it, so the repository keeps
     * refusing both (B2.2's validation stays, as B2.3 requires).
     */
    @Test
    fun loopsAndOtherWorkspaceParentsPassTheKeySoTheRepositoryStillRefusesThem() = env { e ->
        val raw = e.db.openHelper.writableDatabase
        val a = e.deck("A")
        val b = e.deck("B", a)
        val other = e.deck("Other", pair = e.pair + 1)

        raw.execSQL("UPDATE decks SET parentId = ? WHERE id = ?", arrayOf<Any?>(b, a))
        assertEquals("the database accepts a loop", b, e.parentOf(a))
        raw.execSQL("UPDATE decks SET parentId = NULL WHERE id = ?", arrayOf<Any?>(a))
        raw.execSQL("UPDATE decks SET parentId = ? WHERE id = ?", arrayOf<Any?>(a, other))
        assertEquals("the database accepts a parent in another workspace", a, e.parentOf(other))
        raw.execSQL("UPDATE decks SET parentId = NULL WHERE id = ?", arrayOf<Any?>(other))

        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE), runBlocking { e.operations.moveDeck(a, b) })
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE), runBlocking { e.operations.moveDeck(other, a) })
        assertThrows(InvalidDeckParentException::class.java) { runBlocking { e.decks.createDeck("X", "", e.pair + 1, a) } }
        assertEquals(null, e.parentOf(a))
        assertEquals(null, e.parentOf(other))
    }
}
