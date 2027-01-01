package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.domain.transfer.DeckAction
import com.rahmanilab.yamora.domain.transfer.HierarchicalImportPlanner
import com.rahmanilab.yamora.domain.transfer.NewParent
import com.rahmanilab.yamora.domain.transfer.TransferDestination
import com.rahmanilab.yamora.domain.transfer.TransferWorkspace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * **Every historical backup shape (B2.6, M1).** The synthetic backups in `androidTest/assets/historical-backups/` have
 * exactly the columns of their schema version (v1a to v10; see the folder's README); both full-backup readers accept
 * each alike, and the hierarchical planner places its decks at their paths — nested from v3, top level before.
 */
class HistoricalBackupShapesTest {

    private val app: File = listOf(File("."), File("app")).first { File(it, "src/androidTest/assets/historical-backups").isDirectory }
    private val labels = listOf("v1a", "v1b", "v2", "v3", "v4", "v5", "v6", "v7", "v8", "v9", "v10")
    private val keys = mapOf(
        "language_pairs" to "languagePairs", "decks" to "decks", "cards" to "cards", "card_schedule" to "schedules", "tags" to "tags",
        "card_tag_cross_ref" to "cardTags", "card_links" to "cardLinks", "review_logs" to "reviewLogs",
        "reading_books" to "readingBooks", "reading_chapters" to "readingChapters"
    )

    private fun schema(label: String): File = when (label) {
        "v9" -> File(app, "schemas/com.rahmanilab.yamora.data.local.YamoraDatabase/9.json")
        "v10" -> File(app, "schemas/com.rahmanilab.yamora.data.local.YamoraDatabase/10.json")
        else -> File(app, "src/test/resources/legacy/historical-schemas/$label.json")
    }

    /** table -> its columns, in the schema of [label]. */
    private fun columns(label: String): Map<String, Set<String>> =
        Json.parseToJsonElement(schema(label).readText()).jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray.associate { e ->
            val entity = e.jsonObject
            entity.getValue("tableName").jsonPrimitive.content to entity.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }.toSet()
        }

    private fun backup(label: String) = File(app, "src/androidTest/assets/historical-backups/$label.json").readText()

    @Test
    fun eachFileHasExactlyTheColumnsOfItsSchema() {
        for (label in labels) {
            val tables = columns(label)
            val root = Json.parseToJsonElement(backup(label)).jsonObject
            for ((table, key) in keys) {
                val records = root[key] as? JsonArray
                if (table !in tables) {
                    assertTrue("$label: no $key before its table existed", records == null)
                    continue
                }
                assertTrue("$label: $key", records != null && records.isNotEmpty())
                for (r in records!!) assertEquals("$label: $key columns", tables.getValue(table), (r as JsonObject).keys)
            }
            assertEquals("$label: format", if ("language_pairs" !in tables) 1 else if (label in setOf("v9", "v10")) 3 else 2, root.getValue("version").jsonPrimitive.int)
        }
    }

    @Test
    fun bothReadersAcceptEachShapeAndThePlannerPlacesItsDecks() {
        val destination = TransferDestination(listOf(TransferWorkspace(1, "LANGUAGE", "fa", "en", "Main")), emptyList(), defaultWorkspaceId = 1)
        for (label in labels) {
            val text = backup(label)
            val tree = checkFullBackup(text, FullBackupJson)
            val stream = readFullBackup(BackupSource.of(text), FullBackupJson, text.toByteArray().size.toLong())
            assertTrue("$label: tree reader: $tree", tree is FullBackupCheck.Valid)
            assertEquals("$label: both readers agree", tree, stream)
            val data = (tree as FullBackupCheck.Valid).backup
            assertEquals("$label: the meaning (persianMeaning in 1a)", "tough", data.cards.single { it.id == 10L }.meaning)
            assertEquals(12, data.schedules.single { it.cardId == 10L }.intervalDays)
            assertEquals(2, data.reviewLogs.size)

            val source = data.toTransferSource()
            val plan = HierarchicalImportPlanner.plan(source.workspaces, source.decks.map { it.deck }, destination)
            assertTrue("$label: resolved", plan.isResolved)
            val nested = "parentId" in columns(label).getValue("decks")
            fun parentOf(id: Long) = (plan.deck(id)!!.action as DeckAction.Create).parent
            assertEquals(label, NewParent.TopLevel, parentOf(1))
            assertEquals(label, if (nested) NewParent.CreatedDeck(1) else NewParent.TopLevel, parentOf(2))
            assertEquals(label, if (nested) NewParent.CreatedDeck(2) else NewParent.TopLevel, parentOf(3))
        }
    }
}
