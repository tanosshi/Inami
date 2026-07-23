package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.model.Song
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.data.SettingsRepository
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
    val run: EnrichmentRunSnapshot? = null,
    val logs: List<EnrichmentLogEntry> = emptyList(),
    val retries: Map<Long, List<String>> = emptyMap(),
    val selectedOptions: Set<MetadataEnricherOption> = emptySet(),
    val enabledCustomProviderCount: Int = 0,
)

@HiltViewModel
class EnrichmentProgressViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
    private val metadataFileApplyController: MetadataFileApplyController,
    settingsRepository: SettingsRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    val metadataFileApplyState = metadataFileApplyController.state

    val scanState: StateFlow<ScanState> = libraryRepository.observeScanState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanState.Idle)

    private val enrichmentState = combine(
        metadataRepository.observeSongsNeedingEnrichment(),
        metadataRepository.observeEnrichedSongs(),
        metadataRepository.observeCountNeedingEnrichment(),
        metadataRepository.observeEnrichmentStatus(),
        settingsRepository.observeSettings(),
    ) { pending, done, pendingCount, status, settings ->
        EnrichmentProgressUiState(
            done = done,
            pending = pending,
            totalCount = done.size + pendingCount,
            status = status,
            selectedOptions = settings.metadataEnricherOptions,
            enabledCustomProviderCount = settings.customMetadataProviders.count { it.enabled },
        )
    }

    private val diagnostics = combine(
        metadataRepository.observeEnrichmentLogs(),
        metadataRepository.observeEnrichmentRetries(),
    ) { logs, retries -> logs to retries }

    val uiState: StateFlow<EnrichmentProgressUiState> = combine(
        enrichmentState,
        metadataRepository.observeEnrichmentRun(),
        diagnostics,
    ) { enrichment, run, diagnostics ->
        enrichment.copy(
            run = run,
            logs = diagnostics.first,
            retries = diagnostics.second,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnrichmentProgressUiState())

    fun grantWriteAccess(treeUri: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.addSafTree(treeUri) }
            metadataFileApplyController.resumeAfterPermissionGrant()
        }
    }

    fun dismissCompletedFileApply() = metadataFileApplyController.dismissCompleted()

    fun skipCurrent() {
        metadataRepository.skipCurrent()
    }

    fun stopEnrichment() {
        metadataRepository.stopEnrichment()
    }

    fun forceRestart() {
        metadataRepository.restartEnrichment()
    }

    fun resetEntireQueue() {
        viewModelScope.launch { metadataRepository.resetEnrichmentQueue() }
    }

    fun retryAllFailed() {
        viewModelScope.launch { metadataRepository.retryFailedEnrichment() }
    }

    fun dismissEnrichmentResult() {
        metadataRepository.dismissEnrichmentRun()
    }

}
