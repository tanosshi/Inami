package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class EnrichmentProgressUiState(
    val done: List<Song> = emptyList(),
    val pending: List<Song> = emptyList(),
    val totalCount: Int = 0,
    val status: EnrichmentStatus = EnrichmentStatus.Idle,
)

@HiltViewModel
class EnrichmentProgressViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    val uiState: StateFlow<EnrichmentProgressUiState> = combine(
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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnrichmentProgressUiState())

    fun skipCurrent() {
        metadataRepository.skipCurrent()
    }

    fun forceRestart() {
        metadataRepository.restartEnrichment()
    }
}
