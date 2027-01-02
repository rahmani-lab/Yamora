package com.rahmanilab.yamora.di

import android.content.Context
import com.rahmanilab.yamora.data.DatabaseSeeder
import com.rahmanilab.yamora.data.autofill.AiChatService
import com.rahmanilab.yamora.data.autofill.AiEnricher
import com.rahmanilab.yamora.data.autofill.DefaultAutoFillEngine
import com.rahmanilab.yamora.data.autofill.DictionaryClient
import com.rahmanilab.yamora.data.autofill.MerriamWebsterClient
import com.rahmanilab.yamora.data.autofill.LlmClient
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.practice.PracticeRepository
import com.rahmanilab.yamora.data.practice.WritingPromptRepository
import com.rahmanilab.yamora.data.practice.WritingRepository
import com.rahmanilab.yamora.data.practice.PracticeStyleRepository
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.AiConfigRepository
import com.rahmanilab.yamora.data.translate.OfflineTranslator
import com.rahmanilab.yamora.data.repository.DictionaryCacheRepository
import com.rahmanilab.yamora.data.repository.DictionaryConfigRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.ReadingRepository
import com.rahmanilab.yamora.data.repository.ReviewRepository
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.StatsRepository
import com.rahmanilab.yamora.data.security.SecureKeyStore
import com.rahmanilab.yamora.domain.autofill.AutoFillEngine
import com.rahmanilab.yamora.domain.scheduler.FsrsScheduler
import com.rahmanilab.yamora.domain.scheduler.Scheduler
import com.rahmanilab.yamora.domain.scheduler.Sm2Scheduler
import com.rahmanilab.yamora.lookup.QuickLookupManager
import com.rahmanilab.yamora.tts.PronunciationManager
import com.rahmanilab.yamora.work.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Manual dependency-injection container. A single instance lives on [com.rahmanilab.yamora.YamoraApplication]
 * and owns every app-wide singleton. Everything is created lazily so start-up stays cheap.
 *
 * This keeps the project free of an annotation-processing DI framework while still following the
 * recommended architecture (repositories in front of the data sources, a swappable [Scheduler],
 * ViewModels built from the container via factories).
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** Long-lived scope for app-level work such as one-time seeding. */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** What a database migration repaired, for the user (B2.6; roadmap §8.5). */
    val migrationRepairStore: com.rahmanilab.yamora.data.backup.MigrationRepairStore by lazy {
        com.rahmanilab.yamora.data.backup.MigrationRepairStore(appContext.noBackupFilesDir)
    }

    /** The last committed restore, merge or import (the completion summary, B2.6). */
    val completedTransferStore: com.rahmanilab.yamora.data.backup.CompletedTransferStore by lazy {
        com.rahmanilab.yamora.data.backup.CompletedTransferStore(appContext.noBackupFilesDir)
    }

    val database: YamoraDatabase by lazy { YamoraDatabase.build(appContext, migrationRepairStore) }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }

    val sm2Scheduler: Scheduler by lazy { Sm2Scheduler() }

    val fsrsScheduler: Scheduler by lazy { FsrsScheduler() }

    val deckRepository: DeckRepository by lazy { DeckRepository(database.deckDao(), database) }

    /** Previewed, revalidated and atomic deck deletions and moves (B2.2c). */
    val deckOperations: DeckOperations by lazy { DeckOperations(database) }

    val cardRepository: CardRepository by lazy { CardRepository(database) }

    val readingRepository: ReadingRepository by lazy { ReadingRepository(database, deckRepository, settingsRepository) }

    val languagePairRepository: LanguagePairRepository by lazy {
        LanguagePairRepository(database, settingsRepository)
    }

    val reviewRepository: ReviewRepository by lazy {
        ReviewRepository(database, sm2Scheduler, fsrsScheduler, settingsRepository)
    }

    val statsRepository: StatsRepository by lazy { StatsRepository(database) }

    /** What "Start review" offers now: Home's counts (and, from B2.4b, the Decks overview's). */
    val dailyReviewEligibility: DailyReviewEligibility by lazy { DailyReviewEligibility(database, settingsRepository) }

    /** The Decks screens' shared expanded-deck state (B2.4c): one per app, writes in [applicationScope]. */
    val deckExpansionSession: com.rahmanilab.yamora.data.preferences.DeckExpansionSession by lazy {
        com.rahmanilab.yamora.data.preferences.DeckExpansionSession(settingsRepository, applicationScope)
    }

    /**
     * Recovery (safety) backups: app-private, persistent, never cleared by the system and outside Android Auto Backup
     * (`noBackupFilesDir`).
     */
    val recoveryBackupStore: RecoveryBackupStore by lazy {
        RecoveryBackupStore(
            directory = File(appContext.noBackupFilesDir, "recovery-backups"),
            json = CompactBackupJson,
            syncDirectory = AndroidFileSync::syncDirectory
        )
    }

    val recoveryBackupRepository: RecoveryBackupRepository by lazy {
        RecoveryBackupRepository(recoveryBackupStore, importExportRepository, database)
    }

    val importExportRepository: ImportExportRepository by lazy {
        ImportExportRepository(database, deckRepository, cardRepository, settingsRepository, recoveryBackupStore)
    }

    /** Merge and Group Decks (M2). */
    val deckReorganizer: com.rahmanilab.yamora.data.repository.DeckReorganizer by lazy {
        com.rahmanilab.yamora.data.repository.DeckReorganizer(deckOperations, settingsRepository, importExportRepository)
    }

    val bundleRepository: BundleRepository by lazy {
        BundleRepository(database, cardRepository, deckRepository, settingsRepository)
    }

    val secureKeyStore: SecureKeyStore by lazy { SecureKeyStore(appContext) }

    val aiConfigRepository: AiConfigRepository by lazy {
        AiConfigRepository(settingsRepository, secureKeyStore)
    }

    val dictionaryClient: DictionaryClient by lazy { DictionaryClient() }

    val merriamWebsterClient: MerriamWebsterClient by lazy { MerriamWebsterClient() }

    val dictionaryConfigRepository: DictionaryConfigRepository by lazy {
        DictionaryConfigRepository(settingsRepository, secureKeyStore)
    }

    val offlineTranslator: OfflineTranslator by lazy { OfflineTranslator() }

    val dictionaryCacheRepository: DictionaryCacheRepository by lazy { DictionaryCacheRepository(database) }

    val llmClient: LlmClient by lazy { LlmClient() }

    val aiChatService: AiChatService by lazy { AiChatService(aiConfigRepository, llmClient) }

    val aiEnricher: AiEnricher by lazy { AiEnricher(aiChatService) }

    val autoFillEngine: AutoFillEngine by lazy {
        DefaultAutoFillEngine(
            aiConfigRepository,
            dictionaryClient,
            merriamWebsterClient,
            dictionaryConfigRepository,
            aiEnricher,
            dictionaryCacheRepository,
            offlineTranslator
        )
    }

    val practiceRepository: PracticeRepository by lazy {
        PracticeRepository(
            database, statsRepository, languagePairRepository, aiChatService, reviewRepository
        )
    }

    val writingRepository: WritingRepository by lazy {
        WritingRepository(database, practiceRepository, aiChatService, reviewRepository)
    }

    val writingPromptRepository: WritingPromptRepository by lazy {
        WritingPromptRepository(settingsRepository)
    }

    val practiceStyleRepository: PracticeStyleRepository by lazy {
        PracticeStyleRepository(settingsRepository)
    }

    val pronunciationManager: PronunciationManager by lazy { PronunciationManager(appContext) }

    val databaseSeeder: DatabaseSeeder by lazy {
        DatabaseSeeder(deckRepository, cardRepository, settingsRepository, languagePairRepository)
    }

    val quickLookupManager: QuickLookupManager by lazy { QuickLookupManager(appContext, settingsRepository) }

    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext) }
}
