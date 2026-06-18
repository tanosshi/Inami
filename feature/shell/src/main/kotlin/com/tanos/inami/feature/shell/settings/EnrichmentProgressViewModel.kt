package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EnrichmentProgressUiState(
    val done: List<Song> = emptyList(),
    val pending: List<Song> = emptyList(),
    val totalCount: Int = 0,
    val status: EnrichmentStatus = EnrichmentStatus.Idle,
    val isExportingLyrics: Boolean = false,
    val lyricsExportMessage: String? = null,
)

@HiltViewModel
class EnrichmentProgressViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    private val lyricsExportState = MutableStateFlow(LyricsExportState())

    private val enrichmentState = combine(
        metadataRepository.observeSongsNeedingEnrichment(),
        metadataRepository.observeEnrichedSongs(),
        metadataRepository.observeCountNeedingEnrichment(),
        metadataRepository.observeEnrichmentStatus()
    ) { pending, done, pendingCount, status ->
        EnrichmentProgressUiState(
            done = done,
            pending = pending,
            totalCount = done.size + pendingCount,
            status = status
        )
    }

    val uiState: StateFlow<EnrichmentProgressUiState> = combine(
        enrichmentState,
        lyricsExportState,
    ) { enrichment, export ->
        enrichment.copy(
            isExportingLyrics = export.isExporting,
            lyricsExportMessage = export.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnrichmentProgressUiState())

    fun skipCurrent() {
        metadataRepository.skipCurrent()
    }

    fun stopEnrichment() {
        metadataRepository.stopEnrichment()
    }

    fun forceRestart() {
        metadataRepository.restartEnrichment()
    }

    fun exportSyncedLyrics() {
        if (lyricsExportState.value.isExporting) return
        viewModelScope.launch {
            lyricsExportState.value = LyricsExportState(isExporting = true)
            lyricsExportState.value = runCatching {
                metadataRepository.exportCachedSyncedLyrics()
            }.fold(
                onSuccess = { result ->
                    val message = if (result.syncedFound == 0) {
                        "No cached synchronized lyrics were found."
                    } else {
                        buildString {
                            append("Exported ${result.exported} of ${result.syncedFound} synchronized lyrics.")
                            if (result.skipped > 0) append(" ${result.skipped} skipped by storage access.")
                            if (result.failed > 0) append(" ${result.failed} failed.")
                        }
                    }
                    LyricsExportState(message = message)
                },
                onFailure = { error ->
                    LyricsExportState(message = "Lyrics export failed: ${error.message ?: "unknown error"}")
                },
            )
        }
    }

    private data class LyricsExportState(
        val isExporting: Boolean = false,
        val message: String? = null,
    )
}
