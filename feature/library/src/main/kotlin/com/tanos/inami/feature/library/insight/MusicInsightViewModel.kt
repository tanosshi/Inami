package com.tanos.inami.feature.library.insight

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicInsightRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.InsightSong
import com.tanos.inami.model.ListeningInsight
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * [insight] is the last good result and may belong to another range while [range] loads, so the screen keeps
 * its layout instead of flashing to a spinner on every switch. [loaded] holds every range read so far, older
 * ones kept until their refresh lands, so swiping between range pages shows real numbers instead of a placeholder.
 */
@Immutable
data class MusicInsightUiState(
    val range: InsightRange = InsightRange.WEEK,
    val insight: ListeningInsight? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val loaded: Map<InsightRange, ListeningInsight> = emptyMap(),
) {
    val showsCurrentRange: Boolean get() = insight?.range == range
}

sealed interface MusicInsightEvent {
    data class PlaylistSaved(val name: String, val playlistId: Long, val songCount: Int) : MusicInsightEvent
    data object PlaylistFailed : MusicInsightEvent
    data object NothingToSave : MusicInsightEvent
    data object NotInLibrary : MusicInsightEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MusicInsightViewModel @Inject constructor(
    private val repository: MusicInsightRepository,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val playerController: PlayerController,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val range = savedState.getStateFlow(KEY_RANGE, InsightRange.WEEK.name)
        .map { name -> InsightRange.entries.firstOrNull { it.name == name } ?: InsightRange.WEEK }
    private val retry = MutableStateFlow(0)

    // Touched only from the state pipeline, which runs on the main dispatcher one load at a time.
    private val cache = HashMap<InsightRange, ListeningInsight>()
    private val stale = HashMap<InsightRange, ListeningInsight>()
    private var cacheEventId = Long.MIN_VALUE
    private var lastGood: ListeningInsight? = null

    val state: StateFlow<MusicInsightUiState> = combine(range, repository.observeChanges(), retry) { range, eventId, _ ->
        range to eventId
    }.transformLatest { (range, eventId) ->
        if (eventId != cacheEventId) {
            stale.putAll(cache)
            cache.clear()
            cacheEventId = eventId
        }
        val cached = cache[range]
        if (cached != null) {
            lastGood = cached
            emit(MusicInsightUiState(range, cached, loading = false, loaded = snapshot()))
        } else {
            emit(MusicInsightUiState(range, lastGood, loading = true, loaded = snapshot()))
            try {
                val fresh = repository.insight(range)
                cache[range] = fresh
                lastGood = fresh
                emit(MusicInsightUiState(range, fresh, loading = false, loaded = snapshot()))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emit(MusicInsightUiState(range, lastGood, loading = false, failed = true, loaded = snapshot()))
                return@transformLatest
            }
        }
        val current = cache.getValue(range)
        for (neighbour in listOf(range.ordinal - 1, range.ordinal + 1)) {
            val next = InsightRange.entries.getOrNull(neighbour) ?: continue
            if (next in cache) continue
            val fresh = runCatching { repository.insight(next) }.getOrElse { if (it is CancellationException) throw it else null } ?: continue
            cache[next] = fresh
            emit(MusicInsightUiState(range, current, loading = false, loaded = snapshot()))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicInsightUiState())

    /** The saved range, readable before the first state emission so the range pager opens on the right page. */
    val initialRange: InsightRange
        get() = InsightRange.entries.firstOrNull { it.name == savedState.get<String>(KEY_RANGE) } ?: InsightRange.WEEK

    private fun snapshot(): Map<InsightRange, ListeningInsight> = stale + cache

    private val _savingPlaylist = MutableStateFlow(false)
    val savingPlaylist: StateFlow<Boolean> = _savingPlaylist.asStateFlow()

    private val _events = MutableSharedFlow<MusicInsightEvent>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<MusicInsightEvent> = _events

    fun selectRange(range: InsightRange) {
        savedState[KEY_RANGE] = range.name
    }

    fun retry() {
        retry.value++
    }

    fun play(song: InsightSong) {
        val songs = state.value.insight?.songs.orEmpty()
        if (song.libraryId == null) {
            _events.tryEmit(MusicInsightEvent.NotInLibrary)
            return
        }
        viewModelScope.launch {
            val ids = songs.mapNotNull { it.libraryId }
            val byId = runCatching { musicRepository.getSongs(ids) }.getOrDefault(emptyList()).associateBy { it.id }
            val queue = ids.mapNotNull(byId::get)
            val start = queue.indexOfFirst { it.id == song.libraryId }
            if (start < 0) {
                _events.tryEmit(MusicInsightEvent.NotInLibrary)
                return@launch
            }
            playerController.setQueue(queue.map { it.toSpec() }, start)
            playerController.play()
        }
    }

    fun saveTopSongs() {
        if (_savingPlaylist.value) return
        val range = state.value.range
        val insight = state.value.insight?.takeIf { it.range == range } ?: return
        _savingPlaylist.value = true
        viewModelScope.launch {
            try {
                val ids = repository.topLibrarySongIds(range, PLAYLIST_SIZE)
                if (ids.isEmpty()) {
                    _events.emit(MusicInsightEvent.NothingToSave)
                    return@launch
                }
                val name = playlistName(insight)
                val playlistId = playlistRepository.createPlaylist(name)
                playlistRepository.addToPlaylist(playlistId, ids)
                _events.emit(MusicInsightEvent.PlaylistSaved(name, playlistId, ids.size))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _events.emit(MusicInsightEvent.PlaylistFailed)
            } finally {
                _savingPlaylist.value = false
            }
        }
    }

    private fun playlistName(insight: ListeningInsight): String {
        val first = insight.window.firstDay
        val suffix = when (insight.range) {
            InsightRange.WEEK -> first?.let { "week of ${it.format(DateTimeFormatter.ofPattern("d MMM"))}" }
            InsightRange.MONTH -> first?.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            InsightRange.YEAR -> first?.year?.toString()
            InsightRange.ALL_TIME -> null
        } ?: "all time"
        return "Top songs · $suffix"
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        album = album,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
        durationMs = durationMs,
    )

    private companion object {
        const val KEY_RANGE = "insightRange"
        const val PLAYLIST_SIZE = 50
    }
}
