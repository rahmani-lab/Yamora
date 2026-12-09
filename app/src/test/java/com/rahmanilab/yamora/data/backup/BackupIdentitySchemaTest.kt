package com.rahmanilab.yamora.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The identities that [identityConflicts] checks are **exactly the keys of the committed v9 schema**
 * (`app/schemas/…/9.json`), read from the file itself:
 * * every table a full backup holds;
 * * its primary key, and whether Room generates it (only generated ids treat 0 as "not set");
 * * its unique indices.
 *
 * Every key column is NOT NULL and compared exactly (no COLLATE), so two keys are equal exactly when the database would
 * say so. A schema change that adds a key or a table fails here until `BackupIdentity.kt` and
 * `BACKUP_IDENTITY_VALIDATION.md` follow it.
 */
class BackupIdentitySchemaTest {

    private data class Keys(val primaryKey: List<String>, val generated: Boolean, val unique: Set<List<String>>)

    /** Table → the identities `BackupIdentity.kt` checks for it (BACKUP_IDENTITY_VALIDATION.md §1). */
    private val checked = mapOf(
        "language_pairs" to Keys(listOf("id"), true, setOf(listOf("sourceCode", "targetCode", "name"))),
        "decks" to Keys(listOf("id"), true, emptySet()),
        "cards" to Keys(listOf("id"), true, emptySet()),
        "card_schedule" to Keys(listOf("cardId"), false, emptySet()),
        "tags" to Keys(listOf("id"), true, setOf(listOf("name"))),
        "card_tag_cross_ref" to Keys(listOf("cardId", "tagId"), false, emptySet()),
        "card_links" to Keys(listOf("cardId", "linkedCardId"), false, emptySet()),
        "review_logs" to Keys(listOf("id"), true, emptySet()),
        "reading_books" to Keys(listOf("id"), true, emptySet()),
        "reading_chapters" to Keys(listOf("id"), true, emptySet())
    )

    /** Tables that are not part of a full backup (the dictionary cache is rebuilt from lookups). */
    private val notInAFullBackup = setOf("dictionary_cache")

    private fun schemaV9(): JsonObject {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (root in listOf("schemas", "app/schemas")) {
                val file = File(dir, "$root/com.rahmanilab.yamora.data.local.YamoraDatabase/9.json")
                if (file.isFile) return Json.parseToJsonElement(file.readText()).jsonObject
            }
            dir = dir.parentFile
        }
        error("schema 9.json not found above ${System.getProperty("user.dir")}")
    }

    @Test
    fun theCheckedIdentitiesAreExactlyTheKeysOfSchemaV9() {
        val entities = schemaV9()["database"]!!.jsonObject["entities"]!!.jsonArray.map { it.jsonObject }
        val tables = entities.map { it["tableName"]!!.jsonPrimitive.content }.toSet()
        assertEquals("every table is either in a full backup or explicitly not", checked.keys + notInAFullBackup, tables)
        for (entity in entities) {
            val table = entity["tableName"]!!.jsonPrimitive.content
            val expected = checked[table] ?: continue
            val pk = entity["primaryKey"]!!.jsonObject
            val actual = Keys(
                primaryKey = pk["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content },
                generated = pk["autoGenerate"]!!.jsonPrimitive.boolean,
                unique = entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                    .filter { it["unique"]!!.jsonPrimitive.boolean }
                    .map { index -> index["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content } }
                    .toSet()
            )
            assertEquals(table, expected, actual)
            val notNull = entity["fields"]!!.jsonArray.map { it.jsonObject }
                .associate { it["columnName"]!!.jsonPrimitive.content to (it["notNull"]?.jsonPrimitive?.boolean == true) }
            for (column in (expected.primaryKey + expected.unique.flatten()).toSet()) {
                assertTrue("$table.$column is NOT NULL, so no NULL makes two keys distinct", notNull[column] == true)
            }
            assertFalse("$table: keys compare exactly (no COLLATE)", "COLLATE" in entity.toString().uppercase())
        }
    }
}
