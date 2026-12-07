package com.rahmanilab.yamora.data.backup

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File

/** Durability helpers that need the Android OS layer. */
object AndroidFileSync {

    /**
     * `fsync`s a directory, so a rename inside it (publishing a recovery backup) survives a crash or power loss. A file
     * system that cannot sync directories reports `EINVAL`; that alone is tolerated (the file's own content was already
     * synced). Any other error propagates and aborts the operation.
     */
    fun syncDirectory(dir: File) {
        val fd = Os.open(dir.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(fd)
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.EINVAL) throw e
        } finally {
            Os.close(fd)
        }
    }
}
