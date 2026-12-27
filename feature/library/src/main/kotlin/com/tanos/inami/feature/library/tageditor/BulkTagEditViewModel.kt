package com.tanos.inami.feature.library.tageditor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.FileWriteRequest
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SharedTagChange
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the chosen songs say now, as one line per field. */
internal data class BulkTagSummary(val artist: String, val album: String, val genres: String, val year: String)

internal fun bulkTagSummary(songs: List<Song>): BulkTagSummary {
    fun line(values: List<String>): String {
        val distinct = values.filter(String::isNotBlank).distinct()
        return when (distinct.size) {
            0 -> "Now empty"
            1 -> if (values.any(String::isBlank)) "Now ${distinct.single()}, or empty" else "Now ${distinct.single()}"
            else -> "Now ${distinct.size} different ones"
        }
    }
    return BulkTagSummary(
        artist = line(songs.map(Song::artist)),
        album = line(songs.map(Song::album)),
        genres = line(songs.map { it.genres.joinToString(", ") }),
        year = line(songs.map { song -> song.year.takeIf { it > 0 }?.toString().orEmpty() }),
    )
}

/** Null when nothing was typed or the year isn't one. */
internal fun sharedTagChange(artist: String, album: String, genres: String, year: String): SharedTagChange? {
    if (!isUsableYear(year)) return null
    return SharedTagChange(
        artist = artist.trim().ifEmpty { null },
        album = album.trim().ifEmpty { null },
        genres = genres.split(',', ';').map(String::trim).filter(String::isNotEmpty).joinToString(", ").ifEmpty { null },
        year = year.toIntOrNull(),
    ).takeUnless(SharedTagChange::isEmpty)
}

internal fun isUsableYear(year: String): Boolean = year.isEmpty() || (year.length == 4 && year.toInt() > 0)

@HiltViewModel
class BulkTagEditViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadata: MetadataService,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val _summary = MutableStateFlow<BulkTagSummary?>(null)
    internal val summary: StateFlow<BulkTagSummary?> = _summary.asStateFlow()
    private var loadJob: Job? = null

    val phase: StateFlow<MetadataFileApplyPhase> = metadata.metadataFileApplyState
        .map { it.phase }
        .stateIn(viewModelScope, SharingStarted.Eagerly, metadata.metadataFileApplyState.value.phase)

    fun load(songIds: Set<Long>) {
        loadJob?.cancel()
        _summary.value = null
        loadJob = viewModelScope.launch {
            _summary.value = withContext(defaultDispatcher) { bulkTagSummary(musicRepository.getSongs(songIds.toList())) }
        }
    }

    fun start(songIds: Set<Long>, change: SharedTagChange) {
        metadata.dismissCompletedFileApply()
        metadata.applyToFiles(FileWriteRequest(keepOldInfo = false, change = change, songIds = songIds.toList()))
    }

    fun goOn() = metadata.continueFileApply()

    fun stop() = metadata.stopFileApply()

    fun dismissResult() = metadata.dismissCompletedFileApply()
}
