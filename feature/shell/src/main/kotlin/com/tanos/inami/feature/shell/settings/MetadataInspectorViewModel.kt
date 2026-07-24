package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MetadataFieldStatus(
    val label: String,
    val present: Boolean,
    val value: String,
)

data class MetadataInspectorRow(
    val song: Song,
    val result: MetadataResult?,
    val isRefreshing: Boolean,
)

data class MetadataInspectorState(
    val rows: List<MetadataInspectorRow> = emptyList(),
    val verboseLog: List<String> = emptyList(),
    val currentlyProcessing: String? = null,
    val isRefreshingAll: Boolean = false,
)

@HiltViewModel
class MetadataInspectorViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    private val refreshing = MutableStateFlow<Set<Long>>(emptySet())
    private val log = MutableStateFlow<List<String>>(emptyList())
    private val processing = MutableStateFlow<String?>(null)
    private val refreshingAll = MutableStateFlow(false)
    private val results = MutableStateFlow<Map<Long, MetadataResult?>>(emptyMap())

    private val _state = MutableStateFlow(MetadataInspectorState())
    val state: StateFlow<MetadataInspectorState> = _state.asStateFlow()

    private val songs: StateFlow<List<Song>> = musicRepository.observeSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            combine(
                songs,
                results,
                refreshing,
                log,
                processing,
            ) { songList, resultMap, refreshingSet, logLines, current ->
                MetadataInspectorState(
                    rows = songList.map { song ->
                        MetadataInspectorRow(
                            song = song,
                            result = resultMap[song.id],
                            isRefreshing = song.id in refreshingSet,
                        )
                    },
                    verboseLog = logLines,
                    currentlyProcessing = current,
                    isRefreshingAll = refreshingAll.value,
                )
            }.collect { snapshot ->
                _state.value = snapshot.copy(isRefreshingAll = refreshingAll.value)
            }
        }
        viewModelScope.launch {
            songs.collect { songList ->
                songList.forEach { song -> observeSong(song.id) }
            }
        }
    }

    private val observed = mutableSetOf<Long>()

    private fun observeSong(songId: Long) {
        if (!observed.add(songId)) return
        viewModelScope.launch {
            metadataRepository.observe(songId).collect { result ->
                results.update { it + (songId to result) }
            }
        }
    }

    fun refresh(songId: Long) {
        val song = songs.value.firstOrNull { it.id == songId } ?: return
        viewModelScope.launch { refreshOne(song) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            refreshingAll.value = true
            appendLog("Refreshing the whole library...")
            songs.value.forEach { song -> refreshOne(song) }
            refreshingAll.value = false
            appendLog("Library refresh complete.")
        }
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
        runCatching { metadataRepository.enrich(song.id, input) }
            .onSuccess { (result, _) ->
                results.update { it + (song.id to result) }
                result.sources.forEach { appendLog("  source: $it") }
                result.notes.forEach { appendLog("  note: $it") }
                appendLog("Done: ${song.title}")
            }
            .onFailure { e ->
                appendLog("Failed: ${song.title} (${e.userMessage ?: "Could not refresh metadata"})")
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

    companion object {
        private const val MAX_LOG_LINES = 200
    }
}

fun MetadataResult?.fieldStatuses(): List<MetadataFieldStatus> {
    if (this == null) return emptyList()
    return listOf(
        MetadataFieldStatus("Artwork", !artworkUrl.isNullOrBlank(), if (artworkUrl.isNullOrBlank()) "missing" else "present"),
        MetadataFieldStatus("Lyrics", !lyrics.isNullOrBlank(), if (lyrics.isNullOrBlank()) "missing" else "present"),
        MetadataFieldStatus("Album", !album.isNullOrBlank(), album.orEmpty()),
        MetadataFieldStatus("Release date", !releaseDate.isNullOrBlank(), releaseDate.orEmpty()),
        MetadataFieldStatus("Genres", genres.isNotEmpty(), genres.joinToString(", ")),
        MetadataFieldStatus("Artist MBID", !artistMbid.isNullOrBlank(), artistMbid.orEmpty()),
        MetadataFieldStatus("Artist country", !artistCountry.isNullOrBlank(), artistCountry.orEmpty()),
        MetadataFieldStatus("Listeners", listeners != null, listeners?.toString().orEmpty()),
        MetadataFieldStatus("Popularity", popularity != null, popularity?.let { "%.1f".format(it) }.orEmpty()),
        MetadataFieldStatus("Artist image", !artistImageUrl.isNullOrBlank(), artistImageSource.orEmpty()),
        MetadataFieldStatus("Wikidata", !wikidataId.isNullOrBlank(), wikidataId.orEmpty()),
        MetadataFieldStatus("Tumblr", !tumblrUrl.isNullOrBlank(), tumblrUrl.orEmpty()),
        MetadataFieldStatus("Bandcamp", !bandcampUrl.isNullOrBlank(), bandcampUrl.orEmpty()),
        MetadataFieldStatus("Comments", comments.isNotEmpty(), comments.size.toString()),
        MetadataFieldStatus(
            "Normal track duration",
            normalTrackDurationMs != null,
            normalTrackDurationMs?.let { "${it / 1_000}s" }.orEmpty(),
        ),
    )
}
