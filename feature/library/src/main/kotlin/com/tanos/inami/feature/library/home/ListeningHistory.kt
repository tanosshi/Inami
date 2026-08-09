package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.AnimationSpeed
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class ListeningHistoryMode {
    RECENTLY_PLAYED,
    MOST_PLAYED,
}

data class HistoryEntryUi(
    val stableKey: String,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val artwork: String?,
    val trailingInfo: String,
    val albumColorArgb: Long? = null,
    val durationMs: Long? = null,
    val isCurrentItem: Boolean = false,
    val isPlayingNow: Boolean = false,
    val playCount: Int? = null,
    val playedAtMillis: Long? = null,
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
    val animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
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
)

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
    private val playStatsRepository: PlayStatsRepository,
    private val musicRepository: MusicRepository,
    private val artworkColors: ArtworkColorRepository,
    playerController: PlayerController,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val mode = MutableStateFlow(ListeningHistoryMode.RECENTLY_PLAYED)
    private val selectedDate = MutableStateFlow<LocalDate?>(null)
    private val sort = MutableStateFlow(defaultHistorySort(ListeningHistoryMode.RECENTLY_PLAYED))
    private val refreshToken = MutableStateFlow(0)
    private val highlightedKey = MutableStateFlow<String?>(null)
    private val userMessage = MutableStateFlow<String?>(null)
    private val cachedItems = mutableMapOf<ListeningHistoryMode, List<HistoryEntryUi>>()

    private val query = combine(mode, selectedDate, sort, refreshToken) { mode, date, sort, token ->
        HistoryQuery(mode, date, sort, token)
    }

    private val loadResult = query.flatMapLatest(::observeQuery)
    private val playback = playerController.state
        .map { PlaybackMarker(it.currentSong?.id, it.isPlaying) }
        .distinctUntilChanged()
    private val animationSpeed = settingsRepository.observeSettings()
        .map { it.animationSpeed }
        .distinctUntilChanged()

    val state: StateFlow<ListeningHistoryUiState> = combine(
        loadResult,
        highlightedKey,
        userMessage,
        playback,
        animationSpeed,
    ) { loaded, highlighted, message, playback, animationSpeed ->
        ListeningHistoryUiState(
            mode = loaded.query.mode,
            items = loaded.items.map { entry ->
                val isCurrentItem = playback.songId == entry.songId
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
            animationSpeed = animationSpeed,
        )
    }.stateIn(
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

    fun applySort(newSort: LibrarySortFilterState) {
        sort.value = newSort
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

    suspend fun getSong(songId: Long): Song? = musicRepository.getSong(songId)

    private fun observeQuery(query: HistoryQuery): Flow<HistoryLoadResult> {
        val range = query.selectedDate?.let(::localDateEpochRange)
        val source: Flow<List<HistoryEntryUi>> = when (query.mode) {
            ListeningHistoryMode.RECENTLY_PLAYED -> playStatsRepository.observeRecentPlays(
                startSec = range?.startInclusiveSec,
                endSec = range?.endExclusiveSec,
                limit = HISTORY_LIMIT,
            ).map { plays -> plays.map(::recentPlayToUi) }

            ListeningHistoryMode.MOST_PLAYED -> playStatsRepository.observeTopSongsInRange(
                startSec = range?.startInclusiveSec,
                endSec = range?.endExclusiveSec,
                limit = HISTORY_LIMIT,
            ).map { songs -> songs.map(::mostPlayedToUi) }
        }
        val results: Flow<HistoryLoadResult> = source.map { entries ->
            val sorted = sortedHistoryEntries(entries, query.sort)
            val featured = sorted.firstOrNull()
            val featuredSong = featured?.let { musicRepository.getSong(it.songId) }
            val featuredArtwork = featured?.artwork ?: featuredSong?.artworkUri
            val featuredColor = artworkColors.colorFor(featuredArtwork)
            val enriched = if (featured == null) {
                sorted
            } else {
                listOf(
                    featured.copy(
                        artwork = featuredArtwork,
                        albumColorArgb = featuredColor,
                        durationMs = featuredSong?.durationMs,
                    ),
                ) + sorted.drop(1)
            }
            cachedItems[query.mode] = enriched
            HistoryLoadResult(query, enriched, isLoading = false, errorMessage = null)
        }
        return results
            .onStart {
                emit(
                    HistoryLoadResult(
                        query = query,
                        items = cachedItems[query.mode].orEmpty(),
                        isLoading = true,
                        errorMessage = null,
                    ),
                )
            }
            .catch {
                emit(
                    HistoryLoadResult(
                        query = query,
                        items = cachedItems[query.mode].orEmpty(),
                        isLoading = false,
                        errorMessage = "Couldn’t load listening history",
                    ),
                )
            }
    }
}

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
