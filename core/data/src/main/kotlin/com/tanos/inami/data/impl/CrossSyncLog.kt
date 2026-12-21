package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.causeChain

/** Playlist sync steps under one logcat tag. Ids and counts only: no titles, no account data. */
internal object CrossSyncLog {
    private const val TAG = "CrossSync"

    fun step(message: String) {
        Log.i(TAG, message)
    }

    fun problem(message: String, error: Throwable? = null) {
        Log.w(TAG, if (error == null) message else "$message: ${error.summary()}")
    }

    /** The user sees a friendly text, so the real cause has to show up here. */
    private fun Throwable.summary(): String {
        val causes = causeChain().joinToString(" <- ") { "${it.javaClass.simpleName}(${it.message.orEmpty()})" }
        val origin = stackTrace.firstOrNull { it.className.startsWith("com.tanos.inami") }
        return ProviderDiagnostics.redact(causes) + origin?.let { " at ${it.fileName}:${it.lineNumber}" }.orEmpty()
    }
}
