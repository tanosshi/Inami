package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.ScanState
import com.tanos.inami.model.Song
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.AppSettings
import com.tanos.inami.data.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EnrichmentProgressUiState(
    val done: List<Song> = emptyList(),
    val pending: List<Song> = emptyList(),
    val retrySongs: List<Pair<Song, List<String>>> = emptyList(),
    val totalCount: Int = 0,
    val status: EnrichmentStatus = EnrichmentStatus.Idle,
    val run: EnrichmentRunSnapshot? = null,
    val logs: List<EnrichmentLogEntry> = emptyList(),
    val retries: Map<Long, List<String>> = emptyMap(),
    val selectedOptions: Set<MetadataEnricherOption> = emptySet(),
    val enabledCustomProviderCount: Int = 0,
)

open class EnrichmentProgressViewModel @Inject constructor(
    private val metadataService: MetadataService,
    settings: Flow<AppSettings>,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    val metadataFileApplyState = metadataService.metadataFileApplyState

    val scanState: StateFlow<ScanState> = libraryRepository.observeScanState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanState.Idle)

    private val baseState = combine(
        metadataService.observeSongsNeedingEnrichment(limit = 12),
        metadataService.observeEnrichedSongs(limit = 12),
        metadataService.observeCountNeedingEnrichment(),
        metadataService.observeCountEnrichedSongs(),
        combine(metadataService.state, settings) { s, st -> s to st }
    ) { pending, done, pendingCount, doneCount, extra ->
        val (status, settingsValue) = extra
        EnrichmentProgressUiState(
            done = done,
            pending = pending,
            totalCount = doneCount + pendingCount,
            status = status,
            selectedOptions = settingsValue.metadataEnricherOptions,
            enabledCustomProviderCount = settingsValue.customMetadataProviders.count { it.enabled },
        )
    }

    private val diagnostics = combine(
        metadataService.enrichmentLogs,
        metadataService.enrichmentRetries,
    ) { logs, retries -> logs to retries }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val retryDetails = metadataService.enrichmentRetries.flatMapLatest { retries ->
        if (retries.isEmpty()) flowOf(emptyList<Pair<Song, List<String>>>())
        else metadataService.observeSongsById(retries.keys).map { songs ->
            songs.mapNotNull { song -> retries[song.id]?.let { song to it } }
        }
    }

    val uiState: StateFlow<EnrichmentProgressUiState> = combine(
        baseState,
        metadataService.enrichmentRun,
        diagnostics,
        retryDetails,
    ) { base, run, diag, retries ->
        base.copy(
            run = run,
            logs = diag.first,
            retries = diag.second,
            retrySongs = retries,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnrichmentProgressUiState())

    fun grantWriteAccess(treeUri: String) {
        viewModelScope.launch {
            libraryRepository.addSafTree(treeUri)
            metadataService.grantWriteAccess(treeUri)
        }
    }

    fun dismissCompletedFileApply() = metadataService.dismissCompletedFileApply()

    fun skipCurrent() {
        metadataService.skipCurrent()
    }

    fun stopEnrichment() {
        metadataService.cancel()
    }

    fun forceRestart() {
        metadataService.retry()
    }

    fun resetEntireQueue() {
        viewModelScope.launch { metadataService.resetEnrichmentQueue() }
    }

    fun retryAllFailed() {
        viewModelScope.launch { metadataService.retryFailedEnrichment() }
    }

    fun dismissEnrichmentResult() {
        metadataService.dismissEnrichmentRun()
    }

}
