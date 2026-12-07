package com.rahmanilab.yamora

import android.app.Application
import android.os.Build
import com.rahmanilab.yamora.di.AppContainer
import kotlinx.coroutines.launch
import java.io.File

class YamoraApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // Start-up work touches the app's database and settings, which only the main process may use. The app itself
        // runs in one process; only the debug build's process-termination test service runs in another.
        if (!isMainProcess()) return

        container.applicationScope.launch {
            // Populate the starter deck on first launch.
            container.databaseSeeder.seedIfNeeded()

            // Make the PROCESS_TEXT activity match the saved Quick Word Lookup mode.
            runCatching { container.quickLookupManager.syncComponentState() }

            // Re-arm the study reminder (WorkManager may have been cleared by an update/reinstall).
            val settings = container.settingsRepository.current()
            if (settings.reminderEnabled) {
                container.reminderScheduler.schedule(settings.reminderHour, settings.reminderMinute)
            }
        }
    }

    private fun isMainProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Application.getProcessName()
        else runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrNull()
        return name == null || name == packageName
    }
}
