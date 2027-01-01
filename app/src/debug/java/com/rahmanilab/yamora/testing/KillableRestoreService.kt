package com.rahmanilab.yamora.testing

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.concurrent.thread

/**
 * **Debug builds only** (B2.0.2b process-termination tests). In its own process (`:killable`), runs one full restore —
 * with its pre-restore recovery backup — exactly as the app does, on the isolated database, preference file and
 * recovery folder the test names, and kills its own process with SIGKILL when the restore reaches [ARG_KILL_AT] (a
 * [RecoveryBackupStore.Step] or an [ImportExportRepository.RestoreStage]). The test then inspects what a real process
 * death left behind. The app's own data is never opened.
 *
 * Bound, never started; the work begins when the test sends [START] with the arguments, so a restart of this service
 * after the kill (Android restarts bound services) does nothing.
 */
@SuppressLint("VisibleForTests") // uses the repository's test seams by design; debug builds only
class KillableRestoreService : Service() {

    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != START) return super.onTransact(code, data, reply, flags)
            val args = data.readBundle(javaClass.classLoader) ?: return false
            thread(name = "killable-restore") { runRestore(args) }
            return true
        }
    }

    private fun runRestore(args: Bundle) {
        val status = File(args.getString(ARG_STATUS)!!)
        val killAt = args.getString(ARG_KILL_AT)!!
        fun die(): Nothing {
            status.writeText("$KILLED_AT$killAt")
            Process.killProcess(Process.myPid())
            Thread.sleep(60_000)
            error("the process was not killed")
        }
        try {
            val db = Room.databaseBuilder(applicationContext, YamoraDatabase::class.java, args.getString(ARG_DATABASE)!!).build()
            val prefsFile = File(args.getString(ARG_PREFERENCES)!!)
            val settings = SettingsRepository(
                applicationContext,
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob()), produceFile = { prefsFile })
            )
            val store = RecoveryBackupStore(File(args.getString(ARG_RECOVERY_DIR)!!), CompactBackupJson, AndroidFileSync::syncDirectory)
            val repo = ImportExportRepository(db, DeckRepository(db.deckDao(), db), CardRepository(db), settings, store)

            RecoveryBackupStore.Step.values().firstOrNull { it.name == killAt }?.let { step ->
                store.stepObserver = { if (it == step) die() }
            }
            ImportExportRepository.RestoreStage.values().firstOrNull { it.name == killAt }?.let { stage ->
                repo.restoreObserver = { if (it == stage) die() }
            }

            val backup = File(args.getString(ARG_BACKUP)!!)
            val result = runBlocking {
                repo.restoreBackup(BackupSource.of(backup), backup.length(), ImportExportRepository.SafetyBackup.CREATE)
            }
            status.writeText("finished without reaching $killAt: ${result.operation} ${result.outcome}")
        } catch (t: Throwable) {
            status.writeText("failed before reaching $killAt: $t")
        }
        // The test waits for this process to end in every case; the status file says whether it was the planned kill.
        Process.killProcess(Process.myPid())
    }

    companion object {
        const val START = IBinder.FIRST_CALL_TRANSACTION
        const val ARG_DATABASE = "database"
        const val ARG_PREFERENCES = "preferences"
        const val ARG_RECOVERY_DIR = "recoveryDir"
        const val ARG_BACKUP = "backup"
        const val ARG_KILL_AT = "killAt"
        const val ARG_STATUS = "status"
        const val KILLED_AT = "killed at "
    }
}
