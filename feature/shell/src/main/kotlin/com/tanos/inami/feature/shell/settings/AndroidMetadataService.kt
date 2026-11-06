package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.MetadataInspectorItem
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.common.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidMetadataService @Inject constructor(
    private val repository: MetadataRepository,
    private val fileApplyController: MetadataFileApplyController,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : MetadataService {

    override val state: StateFlow<EnrichmentStatus> = repository.observeEnrichmentStatus()
        .stateIn(applicationScope, SharingStarted.Eagerly, EnrichmentStatus.Idle)

    override val enrichmentRun: Flow<EnrichmentRunSnapshot?> = repository.observeEnrichmentRun()
    override val enrichmentLogs: Flow<List<EnrichmentLogEntry>> = repository.observeEnrichmentLogs()
    override val enrichmentRetries: Flow<Map<Long, List<String>>> = repository.observeEnrichmentRetries()

    override val higherQualityCandidates: StateFlow<List<Song>> = MutableStateFlow(emptyList())
    override val inspectorItems: StateFlow<List<MetadataInspectorItem>> = MutableStateFlow(emptyList())

    override fun observeSongsNeedingEnrichment(limit: Int): Flow<List<Song>> =
        repository.observeSongsNeedingEnrichment(limit)

    override fun observeEnrichedSongs(limit: Int): Flow<List<Song>> =
        repository.observeEnrichedSongs(limit)

    override fun observeCountNeedingEnrichment(): Flow<Int> =
        repository.observeCountNeedingEnrichment()

    override fun observeCountEnrichedSongs(): Flow<Int> =
        repository.observeCountEnrichedSongs()

    override fun observeSongsById(ids: Set<Long>): Flow<List<Song>> =
        repository.observeSongsById(ids)

    override val metadataFileApplyState: StateFlow<MetadataFileApplyState> = fileApplyController.state

    override fun enrich(settings: AppSettings, categories: Set<MetadataEnricherOption>) {
        repository.triggerEnrichment()
    }

    override fun retry() {
        repository.restartEnrichment()
    }

    override fun cancel() {
        repository.stopEnrichment()
    }

    override fun endEnrichment() {
        repository.endEnrichment()
    }

    override fun applyToFiles() {
        fileApplyController.start()
    }

    override fun scanHigherQuality() {
        // Not implemented on Android yet
    }

    override fun refreshInspector() {
        // Not implemented on Android yet
    }

    override fun skipCurrent() {
        repository.skipCurrent()
    }

    override fun restartEnrichment() {
        repository.restartEnrichment()
    }

    override suspend fun resetEnrichmentQueue() {
        repository.resetEnrichmentQueue()
    }

    override fun dismissEnrichmentRun() {
        repository.dismissEnrichmentRun()
    }

    override fun retryFailedEnrichment() {
        applicationScope.launch {
            repository.retryFailedEnrichment()
        }
    }

    override fun grantWriteAccess(treeUri: String) {
        fileApplyController.resumeAfterPermissionGrant()
    }

    override fun dismissCompletedFileApply() {
        fileApplyController.dismissCompleted()
    }

    override fun close() {
        // No-op
    }
}
