package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.MetadataInspectorItem
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import com.tanos.inami.common.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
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

    override val higherQualityCandidates: StateFlow<List<Song>> = MutableStateFlow(emptyList())
    override val inspectorItems: StateFlow<List<MetadataInspectorItem>> = MutableStateFlow(emptyList())

    override fun observeSongsNeedingEnrichment(limit: Int): Flow<List<Song>> =
        repository.observeSongsNeedingEnrichment(limit)

    override fun observeEnrichedSongs(limit: Int): Flow<List<Song>> =
        repository.observeEnrichedSongs(limit)

    override fun observeSongInfoCounts(kinds: Set<CustomProviderCategory>?): Flow<SongInfoCounts> =
        repository.observeSongInfoCounts(kinds)

    override fun observeSongInfoMisses(limit: Int): Flow<List<SongInfoMiss>> =
        repository.observeSongInfoMisses(limit)

    override val metadataFileApplyState: StateFlow<MetadataFileApplyState> = fileApplyController.state

    override fun enrich(kinds: Set<CustomProviderCategory>?) {
        repository.enrichMissing(kinds)
    }

    override fun retry() {
        repository.resumeEnrichment()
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

    override fun skipSong(songId: Long) {
        repository.skipSong(songId)
    }

    override fun enrichEverything(kinds: Set<CustomProviderCategory>?) {
        repository.enrichEverything(kinds)
    }

    override fun dismissEnrichmentRun() {
        repository.dismissEnrichmentRun()
    }

    override fun retryMisses() {
        repository.retryMisses()
    }

    override fun grantWriteAccess(treeUri: String) {
        fileApplyController.resumeAfterPermissionGrant()
    }

    override fun stopFileApply() = fileApplyController.stop()

    override fun dismissCompletedFileApply() {
        fileApplyController.dismissCompleted()
    }

    override fun close() {
    }
}
