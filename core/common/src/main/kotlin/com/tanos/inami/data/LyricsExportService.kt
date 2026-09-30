package com.tanos.inami.data

import com.tanos.inami.feature.shell.settings.LyricsExportUiState
import kotlinx.coroutines.flow.StateFlow

interface LyricsExportService : AutoCloseable {
    val state: StateFlow<LyricsExportUiState>
    fun exportSyncedLyrics()
    fun cancel()
    override fun close()
}
