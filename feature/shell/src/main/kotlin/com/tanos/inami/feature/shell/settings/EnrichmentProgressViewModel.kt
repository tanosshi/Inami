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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class EnrichmentScope { IDLE, SINGLE, BATCH }

data class EnrichmentKind(val prefix: String, val title: String, val enabledInSettings: Boolean, val included: Boolean)

data class EnrichmentProgressUiState(
    val done: List<Song> = emptyList(),
    val pending: List<Song> = emptyList(),
    val retrySongs: List<Pair<Song, List<String>>> = emptyList(),
    val totalCount: Int = 0,
    val backlogCount: Int = 0,
    val enrichedCount: Int = 0,
    val status: EnrichmentStatus = EnrichmentStatus.Idle,
    val run: EnrichmentRunSnapshot? = null,
    val logs: List<EnrichmentLogEntry> = emptyList(),
    val retries: Map<Long, List<String>> = emptyMap(),
    val selectedOptions: Set<MetadataEnricherOption> = emptySet(),
    val enabledCustomProviderCount: Int = 0,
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
        get() = kinds.any { it.included && it.enabledInSettings } || enabledCustomProviderCount > 0
}

open class EnrichmentProgressViewModel @Inject constructor(
    private val metadataService: MetadataService,
    settings: Flow<AppSettings>,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    val metadataFileApplyState = metadataService.metadataFileApplyState

    val scanState: StateFlow<ScanState> = libraryRepository.observeScanState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanState.Idle)

    private val excludedKinds = MutableStateFlow<Set<String>>(emptySet())

    private val latestSettings: StateFlow<AppSettings?> = settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val baseState = combine(
        metadataService.observeSongsNeedingEnrichment(limit = 12),
        metadataService.observeEnrichedSongs(limit = 12),
        metadataService.observeCountNeedingEnrichment(),
        metadataService.observeCountEnrichedSongs(),
        combine(metadataService.state, settings, excludedKinds) { s, st, excluded -> Triple(s, st, excluded) },
    ) { pending, done, pendingCount, doneCount, extra ->
        val (status, settingsValue, excluded) = extra
        EnrichmentProgressUiState(
            done = done,
            pending = pending,
            totalCount = doneCount + pendingCount,
            backlogCount = pendingCount,
            enrichedCount = doneCount,
            status = status,
            selectedOptions = settingsValue.metadataEnricherOptions,
            enabledCustomProviderCount = settingsValue.customMetadataProviders.count { it.enabled },
            kinds = KINDS.map { (prefix, title) ->
                EnrichmentKind(
                    prefix = prefix,
                    title = title,
                    enabledInSettings = settingsValue.metadataEnricherOptions.any { it.name.startsWith(prefix) },
                    included = prefix !in excluded,
                )
            },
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

    fun setKindIncluded(prefix: String, included: Boolean) {
        excludedKinds.update { if (included) it - prefix else it + prefix }
    }

    fun runSelected() {
        val settings = latestSettings.value ?: return metadataService.retry()
        val excluded = excludedKinds.value
        val options = settings.metadataEnricherOptions.filterTo(HashSet()) { option -> excluded.none(option.name::startsWith) }
        metadataService.enrich(settings, options)
    }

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
        viewModelScope.launch { metadataService.resetEnrichmentQueue() }
    }

    fun retryAllFailed() {
        viewModelScope.launch { metadataService.retryFailedEnrichment() }
    }

    fun dismissEnrichmentResult() {
        metadataService.dismissEnrichmentRun()
    }

    private companion object {
        val KINDS = listOf(
            "COVERS_" to "Covers",
            "LYRICS_" to "Lyrics",
            "TAGS_" to "Tags",
            "ARTIST_IMAGES_" to "Artist photos",
            "COMMENTS_" to "Comments",
        )
    }
}
