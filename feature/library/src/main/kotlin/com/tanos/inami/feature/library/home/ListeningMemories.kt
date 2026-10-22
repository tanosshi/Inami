package com.tanos.inami.feature.library.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnThisDayMemories
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RediscoveryPick
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class MemorySong(val song: Song, val plays: Int)

@Immutable
data class OnThisDayYear(val year: Int, val songs: List<MemorySong>) {
    val plays: Int get() = songs.sumOf(MemorySong::plays)
}

@Immutable
data class OnThisDayUi(
    val date: LocalDate,
    val widened: Boolean,
    val years: List<OnThisDayYear>,
    val blendsLastFm: Boolean,
) {
    /** Every song once, newest year first, for playing or saving the whole memory. */
    val songs: List<Song> = years.flatMap { year -> year.songs.map(MemorySong::song) }.distinctBy(Song::id)
}

@Immutable
data class RediscoverItem(
    val song: Song,
    val plays: Long,
    val lastPlayedEpochSec: Long,
    val fromLastFm: Boolean,
    val inLibrary: Boolean = true,
)

internal fun HistoryTrack.toStreamSong(): Song = Song(
    id = songId,
    title = title,
    artist = artist,
    album = "",
    durationMs = durationMs,
    artworkUri = artworkUrl,
    sourceUri = sourceUrl.orEmpty(),
    source = SongSource.STREAM,
    streamSourceUrl = sourceUrl,
    streamSourceBackend = StreamSource.NEWPIPE,
)

sealed interface MemoriesEvent {
    data class Hidden(val songId: Long, val title: String) : MemoriesEvent
    data class Saved(val playlistName: String) : MemoriesEvent
    data class Failed(val message: String) : MemoriesEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListeningMemoriesViewModel @Inject constructor(
    private val memories: ListeningMemoriesRepository,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val bridge: LastFmLibraryBridge,
) : ViewModel() {
    private val refreshToken = MutableStateFlow(0)
    private val saving = MutableStateFlow(false)
    private val events = Channel<MemoriesEvent>(Channel.BUFFERED)
    val eventFlow: Flow<MemoriesEvent> = events.receiveAsFlow()
    val isSaving: StateFlow<Boolean> = saving

    /** The local date, re-emitted just after midnight so a screen left open moves on to the next day. */
    private val today: Flow<LocalDate> = flow {
        while (true) {
            val zone = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            emit(now.toLocalDate())
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
            delay(Duration.between(now, midnight).toMillis().coerceAtLeast(MIN_TICK_MS) + MIDNIGHT_SLACK_MS)
        }
    }.distinctUntilChanged()

    val onThisDay: StateFlow<UiState<OnThisDayUi>> = combine(today, refreshToken, ::Pair)
        .mapLatest { (date, _) -> resolveOnThisDay(memories.onThisDay(date, ZoneId.systemDefault())) }
        .flatMapLatest { resolved ->
            if (resolved == null) flowOf(UiState.Empty) else observeOnThisDay(resolved)
        }
        .catch { emit(UiState.Error(it.message ?: "Couldn't look back at this date")) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private var consumedRefresh = 0

    /**
     * The row stays as drawn until the user refreshes it here or redraws the Forgotten favourites playlist, or the
     * day turns; new plays or scrobbles only take out the songs that were just heard, they never redraw it.
     */
    private val rediscoveryPicks: Flow<List<RediscoveryPick>> = combine(
        today,
        refreshToken,
        memories.rediscoverGeneration,
    ) { _, token, _ -> token }
        .mapLatest { token ->
            memories.rediscoverSelection(System.currentTimeMillis() / 1_000L, reshuffle = token > consumedRefresh)
                .also { consumedRefresh = token }
        }
        .flatMapLatest { selection ->
            val songIds = selection.picks.map(RediscoveryPick::songId)
            memories.observeHistoryChanges().mapLatest {
                val heard = memories.playedSince(songIds, selection.pickedAtEpochSec)
                if (heard.isEmpty()) selection.picks else selection.picks.filterNot { it.songId in heard }
            }
        }
        .distinctUntilChanged()

    val rediscover: StateFlow<UiState<List<RediscoverItem>>> = combine(
        rediscoveryPicks,
        memories.observeHiddenRediscoveries(),
    ) { picks, hidden -> picks.filterNot { it.songId in hidden } }
        .flatMapLatest(::observeRediscover)
        .catch { emit(UiState.Error(it.message ?: "Couldn't find old favourites")) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    fun refresh() {
        refreshToken.value++
    }

    fun hide(item: RediscoverItem) {
        viewModelScope.launch {
            runCatching { memories.hideRediscovery(item.song.id) }
                .onSuccess { events.send(MemoriesEvent.Hidden(item.song.id, item.song.title)) }
                .onFailure { events.send(MemoriesEvent.Failed("Couldn't hide ${item.song.title}")) }
        }
    }

    fun undoHide(songId: Long) {
        viewModelScope.launch { runCatching { memories.unhideRediscovery(songId) } }
    }

    fun saveOnThisDay() {
        val memory = (onThisDay.value as? UiState.Content)?.data ?: return
        if (!saving.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val name = "On this day · ${memory.date.format(PlaylistDate)}"
                val playlistId = playlistRepository.createPlaylist(name)
                playlistRepository.addToPlaylist(playlistId, memory.songs.map(Song::id).filter { it > 0L })
                events.send(MemoriesEvent.Saved(name))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.send(MemoriesEvent.Failed("Couldn't save the playlist"))
            } finally {
                saving.value = false
            }
        }
    }

    private class ResolvedOnThisDay(
        val date: LocalDate,
        val widened: Boolean,
        val plays: List<YearPlay>,
        val blendsLastFm: Boolean,
        /** Scrobbled songs not in the library that can be streamed, keyed by their negative song id. */
        val streamed: Map<Long, Song> = emptyMap(),
    )

    private data class YearPlay(val songId: Long, val year: Int, val plays: Int)

    /**
     * Local plays plus scrobbles, one entry per song and year, the larger count wins. Scrobbles are looked at a few
     * per year in turn, so a busy recent year never crowds out the older ones; those not in the library are streamed.
     */
    private suspend fun resolveOnThisDay(memory: OnThisDayMemories): ResolvedOnThisDay? {
        if (memory.isEmpty) return null
        val merged = LinkedHashMap<Pair<Long, Int>, Int>()
        memory.local.forEach { merged.merge(it.songId to it.year, it.plays, ::maxOf) }
        var matchedScrobbles = 0
        val unmatched = ArrayList<com.tanos.inami.data.OnThisDayScrobble>()
        interleaveByYear(memory.lastFm).take(MAX_SCROBBLE_LOOKUPS).forEach { scrobble ->
            val song = bridge.findLocal(scrobble.title, scrobble.artist, LOCAL_MATCH_MINIMUM)
            if (song == null) {
                unmatched += scrobble
                return@forEach
            }
            matchedScrobbles++
            merged.merge(song.id to scrobble.year, scrobble.plays, ::maxOf)
        }
        val streamed = HashMap<Long, Song>()
        val wanted = unmatched.groupBy { it.year }.values.flatMap { it.take(MAX_STREAMED_PER_YEAR) }.take(MAX_STREAMED)
        if (wanted.isNotEmpty()) {
            val found = memories.streamable(wanted.map { HistoryTrack(it.title, it.artist) }).associateBy(HistoryTrack::key)
            wanted.forEach { scrobble ->
                val track = found[HistoryTrack(scrobble.title, scrobble.artist).key] ?: return@forEach
                streamed[track.songId] = track.toStreamSong()
                merged.merge(track.songId to scrobble.year, scrobble.plays, ::maxOf)
                matchedScrobbles++
            }
        }
        if (merged.isEmpty()) return null
        val plays = merged.map { (key, count) -> YearPlay(key.first, key.second, count) }
        return ResolvedOnThisDay(memory.date, memory.widened, plays, matchedScrobbles > 0, streamed)
    }

    private fun interleaveByYear(
        scrobbles: List<com.tanos.inami.data.OnThisDayScrobble>,
    ): List<com.tanos.inami.data.OnThisDayScrobble> {
        val byYear = scrobbles.groupBy { it.year }.toSortedMap(compareByDescending { it }).values.map { it.sortedByDescending { s -> s.plays } }
        val result = ArrayList<com.tanos.inami.data.OnThisDayScrobble>(scrobbles.size)
        var round = 0
        while (result.size < scrobbles.size) {
            byYear.forEach { year -> year.getOrNull(round)?.let(result::add) }
            round++
        }
        return result
    }

    private fun observeOnThisDay(resolved: ResolvedOnThisDay): Flow<UiState<OnThisDayUi>> {
        val libraryIds = resolved.plays.map(YearPlay::songId).filter { it !in resolved.streamed }.distinct()
        val librarySongs = if (libraryIds.isEmpty()) flowOf(emptyList()) else musicRepository.observeSongs(libraryIds)
        return librarySongs.map { songs ->
            val byId = songs.associateBy(Song::id) + resolved.streamed
            val years = resolved.plays
                .groupBy(YearPlay::year)
                .toSortedMap(compareByDescending { it })
                .mapNotNull { (year, plays) ->
                    val entries = plays
                        .sortedByDescending(YearPlay::plays)
                        .mapNotNull { play -> byId[play.songId]?.let { MemorySong(it, play.plays) } }
                        .take(MAX_SONGS_PER_YEAR)
                    entries.takeIf { it.isNotEmpty() }?.let { OnThisDayYear(year, it) }
                }
            if (years.isEmpty()) UiState.Empty else UiState.Content(OnThisDayUi(resolved.date, resolved.widened, years, resolved.blendsLastFm))
        }
    }

    private fun observeRediscover(picks: List<RediscoveryPick>): Flow<UiState<List<RediscoverItem>>> {
        if (picks.isEmpty()) return flowOf(UiState.Empty)
        val libraryIds = picks.filter { it.track == null }.map(RediscoveryPick::songId)
        val librarySongs = if (libraryIds.isEmpty()) flowOf(emptyList()) else musicRepository.observeSongs(libraryIds)
        return librarySongs.map { songs ->
            val byId = songs.associateBy(Song::id)
            val items = picks.mapNotNull { pick ->
                val song = pick.track?.toStreamSong() ?: byId[pick.songId] ?: return@mapNotNull null
                RediscoverItem(song, pick.plays, pick.lastPlayedEpochSec, pick.fromLastFm, inLibrary = pick.track == null)
            }
            if (items.isEmpty()) UiState.Empty else UiState.Content(items)
        }
    }


    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MIN_TICK_MS = 1_000L
        const val MIDNIGHT_SLACK_MS = 500L
        const val MAX_SCROBBLE_LOOKUPS = 60
        const val MAX_STREAMED_PER_YEAR = 3
        const val MAX_STREAMED = 18
        const val LOCAL_MATCH_MINIMUM = 0.85f
        const val MAX_SONGS_PER_YEAR = 25
        val PlaylistDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    }
}
