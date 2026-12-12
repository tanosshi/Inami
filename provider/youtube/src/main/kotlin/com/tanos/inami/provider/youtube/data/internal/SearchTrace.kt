package com.tanos.inami.provider.youtube.data.internal

import android.util.Log

internal object SearchTrace {
    private const val TAG = "InamiSearchTrace"

    val enabled: Boolean get() = Log.isLoggable(TAG, Log.DEBUG)

    fun record(vararg fields: Any?) {
        if (enabled) Log.d(TAG, fields.joinToString("\t") { it?.toString().orEmpty() })
    }
}
