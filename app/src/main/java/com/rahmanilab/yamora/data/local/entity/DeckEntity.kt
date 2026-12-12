package com.rahmanilab.yamora.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A collection ("Deck") that groups related cards, e.g. "IELTS Vocabulary". Each deck belongs to a
 * language pair ([languagePairId]) so decks and their cards can be filtered by the active workspace.
 *
 * Decks form a hierarchy through [parentId]: null for a top-level deck, otherwise the deck it sits in, in the same
 * workspace. Any deck may hold its own cards and sub-decks; studying a deck covers its whole subtree (B2.2). The schema
 * has no depth limit (the current screens show two levels, B2.4 shows every level).
 *
 * Since schema v10 (B2.3) [parentId] is a foreign key to `decks.id` with **NO ACTION** on delete and update: a deck that
 * still has sub-decks cannot be deleted, and a parent must exist. Never `CASCADE` (it would silently delete a subtree)
 * and never `SET NULL` (it would silently promote sub-decks). The key cannot see loops or workspaces, so those are
 * checked by the repository (`DeckRepository.createDeck`, `DeckOperations`) and by the restore's repair.
 */
@Serializable
@Entity(
    tableName = "decks",
    foreignKeys = [
        ForeignKey(
            entity = DeckEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index("languagePairId"), Index("parentId")]
)
data class DeckEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long,
    val languagePairId: Long = DEFAULT_PAIR_ID,
    /** The deck this one sits in (same workspace), or null for a top-level deck. */
    val parentId: Long? = null
) {
    companion object {
        const val DEFAULT_PAIR_ID = 1L
    }
}
