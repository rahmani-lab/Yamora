package com.rahmanilab.yamora

import android.util.Log

/** DIAGNOSTIC ONLY (branch verify/b2.4e-bp-diag, never merged): timestamps on the Home → Decks path. */
object DiagTrace {
    @JvmStatic
    fun mark(label: String) {
        Log.i("YamoraDiag", "%.1f [%s] %s".format(System.nanoTime() / 1e6, Thread.currentThread().name, label))
    }
}

fun <T> kotlinx.coroutines.flow.Flow<T>.diag(label: String): kotlinx.coroutines.flow.Flow<T> {
    var n = 0
    return this.let { f ->
        kotlinx.coroutines.flow.flow {
            DiagTrace.mark("$label: collect")
            f.collect { v -> if (n++ < 2) DiagTrace.mark("$label: emit #$n"); emit(v) }
        }
    }
}
