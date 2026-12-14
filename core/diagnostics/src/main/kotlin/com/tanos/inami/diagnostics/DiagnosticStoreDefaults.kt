package com.tanos.inami.diagnostics

internal object DiagnosticStoreDefaults {
    const val QUEUE_CAPACITY = 4096
    const val FLUSH_WINDOW_MS = 1_500L
    const val SEGMENT_BYTES = 6L * 1024 * 1024
}
