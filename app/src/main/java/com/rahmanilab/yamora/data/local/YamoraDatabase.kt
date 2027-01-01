package com.rahmanilab.yamora.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rahmanilab.yamora.data.local.dao.CardDao
import com.rahmanilab.yamora.data.local.dao.CardLinkDao
import com.rahmanilab.yamora.data.local.dao.CardScheduleDao
import com.rahmanilab.yamora.data.local.dao.DeckDao
import com.rahmanilab.yamora.data.local.dao.DictionaryCacheDao
import com.rahmanilab.yamora.data.local.dao.LanguagePairDao
import com.rahmanilab.yamora.data.local.dao.ReadingDao
import com.rahmanilab.yamora.data.local.dao.ReviewLogDao
import com.rahmanilab.yamora.data.local.dao.TagDao
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.DictionaryCacheEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity

@Database(
    entities = [
        DeckEntity::class,
        CardEntity::class,
        CardScheduleEntity::class,
        ReviewLogEntity::class,
        TagEntity::class,
        CardTagCrossRef::class,
        CardLinkCrossRef::class,
        LanguagePairEntity::class,
        ReadingBookEntity::class,
        ReadingChapterEntity::class,
        DictionaryCacheEntity::class
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class YamoraDatabase : RoomDatabase() {

    abstract fun deckDao(): DeckDao
    abstract fun cardDao(): CardDao
    abstract fun cardScheduleDao(): CardScheduleDao
    abstract fun reviewLogDao(): ReviewLogDao
    abstract fun tagDao(): TagDao
    abstract fun cardLinkDao(): CardLinkDao
    abstract fun languagePairDao(): LanguagePairDao
    abstract fun readingDao(): ReadingDao
    abstract fun dictionaryCacheDao(): DictionaryCacheDao

    companion object {
        /** On-disk file name; a storage contract, intentionally NOT renamed with the brand. */
        const val DATABASE_NAME = "lingodo.db"

        /**
         * v1 → v2: introduce language pairs (multi-language upgrade). Adds the `language_pairs` table with
         * a default Persian→English pair, a `languagePairId` column on decks pointing at it, and a
         * `wordForms` column on cards. Non-destructive: existing decks/cards are preserved.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `language_pairs` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sourceCode` TEXT NOT NULL, " +
                        "`targetCode` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "`index_language_pairs_sourceCode_targetCode` " +
                        "ON `language_pairs` (`sourceCode`, `targetCode`)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `language_pairs` " +
                        "(`id`, `sourceCode`, `targetCode`, `createdAt`) " +
                        "VALUES (1, 'fa', 'en', ${System.currentTimeMillis()})"
                )
                db.execSQL("ALTER TABLE `decks` ADD COLUMN `languagePairId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_decks_languagePairId` ON `decks` (`languagePairId`)")
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `wordForms` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v2 → v3: nested decks. Adds a nullable `parentId` on decks (null = top-level "book",
         * set = a "lesson" under that book) plus its index. Non-destructive: every existing deck
         * stays top-level.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `decks` ADD COLUMN `parentId` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_decks_parentId` ON `decks` (`parentId`)")
            }
        }

        /**
         * v3 → v4: free-form cards and concept clusters. Adds a `cardType` discriminator on cards
         * (existing rows stay VOCABULARY) and the `card_links` join table used to group related or
         * easily confused cards. Non-destructive.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `cardType` TEXT NOT NULL DEFAULT 'VOCABULARY'")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `card_links` (" +
                        "`cardId` INTEGER NOT NULL, " +
                        "`linkedCardId` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`cardId`, `linkedCardId`), " +
                        "FOREIGN KEY(`cardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`linkedCardId`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_links_cardId` ON `card_links` (`cardId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_links_linkedCardId` ON `card_links` (`linkedCardId`)")
            }
        }

        /**
         * v4 → v5: the Reading library. Adds `reading_books` and `reading_chapters` (chapters cascade
         * with their book). Purely additive — no existing table is touched, so nothing is lost.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reading_books` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reading_chapters` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`bookId` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`orderIndex` INTEGER NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`bookId`) REFERENCES `reading_books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_chapters_bookId` ON `reading_chapters` (`bookId`)"
                )
            }
        }

        /**
         * v5 → v6: workspace modes. Adds a display `name` and a `mode` (LANGUAGE / GENERAL) to
         * `language_pairs`, and widens the unique index to (source, target, name) so several GENERAL
         * workspaces can coexist. Every existing row becomes an unnamed LANGUAGE workspace.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `language_pairs` ADD COLUMN `name` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `language_pairs` ADD COLUMN `mode` TEXT NOT NULL DEFAULT 'LANGUAGE'")
                db.execSQL("DROP INDEX IF EXISTS `index_language_pairs_sourceCode_targetCode`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_language_pairs_sourceCode_targetCode_name` " +
                        "ON `language_pairs` (`sourceCode`, `targetCode`, `name`)"
                )
            }
        }

        /**
         * v6 → v7: the local dictionary/lookup cache. Purely additive (one new table + unique
         * index); no existing data is touched.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `dictionary_cache` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`normalizedWord` TEXT NOT NULL, " +
                        "`normalizedPos` TEXT NOT NULL, " +
                        "`sourceLanguage` TEXT NOT NULL, " +
                        "`targetLanguage` TEXT NOT NULL, " +
                        "`word` TEXT NOT NULL, " +
                        "`partOfSpeech` TEXT NOT NULL, " +
                        "`phonetic` TEXT NOT NULL, " +
                        "`meaning` TEXT NOT NULL, " +
                        "`definition` TEXT NOT NULL, " +
                        "`examples` TEXT NOT NULL, " +
                        "`synonyms` TEXT NOT NULL, " +
                        "`cachedAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "`index_dictionary_cache_normalizedWord_normalizedPos_sourceLanguage_targetLanguage` " +
                        "ON `dictionary_cache` (`normalizedWord`, `normalizedPos`, `sourceLanguage`, `targetLanguage`)"
                )
            }
        }

        /**
         * v7 → v8: reading books and chapters get a nullable `deckId` linking them to their
         * auto-created deck / sub-deck. Purely additive; existing rows keep deckId = NULL.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reading_books` ADD COLUMN `deckId` INTEGER")
                db.execSQL("ALTER TABLE `reading_chapters` ADD COLUMN `deckId` INTEGER")
            }
        }

        /**
         * v8 → v9: Reading books are scoped per workspace. Adds `workspaceId` to `reading_books`
         * (+ index). Existing books go to the workspace of their linked deck when it still exists,
         * otherwise to the first workspace. No foreign key on purpose: SQLite can't add one with a
         * non-null default, and rebuilding the parent table would cascade-delete every chapter.
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reading_books` ADD COLUMN `workspaceId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    "UPDATE `reading_books` SET `workspaceId` = COALESCE(" +
                        "(SELECT d.`languagePairId` FROM `decks` d WHERE d.`id` = `reading_books`.`deckId`), " +
                        "(SELECT MIN(p.`id`) FROM `language_pairs` p), 1)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_books_workspaceId` ON `reading_books` (`workspaceId`)")
            }
        }

        // v9 → v10 (B2.3): repair the stored deck hierarchy and add the `decks.parentId` foreign key — see Migration9To10.

        /** v1 → v9, unchanged since they shipped. */
        internal val HISTORICAL_MIGRATIONS: List<Migration> =
            listOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)

        fun build(context: Context): YamoraDatabase = build(context, null)

        /**
         * The app's database. With [repairs], what a migration repairs is recorded for the user (roadmap §8.5, B2.6):
         * pending while Room's migration transaction can still roll back, confirmed once the database has opened.
         */
        fun build(context: Context, repairs: com.rahmanilab.yamora.data.backup.MigrationRepairStore?): YamoraDatabase =
            build(context, DATABASE_NAME, repairs)

        /** [build] for the file [name]; tests pass their own file and may [observe] the v9 → v10 step. */
        internal fun build(
            context: Context,
            name: String,
            repairs: com.rahmanilab.yamora.data.backup.MigrationRepairStore?,
            observe: ((Migration9To10.Stage) -> Unit)? = null
        ): YamoraDatabase {
            if (repairs == null) return builder(context, name, Migration9To10(observer = observe)).build()
            val migration = Migration9To10(observer = observe, report = { report -> repairs.recordPending(report.toRepair()) })
            return builder(context, name, migration)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        runCatching { repairs.confirmPending() }
                    }
                })
                .build()
        }

        /** What the v9 → v10 migration repaired, for the user: counts by reason and the decks moved (ids only). */
        internal fun Migration9To10.Report.toRepair() = com.rahmanilab.yamora.data.backup.MigrationRepair(
            fromVersion = 9,
            toVersion = 10,
            repairedAt = System.currentTimeMillis(),
            reasons = changes.groupingBy { it.reason.name }.eachCount(),
            movedDeckIds = changes.map { it.deckId }.distinct()
        )

        /**
         * The app's database configuration for the file [name]: every migration, **no** destructive fallback (a migration
         * that cannot complete fails and leaves the database as it was). Tests pass their own file name and may observe
         * or wrap the v9 → v10 step through [migration9To10]; the app always uses [build] (a plain [Migration9To10]).
         */
        internal fun builder(context: Context, name: String, migration9To10: Migration = Migration9To10()): RoomDatabase.Builder<YamoraDatabase> =
            Room.databaseBuilder(context.applicationContext, YamoraDatabase::class.java, name)
                .addMigrations(*HISTORICAL_MIGRATIONS.toTypedArray(), migration9To10)
    }
}
