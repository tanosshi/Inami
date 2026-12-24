package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.model.Song
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.providerCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class EnrichmentScope { IDLE, SINGLE, BATCH }

data class EnrichmentKind(
    val kind: CustomProviderCategory,
    val title: String,
    val enabledInSettings: Boolean,
    val included: Boolean,
)

data class EnrichmentProgressUiState(
    val done: List<Song> = emptyList(),
    val pending: List<Song> = emptyList(),
    val misses: List<SongInfoMiss> = emptyList(),
    val missCount: Int = 0,
    val backlogCount: Int = 0,
    val enrichedCount: Int = 0,
    val status: EnrichmentStatus = EnrichmentStatus.Idle,
    val run: EnrichmentRunSnapshot? = null,
    val logs: List<EnrichmentLogEntry> = emptyList(),
    val kinds: List<EnrichmentKind> = emptyList(),
) {
    val runTotal: Int
        get() = (status as? EnrichmentStatus.Processing)?.total?.takeIf { it > 0 }
            ?: run?.takeIf { it.isActive }?.totalSongs?.takeIf { it > 0 }
            ?: 0

    val runCompleted: Int
        get() = (status as? EnrichmentStatus.Processing)?.completed ?: run?.completedSongs ?: 0

    val scope: EnrichmentScope
        get() = when {
            status is EnrichmentStatus.Processing && runTotal <= 1 -> EnrichmentScope.SINGLE
            status is EnrichmentStatus.Processing || status is EnrichmentStatus.Waiting -> EnrichmentScope.BATCH
            run?.isActive == true && run.totalSongs > 1 -> EnrichmentScope.BATCH
            else -> EnrichmentScope.IDLE
        }

    val runCoversBacklog: Boolean
        get() = scope == EnrichmentScope.BATCH && runTotal - runCompleted >= backlogCount

    val canRun: Boolean
        get() = kinds.any { it.included && it.enabledInSettings }

    val hasSources: Boolean
        get() = kinds.any { it.enabledInSettings }
}

open class EnrichmentProgressViewModel @Inject constructor(
    private val metadataService: MetadataService,
    settings: Flow<AppSettings>,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    val metadataFileApplyState = metadataService.metadataFileApplyState

    val scanState: StateFlow<ScanState> = libraryRepository.observeScanState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanState.Idle)

    private val excludedKinds = MutableStateFlow<Set<CustomProviderCategory>>(emptySet())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val counts = excludedKinds.flatMapLatest { excluded ->
        metadataService.observeSongInfoCounts(CustomProviderCategory.entries.toSet() - excluded)
    }

    private val kinds = combine(settings, excludedKinds) { current, excluded ->
        val withSource = current.metadataEnricherOptions.mapTo(HashSet()) { it.providerCategory }
        current.customMetadataProviders.filter { it.enabled }.mapTo(withSource) { it.category }
        KINDS.map { (kind, title) ->
            EnrichmentKind(kind = kind, title = title, enabledInSettings = kind in withSource, included = kind !in excluded)
        }
    }

    private val library = combine(
        metadataService.observeSongsNeedingEnrichment(limit = 12),
        metadataService.observeEnrichedSongs(limit = 12),
        counts,
        metadataService.observeSongInfoMisses(),
    ) { pending, done, counts, misses ->
        EnrichmentProgressUiState(
            done = done,
            pending = pending,
            backlogCount = counts.missing,
            enrichedCount = counts.songs - counts.missing,
            misses = misses,
            missCount = counts.missed,
        )
    }

    val uiState: StateFlow<EnrichmentProgressUiState> = combine(
        library,
        kinds,
        metadataService.state,
        metadataService.enrichmentRun,
        metadataService.enrichmentLogs,
    ) { library, kinds, status, run, logs ->
        library.copy(kinds = kinds, status = status, run = run, logs = logs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnrichmentProgressUiState())

    fun setKindIncluded(kind: CustomProviderCategory, included: Boolean) {
        excludedKinds.update { if (included) it - kind else it + kind }
    }

    fun runSelected() {
        val excluded = excludedKinds.value
        metadataService.enrich(if (excluded.isEmpty()) null else CustomProviderCategory.entries.toSet() - excluded)
    }

    fun grantWriteAccess(treeUri: String) {
        viewModelScope.launch {
            libraryRepository.addSafTree(treeUri)
            metadataService.grantWriteAccess(treeUri)
        }
    }

    fun dismissCompletedFileApply() = metadataService.dismissCompletedFileApply()

    fun stopFileApply() = metadataService.stopFileApply()

    fun skipSong(songId: Long) = metadataService.skipSong(songId)

    fun pauseEnrichment() {
        metadataService.cancel()
    }

    fun endEnrichment() {
        metadataService.endEnrichment()
    }

    fun forceRestart() {
        metadataService.retry()
    }

    fun resetEntireQueue() {
        metadataService.enrichEverything()
    }

    fun retryAllFailed() {
        metadataService.retryMisses()
    }

    fun dismissEnrichmentResult() {
        metadataService.dismissEnrichmentRun()
    }

    private companion object {
        val KINDS = listOf(
            CustomProviderCategory.COVERS to "Covers",
            CustomProviderCategory.LYRICS to "Lyrics",
            CustomProviderCategory.TAGS to "Tags",
            CustomProviderCategory.ARTIST_COVERS to "Artist photos",
            CustomProviderCategory.COMMENTS to "Comments",
        )
    }
}
