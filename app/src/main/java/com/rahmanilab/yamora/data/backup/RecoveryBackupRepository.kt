package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.local.YamoraDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

/**
 * What the Recovery backups screen does with recovery backups (B2.0.2b): list them, report the storage they use, save a
 * copy elsewhere, delete one, and restore one (through [ImportExportRepository.restoreRecoveryBackup], the same
 * validated, atomic pipeline as any restore). Deleting and copying run under [DataOperations] like every other bulk data
 * operation, so a backup can never be deleted while it is being restored or written.
 */
class RecoveryBackupRepository(
    private val store: RecoveryBackupStore,
    private val importExport: ImportExportRepository,
    private val db: YamoraDatabase
) {

    /** Count and size of all recovery backups, plus the free space left on the device storage that holds them. */
    data class Storage(val count: Int, val totalBytes: Long, val freeBytes: Long) {
        /** Above this the screen warns that recovery backups use a lot of space. */
        val excessive: Boolean get() = totalBytes > WARN_TOTAL_BYTES || (freeBytes in 1 until totalBytes * 2)
    }

    suspend fun list(): List<RecoveryBackup> = withContext(Dispatchers.IO) { store.list() }

    suspend fun storage(): Storage = withContext(Dispatchers.IO) {
        val all = store.list()
        val dir = store.directory.takeIf { it.isDirectory } ?: store.directory.parentFile
        Storage(all.size, all.sumOf { it.sizeBytes }, dir?.usableSpace ?: 0L)
    }

    /** Copies [backup] byte for byte to [out] (a file the user chose with Save a copy…). */
    suspend fun saveCopy(backup: RecoveryBackup, out: OutputStream) = exclusive {
        withContext(Dispatchers.IO) {
            backup.file.inputStream().use { input -> out.use { input.copyTo(it, 64 * 1024) } }
        }
    }

    /** Deletes one recovery backup, at the user's explicit request only. */
    suspend fun delete(backup: RecoveryBackup): Boolean = exclusive { withContext(Dispatchers.IO) { store.delete(backup.fileName) } }

    /** Removes files a killed process left behind; skipped (returns 0) while another data operation runs. */
    suspend fun cleanUpIncomplete(): Int =
        DataOperations.runExclusive(DataOperations.Kind.RECOVERY_BACKUPS, { 0 }) { withContext(Dispatchers.IO) { store.cleanUpIncomplete() } }

    suspend fun restore(
        backup: RecoveryBackup,
        safetyBackup: ImportExportRepository.SafetyBackup,
        progress: (ImportExportRepository.Phase) -> Unit = {}
    ): ImportResult = importExport.restoreRecoveryBackup(backup, safetyBackup, progress)

    /** Reviews recorded after [sinceMillis] — Undo warns that they will be replaced. */
    suspend fun reviewsSince(sinceMillis: Long): Int = withContext(Dispatchers.IO) {
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM review_logs WHERE reviewedAt > ?", arrayOf<Any?>(sinceMillis))
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    private suspend fun <T> exclusive(block: suspend () -> T): T =
        DataOperations.runExclusive(DataOperations.Kind.RECOVERY_BACKUPS, { throw DataOperationBusyException() }, block)

    companion object {
        const val WARN_TOTAL_BYTES = 200L * 1024 * 1024
    }
}
