package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The data layer's mapping into the hierarchy engine (B2.2): the engine knows no Room types, so rows are turned into
 * [DeckRecord]s here. A deck's workspace is its language pair.
 */
fun DeckEntity.toDeckRecord(): DeckRecord = DeckRecord(id, parentId, languagePairId, name, createdAt)

fun DeckStats.toDeckRecord(): DeckRecord = DeckRecord(id, parentId, languagePairId, name, createdAt)

/**
 * Builds a [DeckForest] from rows **off the main thread** ([Dispatchers.Default]): building is O(n log n), which a
 * large collection should not spend on the UI thread. The rows are one query's result, so the forest is one
 * consistent snapshot of them.
 */
suspend fun <T> forestOf(rows: List<T>, order: SiblingOrder = SiblingOrder.NEWEST_FIRST, toRecord: (T) -> DeckRecord): DeckForest =
    withContext(Dispatchers.Default) { DeckForest.build(rows.map(toRecord), order) }
