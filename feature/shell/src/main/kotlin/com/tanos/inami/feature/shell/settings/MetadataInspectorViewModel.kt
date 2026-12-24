package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.MetadataInspectorSummary
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MetadataInspectorSelection(
    val songId: Long,
    val result: MetadataResult?,
)

data class MetadataInspectorState(
    val refreshingIds: Set<Long> = emptySet(),
    val verboseLog: List<String> = emptyList(),
    val currentlyProcessing: String? = null,
    val isRefreshingAll: Boolean = false,
    val selection: MetadataInspectorSelection? = null,
)

@HiltViewModel
class MetadataInspectorViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    val summaries: Flow<PagingData<MetadataInspectorSummary>> =
        metadataRepository.metadataInspectorSummaries().cachedIn(viewModelScope)

    private val refreshing = MutableStateFlow<Set<Long>>(emptySet())
    private val log = MutableStateFlow<List<String>>(emptyList())
    private val processing = MutableStateFlow<String?>(null)
    private val refreshingAll = metadataRepository.observeEnrichmentRun()
        .map { it?.isActive == true && it.request?.mode == EnrichmentMode.EVERYTHING }
        .distinctUntilChanged()
    private val selection = MutableStateFlow<MetadataInspectorSelection?>(null)
    private val _state = MutableStateFlow(MetadataInspectorState())
    val state: StateFlow<MetadataInspectorState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(refreshing, log, processing, refreshingAll, selection) {
                    refreshingIds, logLines, current, all, selected ->
                MetadataInspectorState(
                    refreshingIds = refreshingIds,
                    verboseLog = logLines,
                    currentlyProcessing = current,
                    isRefreshingAll = all,
                    selection = selected,
                )
            }.collect(_state)
        }
    }

    fun openDetails(songId: Long) {
        viewModelScope.launch {
            selection.value = MetadataInspectorSelection(
                songId = songId,
                result = metadataRepository.cachedMetadata(songId),
            )
        }
    }

    fun closeDetails() {
        selection.value = null
    }

    fun refresh(songId: Long) {
        viewModelScope.launch {
            val song = musicRepository.getSong(songId) ?: return@launch
            refreshOne(song)
        }
    }

    fun refreshAll() {
        metadataRepository.enrichEverything()
        appendLog("Looking up every song again. Song info shows the progress.")
    }

    private suspend fun refreshOne(song: Song) {
        refreshing.update { it + song.id }
        processing.value = "${song.title} - ${song.artist}"
        appendLog("Fetching: ${song.title} - ${song.artist}")
        val input = MetadataInput(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
            sourceUrl = song.streamSourceUrl,
        )
        runCatching { metadataRepository.enrich(song.id, input, refetch = CustomProviderCategory.entries.toSet()) }
            .onSuccess { (result, _) ->
                if (selection.value?.songId == song.id) {
                    selection.value = MetadataInspectorSelection(song.id, result)
                }
                appendLog("Done: ${song.title}")
            }
            .onFailure { error ->
                appendLog("Failed: ${song.title} (${error.userMessage ?: "Could not refresh metadata"})")
            }
        refreshing.update { it - song.id }
        processing.value = null
    }

    private fun appendLog(line: String) {
        log.update { (it + line).takeLast(MAX_LOG_LINES) }
    }

    fun clearLog() {
        log.value = emptyList()
    }

    private companion object {
        const val MAX_LOG_LINES = 200
    }
}
