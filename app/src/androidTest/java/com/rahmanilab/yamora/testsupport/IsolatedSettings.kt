package com.rahmanilab.yamora.testsupport

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * A [SettingsRepository] backed by its own preference file (never the app's settings), whose writes can be made to
 * fail on demand with the same exception a real failed DataStore write throws ([IOException]).
 */
class IsolatedSettings(private val context: Context) : AutoCloseable {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val file = File(context.cacheDir, "isolated-settings-${UUID.randomUUID()}.preferences_pb")
    private val real: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    /** When true, every preference write fails; reads keep working. */
    @Volatile
    var failWrites = false

    /** Called at the start of every preference write, before it is applied (tests inject a cancellation here). */
    @Volatile
    var beforeWrite: (suspend () -> Unit)? = null

    private val faulty = object : DataStore<Preferences> {
        override val data: Flow<Preferences> get() = real.data
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) throw IOException("injected preference write failure")
            beforeWrite?.invoke()
            return real.updateData(transform)
        }
    }

    val repository = SettingsRepository(context, faulty)

    /**
     * A new [SettingsRepository] over the same stored preferences, as a restarted process would create (B2.4a): no state
     * is shared with [repository] except what was persisted.
     */
    fun reopened(): SettingsRepository = SettingsRepository(context, faulty)

    override fun close() {
        scope.cancel()
        file.delete()
    }
}
