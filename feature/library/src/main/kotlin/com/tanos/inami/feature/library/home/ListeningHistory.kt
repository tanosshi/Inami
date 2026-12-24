package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.notInLibraryMessage
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.model.LastFmPeriod
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.LastFmTrackPlayCount
import dagger.Lazy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.tanos.inami.data.ListeningHistorySource
import com.tanos.inami.data.PlayerController
import com.tanos.inami.feature.library.browse.LibraryFilterMode
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.RecentPlay
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class ListeningHistoryMode {
    RECENTLY_PLAYED,
    MOST_PLAYED,
}

enum class HistorySource(val label: String) {
    ALL("All"),
    DEVICE("This device"),
    LAST_FM("Last.fm"),
}

data class HistoryEntryUi(
    val stableKey: String,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val artwork: String?,
    val trailingInfo: String,
    val isCurrentItem: Boolean = false,
    val isPlayingNow: Boolean = false,
    val playCount: Int? = null,
    val playedAtMillis: Long? = null,
    val fromLastFm: Boolean = false,
)

data class ListeningHistoryUiState(
    val mode: ListeningHistoryMode = ListeningHistoryMode.RECENTLY_PLAYED,
    val items: List<HistoryEntryUi> = emptyList(),
    val selectedDate: LocalDate? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val activeSort: LibrarySortFilterState = defaultHistorySort(ListeningHistoryMode.RECENTLY_PLAYED),
    val highlightedKey: String? = null,
    val userMessage: String? = null,
    val lastFmAvailable: Boolean = false,
    val source: HistorySource = HistorySource.ALL,
    val resolvingKey: String? = null,
)

data class EpochRange(
    val startInclusiveSec: Long,
    val endExclusiveSec: Long,
)

internal fun localDateEpochRange(
    date: LocalDate,
    zoneId: ZoneId = ZoneId.systemDefault(),
): EpochRange = EpochRange(
    startInclusiveSec = date.atStartOfDay(zoneId).toEpochSecond(),
    endExclusiveSec = date.plusDays(1).atStartOfDay(zoneId).toEpochSecond(),
)

internal fun isSelectableHistoryDate(
    date: LocalDate,
    today: LocalDate = LocalDate.now(),
): Boolean = !date.isAfter(today)

internal fun defaultHistorySort(mode: ListeningHistoryMode): LibrarySortFilterState =
    LibrarySortFilterState(
        field = when (mode) {
            ListeningHistoryMode.RECENTLY_PLAYED -> LibrarySortField.LAST_PLAYED
            ListeningHistoryMode.MOST_PLAYED -> LibrarySortField.MOST_PLAYED
        },
        direction = LibrarySortDirection.DESCENDING,
    )

internal fun sortedHistoryEntries(
    entries: List<HistoryEntryUi>,
    sort: LibrarySortFilterState,
): List<HistoryEntryUi> {
    val comparator = when (sort.field) {
        LibrarySortField.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER, HistoryEntryUi::title)
        LibrarySortField.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER, HistoryEntryUi::artist)
        LibrarySortField.ALBUM -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.album.orEmpty() }
        LibrarySortField.MOST_PLAYED -> compareBy<HistoryEntryUi> { it.playCount ?: 0 }
        else -> compareBy<HistoryEntryUi> { it.playedAtMillis ?: 0L }
    }.thenBy { it.stableKey }
    return entries.sortedWith(
        if (sort.direction == LibrarySortDirection.DESCENDING) comparator.reversed() else comparator,
    )
}

private data class HistoryQuery(
    val mode: ListeningHistoryMode,
    val selectedDate: LocalDate?,
    val sort: LibrarySortFilterState,
    val refreshToken: Int,
    val source: HistorySource = HistorySource.ALL,
    val lastFm: Boolean = false,
)

private fun LibrarySortFilterState.withoutFilters() =
    copy(filters = emptySet(), filterMode = LibraryFilterMode.AND)

private val HistoryQuery.cacheKey get() = Triple(mode, source, selectedDate)

private data class HistoryLoadResult(
    val query: HistoryQuery,
    val items: List<HistoryEntryUi>,
    val isLoading: Boolean,
    val errorMessage: String?,
)

private data class PlaybackMarker(val songId: Long?, val isPlaying: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListeningHistoryViewModel @Inject constructor(
    private val history: ListeningHistorySource,
    private val musicRepository: MusicRepository,
    playerController: PlayerController,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    settingsRepository: SettingsRepository,
    private val bridge: LastFmLibraryBridge,
    favoritesRepository: FavoritesRepository,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val mode = MutableStateFlow(ListeningHistoryMode.RECENTLY_PLAYED)
    private val selectedDate = MutableStateFlow<LocalDate?>(null)
    private val sort = MutableStateFlow(defaultHistorySort(ListeningHistoryMode.RECENTLY_PLAYED))
    private val source = MutableStateFlow(HistorySource.ALL)
    private val refreshToken = MutableStateFlow(0)
    private val highlightedKey = MutableStateFlow<String?>(null)
    private val userMessage = MutableStateFlow<String?>(null)
    private val resolvingKey = MutableStateFlow<String?>(null)
    private val cachedItems = mutableMapOf<Triple<ListeningHistoryMode, HistorySource, LocalDate?>, List<HistoryEntryUi>>()
    private val playEvents = Channel<Long>(Channel.BUFFERED)
    val localPlayRequests: Flow<Long> = playEvents.receiveAsFlow()

    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository: Deferred<LastFmRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }

    /** Which history screens may show Last.fm data right now. */
    // Another device's history never mixes in this phone's Last.fm scrobbles, which play from this phone's library.
    private val lastFmModes: Flow<Set<ListeningHistoryMode>> = combine(
        flow { emitAll(lastFmRepository.await().observeProfile()) }.map { it.isLoggedIn },
        settingsRepository.observeSettings(),
        history.isOtherDevice,
    ) { connected, settings, otherDevice ->
        if (otherDevice || !connected || !settings.networking.lastFmTrackingEnabled || settings.networking.isOffline) {
            emptySet()
        } else {
            buildSet {
                if (settings.lastFm.shows(LastFmSurface.RECENTLY_PLAYED)) add(ListeningHistoryMode.RECENTLY_PLAYED)
                if (settings.lastFm.shows(LastFmSurface.MOST_PLAYED)) add(ListeningHistoryMode.MOST_PLAYED)
            }
        }
    }.distinctUntilChanged()

    private val query = combine(
        // Filters only narrow the loaded list, so changing them must not load it again.
        combine(mode, selectedDate, sort.map { it.withoutFilters() }, refreshToken, ::QueryBase),
        source,
        lastFmModes,
    ) { base, source, lastFmModes ->
        val lastFm = base.mode in lastFmModes
        HistoryQuery(base.mode, base.date, base.sort, base.token, if (lastFm) source else HistorySource.DEVICE, lastFm)
    }.distinctUntilChanged()

    private val filter = sort
        .map { HistoryFilter(it.filters, it.filterMode) }
        .distinctUntilChanged()
        .flatMapLatest { chosen ->
            if (LibraryFilterOption.LIKED in chosen.options) {
                favoritesRepository.observeFavorites().map { chosen.copy(likedIds = it) }
            } else {
                flowOf(chosen)
            }
        }

    private val loadResult = combine(query.flatMapLatest(::observeQuery), filter) { loaded, filter ->
        loaded.copy(
            query = loaded.query.copy(
                sort = loaded.query.sort.copy(filters = filter.options, filterMode = filter.mode),
            ),
            items = filteredHistoryEntries(loaded.items, filter),
        )
    }
    private val playback = playerController.state
        .map { PlaybackMarker(it.currentSong?.id, it.isPlaying) }
        .distinctUntilChanged()

    val state: StateFlow<ListeningHistoryUiState> = combine(
        loadResult,
        combine(highlightedKey, userMessage, resolvingKey, ::Triple),
        playback,
    ) { loaded, (highlighted, message, resolving), playback ->
        ListeningHistoryUiState(
            mode = loaded.query.mode,
            items = loaded.items.map { entry ->
                val isCurrentItem = !entry.fromLastFm && playback.songId == entry.songId
                entry.copy(
                    isCurrentItem = isCurrentItem,
                    isPlayingNow = playback.isPlaying && isCurrentItem,
                )
            },
            selectedDate = loaded.query.selectedDate,
            isLoading = loaded.isLoading,
            errorMessage = loaded.errorMessage,
            activeSort = loaded.query.sort,
            highlightedKey = highlighted,
            userMessage = message,
            lastFmAvailable = loaded.query.lastFm,
            source = loaded.query.source,
            resolvingKey = resolving,
        )
    }.flowOn(defaultDispatcher).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ListeningHistoryUiState(),
    )

    fun setMode(newMode: ListeningHistoryMode) {
        if (mode.value == newMode) return
        mode.value = newMode
        selectedDate.value = null
        sort.value = defaultHistorySort(newMode)
        highlightedKey.value = null
    }

    fun setSource(newSource: HistorySource) {
        source.value = newSource
        highlightedKey.value = null
    }

    fun applySort(newSort: LibrarySortFilterState) {
        sort.value = newSort
        highlightedKey.value = null
    }

    fun clearFilters() {
        sort.update { it.withoutFilters() }
        highlightedKey.value = null
    }

    fun selectDate(date: LocalDate): Boolean {
        if (!isSelectableHistoryDate(date)) return false
        selectedDate.value = date
        highlightedKey.value = null
        return true
    }

    fun clearDate() {
        selectedDate.value = null
        highlightedKey.value = null
    }

    fun retry() = refreshToken.update(Int::inc)

    fun chooseRandom() {
        val eligible = state.value.items
        if (eligible.isEmpty()) {
            userMessage.value = "No songs available"
            return
        }
        highlightedKey.value = eligible.random().stableKey
    }

    fun clearHighlight(key: String) {
        highlightedKey.compareAndSet(key, null)
    }

    fun clearUserMessage() {
        userMessage.value = null
    }

    /** Plays a scrobble: the library copy when there is one, otherwise an online stream. */
    fun playLastFm(entry: HistoryEntryUi) {
        if (resolvingKey.value != null) return
        resolvingKey.value = entry.stableKey
        viewModelScope.launch {
            try {
                when (val result = bridge.launch(entry.title, entry.artist)) {
                    is LastFmLaunchResult.Local -> playEvents.send(result.songId)
                    LastFmLaunchResult.Streaming -> Unit
                    LastFmLaunchResult.NotInLibrary -> userMessage.value = notInLibraryMessage(entry.title)
                    LastFmLaunchResult.NotFound -> userMessage.value = "Couldn't find \"${entry.title}\" to play"
                    LastFmLaunchResult.Failed -> userMessage.value = "Couldn't start \"${entry.title}\""
                }
            } finally {
                resolvingKey.value = null
            }
        }
    }

    suspend fun getSong(entry: HistoryEntryUi): Song? =
        if (entry.fromLastFm) bridge.findLocal(entry.title, entry.artist, LIBRARY_MATCH_MINIMUM) else musicRepository.getSong(entry.songId)

    private fun observeQuery(query: HistoryQuery): Flow<HistoryLoadResult> {
        val range = query.selectedDate?.let(::localDateEpochRange)
        val local: Flow<List<HistoryEntryUi>> = if (query.source == HistorySource.LAST_FM) {
            flowOf(emptyList())
        } else {
            when (query.mode) {
                ListeningHistoryMode.RECENTLY_PLAYED -> history.observeRecentPlays(
                    startSec = range?.startInclusiveSec,
                    endSec = range?.endExclusiveSec,
                    limit = HISTORY_LIMIT,
                ).map { plays -> plays.map(::recentPlayToUi) }

                ListeningHistoryMode.MOST_PLAYED -> history.observeTopSongsInRange(
                    startSec = range?.startInclusiveSec,
                    endSec = range?.endExclusiveSec,
                    limit = HISTORY_LIMIT,
                ).map { songs -> songs.map(::mostPlayedToUi) }
            }
        }
        val remote: Flow<List<HistoryEntryUi>?> =
            if (!query.lastFm || query.source == HistorySource.DEVICE) flowOf(emptyList()) else lastFmEntries(query, range)
        val results: Flow<HistoryLoadResult> = combine(local, remote) { device, scrobbles ->
            // Until Last.fm answers, keep the last full list on screen so its rows don't pop in one source at a time.
            val previous = cachedItems[query.cacheKey]
            if (scrobbles == null && !previous.isNullOrEmpty()) {
                return@combine HistoryLoadResult(query, previous, isLoading = true, errorMessage = null)
            }
            val merged = when (query.mode) {
                ListeningHistoryMode.RECENTLY_PLAYED -> mergeRecentHistory(device, scrobbles.orEmpty())
                ListeningHistoryMode.MOST_PLAYED -> mergeMostPlayedHistory(device, scrobbles.orEmpty())
            }
            val sorted = sortedHistoryEntries(merged, query.sort)
            if (scrobbles != null) cachedItems[query.cacheKey] = sorted
            HistoryLoadResult(query, sorted, isLoading = scrobbles == null, errorMessage = null)
        }
        return results
            .onStart {
                emit(
                    HistoryLoadResult(
                        query = query,
                        items = cachedItems[query.cacheKey].orEmpty(),
                        isLoading = true,
                        errorMessage = null,
                    ),
                )
            }
            .catch {
                emit(
                    HistoryLoadResult(
                        query = query,
                        items = cachedItems[query.cacheKey].orEmpty(),
                        isLoading = false,
                        errorMessage = "Couldn’t load listening history",
                    ),
                )
            }
    }

    private fun lastFmEntries(query: HistoryQuery, range: EpochRange?): Flow<List<HistoryEntryUi>?> = flow {
        emit(null)
        val repository = lastFmRepository.await()
        when (query.mode) {
            ListeningHistoryMode.RECENTLY_PLAYED -> {
                val scrobbles = repository.recentScrobbles(LAST_FM_RECENT_LIMIT).filter { track ->
                    val at = track.playedAtEpochSec ?: return@filter false
                    !track.isNowPlaying && (range == null || at >= range.startInclusiveSec && at < range.endExclusiveSec)
                }
                emitAll(repository.coveredRecent(scrobbles).map { tracks -> tracks.map(::scrobbleToUi) })
            }
            // Last.fm keeps no per-day charts, so a picked date shows this device's plays only.
            ListeningHistoryMode.MOST_PLAYED -> if (range == null) {
                val top = repository.topTracks(LastFmPeriod.OVERALL, LAST_FM_TOP_LIMIT)
                emitAll(repository.coveredTracks(top).map { tracks -> tracks.map(::lastFmTopToUi) })
            } else {
                emit(emptyList())
            }
        }
    }.catch { emit(emptyList()) }
}

private data class QueryBase(
    val mode: ListeningHistoryMode,
    val date: LocalDate?,
    val sort: LibrarySortFilterState,
    val token: Int,
)

internal fun scrobbleToUi(track: LastFmRecentTrack): HistoryEntryUi {
    val playedAt = track.playedAtEpochSec ?: 0L
    return HistoryEntryUi(
        stableKey = "lastfm:$playedAt:${track.artist}:${track.name}",
        songId = LAST_FM_SONG_ID,
        title = track.name,
        artist = track.artist,
        album = track.album?.takeIf(String::isNotBlank),
        artwork = track.artworkUrl,
        trailingInfo = "${formatPlayedAt(playedAt)} · Last.fm",
        playedAtMillis = playedAt * 1_000,
        fromLastFm = true,
    )
}

internal fun lastFmTopToUi(track: LastFmTrackPlayCount): HistoryEntryUi {
    val plays = track.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return HistoryEntryUi(
        stableKey = "lastfm-top:${track.artist}|${track.name}",
        songId = LAST_FM_SONG_ID,
        title = track.name,
        artist = track.artist,
        album = null,
        artwork = track.artworkUrl,
        trailingInfo = "${formatPlayCount(plays)} · Last.fm",
        playCount = plays,
        fromLastFm = true,
    )
}

/** Device plays plus scrobbles that are not the same listen (a device play is usually scrobbled too). */
internal fun mergeRecentHistory(device: List<HistoryEntryUi>, scrobbles: List<HistoryEntryUi>): List<HistoryEntryUi> {
    if (scrobbles.isEmpty()) return device
    val devicePlays = device.groupBy { it.matchKey() }
    val kept = scrobbles.filter { scrobble ->
        val at = scrobble.playedAtMillis ?: return@filter true
        devicePlays[scrobble.matchKey()].orEmpty().none { play ->
            val playedAt = play.playedAtMillis ?: return@none false
            kotlin.math.abs(playedAt - at) <= SAME_LISTEN_WINDOW_MS
        }
    }
    return device + kept
}

/** One row per song: the larger play count wins, so the most listened track leads whichever side counted it. */
internal fun mergeMostPlayedHistory(device: List<HistoryEntryUi>, lastFm: List<HistoryEntryUi>): List<HistoryEntryUi> {
    if (lastFm.isEmpty()) return device
    val remote = lastFm.associateBy { it.matchKey() }
    val merged = device.map { entry ->
        val scrobbled = remote[entry.matchKey()]?.playCount ?: return@map entry
        val local = entry.playCount ?: 0
        if (scrobbled <= local) entry else entry.copy(playCount = scrobbled, trailingInfo = "${formatPlayCount(scrobbled)} · with Last.fm")
    }
    val deviceKeys = device.mapTo(HashSet()) { it.matchKey() }
    return merged + lastFm.filter { it.matchKey() !in deviceKeys }
}

internal fun HistoryEntryUi.matchKey(): String =
    LastFmLibraryBridge.coverKey(TrackMatching.scrobbleArtist(artist), TrackMatching.scrobbleTitle(title))

internal fun recentPlayToUi(play: RecentPlay): HistoryEntryUi = HistoryEntryUi(
    stableKey = "event:${play.eventId}",
    songId = play.songId,
    title = play.title,
    artist = play.artist,
    album = play.album.takeIf(String::isNotBlank),
    artwork = play.artworkUri,
    trailingInfo = formatPlayedAt(play.playedAtSec),
    playedAtMillis = play.playedAtSec * 1_000,
)

internal fun mostPlayedToUi(song: HistorySongPlayCount): HistoryEntryUi = HistoryEntryUi(
    stableKey = "song:${song.songId}",
    songId = song.songId,
    title = song.title,
    artist = song.artist,
    album = song.album.takeIf(String::isNotBlank),
    artwork = song.artworkUri,
    trailingInfo = formatPlayCount(song.playCount),
    playCount = song.playCount,
    playedAtMillis = song.lastPlayedSec * 1_000,
)

private fun formatPlayedAt(epochSec: Long): String = DateTimeFormatter
    .ofLocalizedTime(FormatStyle.SHORT)
    .withLocale(Locale.getDefault())
    .format(Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()))

private fun formatPlayCount(count: Int): String {
    val formatted = NumberFormat.getIntegerInstance().format(count)
    return if (count == 1) "$formatted play" else "$formatted plays"
}

private const val HISTORY_LIMIT = 1_000
private const val LAST_FM_RECENT_LIMIT = 200
private const val LAST_FM_TOP_LIMIT = 200
private const val LIBRARY_MATCH_MINIMUM = 0.85f
private const val SAME_LISTEN_WINDOW_MS = 10 * 60 * 1_000L
const val LAST_FM_SONG_ID = -1L
