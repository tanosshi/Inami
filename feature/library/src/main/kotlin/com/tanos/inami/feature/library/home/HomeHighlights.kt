package com.tanos.inami.feature.library.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.HomeHighlightsRepository
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.MAX_QUEUE_SONGS
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PaceLibrary
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.GoalDefaults
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.growable
import com.tanos.inami.model.grown
import com.tanos.inami.model.withoutGrowthNote
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch

@Immutable
data class WeekDayUi(val date: LocalDate, val listenedMs: Long, val songIds: List<Long>, val covers: List<Song>)

@Immutable
data class WeekUi(val days: List<WeekDayUi>, val previousMs: Long) {
    val listenedMs: Long = days.sumOf(WeekDayUi::listenedMs)
}

@Immutable
data class ForgottenSong(val song: Song, val plays: Int, val lastPlayed: LocalDate)

@Immutable
data class UnheardUi(val count: Int, val newest: List<Song>)

@Immutable
data class MilestoneUi(val song: Song, val plays: Int, val target: Int) {
    val remaining: Int get() = target - plays
}

@Immutable
data class LineUi(val text: String, val song: Song, val startMs: Long?)

/** The sections built from this phone's own history; null on Home while another device's library is shown. */
@Immutable
data class HomeHighlightsState(
    val week: UiState<WeekUi> = UiState.Loading,
    val forgotten: UiState<List<ForgottenSong>> = UiState.Loading,
    val unheard: UiState<UnheardUi> = UiState.Loading,
    val pace: UiState<PaceLibrary> = UiState.Loading,
    val milestones: UiState<List<MilestoneUi>> = UiState.Loading,
    val line: UiState<LineUi> = UiState.Loading,
    val paceBpm: Int = HomeLayout.DEFAULT_PACE_BPM,
    /** The section whose songs are being gathered for playing. */
    val starting: HomeSection? = null,
    val redrawing: Boolean = false,
)

class HomeHighlightActions(
    val onReplayDay: (WeekDayUi) -> Unit,
    val onPlayForgotten: (Long) -> Unit,
    val onRedrawForgotten: () -> Unit,
    val onPlayUnheard: (Long?) -> Unit,
    val onPaceChange: (Int) -> Unit,
    val onPlayPace: (Int) -> Unit,
    val onPlayMilestone: (Song) -> Unit,
    val onPlayLine: (LineUi) -> Unit,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeHighlightsViewModel @Inject constructor(
    private val highlights: HomeHighlightsRepository,
    private val memories: ListeningMemoriesRepository,
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val playerController: PlayerController,
) : ViewModel() {
    private val layout = settingsRepository.observeSettings().map { it.homeLayout }.distinctUntilChanged()
    private val today = currentDay()
    private val history = combine(today, highlights.observeHistoryChanges()) { day, _ -> day }.conflate()
    private val starting = MutableStateFlow<HomeSection?>(null)
    private val redrawing = MutableStateFlow(false)
    private val messages = Channel<String>(Channel.BUFFERED)
    val messageFlow: Flow<String> = messages.receiveAsFlow()

    private val week = section(HomeSection.YOUR_WEEK) {
        history.mapLatest { day -> highlights.week(day, ZoneId.systemDefault()) }.flatMapLatest { week ->
            if (week.listenedMs < MINUTE_MS) return@flatMapLatest flowOf(UiState.Empty)
            val covers = week.days.flatMap { it.songIds.take(DAY_COVERS) }.distinct()
            musicRepository.observeSongs(covers).map { songs ->
                val byId = songs.associateBy(Song::id)
                UiState.Content(
                    WeekUi(
                        days = week.days.map { WeekDayUi(it.date, it.listenedMs, it.songIds, it.songIds.take(DAY_COVERS).mapNotNull(byId::get)) },
                        previousMs = week.previousMs,
                    ),
                )
            }
        }
    }

    private val forgotten = section(HomeSection.FORGOTTEN_FAVOURITES) {
        combine(today, memories.rediscoverGeneration, memories.observeHiddenRediscoveries()) { _, _, hidden -> hidden }.flatMapLatest { hidden ->
            val zone = ZoneId.systemDefault()
            val picks = memories.rediscoverSelection(nowSec(), reshuffle = false).picks.filter { it.songId !in hidden }
            val library = picks.filter { it.track == null }.map { it.songId }
            val songs = if (library.isEmpty()) flowOf(emptyList()) else musicRepository.observeSongs(library)
            songs.map { found ->
                val byId = found.associateBy(Song::id)
                picks.mapNotNull { pick ->
                    val song = pick.track?.let(HistoryTrack::toStreamSong) ?: byId[pick.songId] ?: return@mapNotNull null
                    ForgottenSong(song, pick.plays.toInt(), Instant.ofEpochSecond(pick.lastPlayedEpochSec).atZone(zone).toLocalDate())
                }.toState { it.size >= MIN_FORGOTTEN }
            }
        }
    }

    private val unheard = section(HomeSection.STILL_UNHEARD) {
        highlights.observeUnheard(UNHEARD_ROWS).conflate().flatMapLatest { unheard ->
            if (unheard.count == 0) return@flatMapLatest flowOf(UiState.Empty)
            musicRepository.observeSongs(unheard.newestIds).map { UnheardUi(unheard.count, it).toState { shown -> shown.newest.isNotEmpty() } }
        }
    }

    private val pace = section(HomeSection.MATCH_MY_PACE) {
        // While songs are being analysed the table changes with every one of them.
        highlights.observePaceLibrary().conflate()
            .transform { library ->
                emit(library.toState { it.size >= MIN_PACE_SONGS })
                delay(PACE_REFRESH_MS)
            }
    }

    private val milestones = section(HomeSection.ALMOST_THERE) {
        history.mapLatest { highlights.nearMilestones(MILESTONE_SONGS) }.distinctUntilChanged().flatMapLatest { near ->
            if (near.isEmpty()) return@flatMapLatest flowOf(UiState.Empty)
            musicRepository.observeSongs(near.map { it.songId }).map { songs ->
                val byId = songs.associateBy(Song::id)
                near.mapNotNull { item -> byId[item.songId]?.let { MilestoneUi(it, item.plays, item.target) } }.toState { it.isNotEmpty() }
            }
        }
    }

    private val line = section(HomeSection.LINE_FOR_TODAY) {
        history.mapLatest { day -> highlights.lineFor(day, ZoneId.systemDefault()) }.distinctUntilChanged().flatMapLatest { line ->
            if (line == null) return@flatMapLatest flowOf(UiState.Empty)
            musicRepository.observeSongs(listOf(line.songId)).map { songs ->
                songs.firstOrNull()?.let { UiState.Content(LineUi(line.text, it, line.startMs)) } ?: UiState.Empty
            }
        }
    }

    val state: StateFlow<HomeHighlightsState> = combine(
        combine(week, forgotten, unheard, ::Triple),
        combine(pace, milestones, line, ::Triple),
        layout.map { it.paceBpm }.distinctUntilChanged(),
        starting,
        redrawing,
    ) { (week, forgotten, unheard), (pace, milestones, line), bpm, starting, redrawing ->
        HomeHighlightsState(week, forgotten, unheard, pace, milestones, line, bpm.coerceIn(HomeLayout.PACE_RANGE), starting, redrawing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeHighlightsState())

    val actions = HomeHighlightActions(
        onReplayDay = { day -> start(HomeSection.YOUR_WEEK) { play(musicRepository.getPlayableSongs(day.songIds)) } },
        onPlayForgotten = { songId ->
            val songs = (forgotten.value as? UiState.Content)?.data.orEmpty().map(ForgottenSong::song)
            play(songs, songs.indexOfFirst { it.id == songId })
        },
        onRedrawForgotten = ::redrawForgotten,
        onPlayUnheard = { first ->
            start(HomeSection.STILL_UNHEARD) {
                val songs = musicRepository.getPlayableSongs(highlights.unheardSongIds(MAX_QUEUE_SONGS))
                play(songs, songs.indexOfFirst { it.id == first })
            }
        },
        onPaceChange = { bpm -> viewModelScope.launch { settingsRepository.updateHomeLayout { it.copy(paceBpm = bpm) } } },
        onPlayPace = { bpm ->
            start(HomeSection.MATCH_MY_PACE) {
                val library = (pace.value as? UiState.Content)?.data ?: return@start
                play(musicRepository.getPlayableSongs(library.songIds(bpm).shuffled()))
            }
        },
        onPlayMilestone = { song -> play(listOf(song)) },
        onPlayLine = { line -> play(listOf(line.song), positionMs = line.startMs ?: 0L) },
    )

    private var growing: Job? = null
    @Volatile private var growthCheckedOn: LocalDate? = null

    /** "Grow Home with me": adds the next section that has something to show. Looks at the history once a day at most. */
    fun growHome() {
        val day = LocalDate.now()
        if (growing?.isActive == true || growthCheckedOn == day) return
        growing = viewModelScope.launch(Dispatchers.Default) {
            try {
                val settings = settingsRepository.observeSettings().first()
                val goals = settings.goals
                val epochDay = day.toEpochDay()
                val current = settings.homeLayout
                if (!GoalDefaults.growsHome(current, goals) || !current.growth.isDue(epochDay)) return@launch
                val next = current.growable.firstOrNull { hasSomethingToShow(it, day) }
                if (next != null || current.growth.fresh != null) {
                    settingsRepository.updateHomeLayout { layout ->
                        when {
                            !GoalDefaults.growsHome(layout, goals) -> layout
                            next != null -> layout.grown(next, epochDay)
                            else -> layout.withoutGrowthNote()
                        }
                    }
                }
                growthCheckedOn = day
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Nobody asked for this, so it stays quiet; the next visit to Home tries again.
            }
        }
    }

    private suspend fun hasSomethingToShow(section: HomeSection, day: LocalDate): Boolean = when (section) {
        HomeSection.YOUR_WEEK -> highlights.week(day, ZoneId.systemDefault()).let { it.previousMs >= MINUTE_MS && it.listenedMs >= MINUTE_MS }
        HomeSection.FORGOTTEN_FAVOURITES -> {
            val hidden = memories.observeHiddenRediscoveries().first()
            memories.rediscoverSelection(nowSec(), reshuffle = false).picks.count { it.songId !in hidden } >= MIN_FORGOTTEN
        }
        HomeSection.ON_THIS_DAY -> !memories.onThisDay(day, ZoneId.systemDefault()).isEmpty
        else -> false
    }

    /** Nothing is worked out for a section that isn't on Home. */
    private fun <T> section(section: HomeSection, source: () -> Flow<UiState<T>>): StateFlow<UiState<T>> = layout
        .map { it.isVisible(section) }
        .distinctUntilChanged()
        .flatMapLatest { visible -> if (visible) source() else flowOf(UiState.Loading) }
        .catch { emit(UiState.Error("Couldn't read this from your library")) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private fun redrawForgotten() {
        if (!redrawing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                memories.rediscoverSelection(nowSec(), reshuffle = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                messages.send("Couldn't pick other songs")
            } finally {
                redrawing.value = false
            }
        }
    }

    private fun start(section: HomeSection, block: suspend () -> Unit) {
        if (!starting.compareAndSet(expect = null, update = section)) return
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                messages.send("Couldn't start these songs")
            } finally {
                starting.value = null
            }
        }
    }

    private fun play(songs: List<Song>, startIndex: Int = 0, positionMs: Long = 0L) {
        if (songs.isEmpty()) {
            messages.trySend("These songs aren't on this phone any more")
            return
        }
        playerController.setQueueAt(songs.map { it.toSpec() }, startIndex.coerceAtLeast(0), positionMs)
        playerController.play()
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

    private fun <T> T.toState(ready: (T) -> Boolean): UiState<T> = if (ready(this)) UiState.Content(this) else UiState.Empty

    private fun nowSec(): Long = System.currentTimeMillis() / 1_000L

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MINUTE_MS = 60_000L
        const val PACE_REFRESH_MS = 3_000L
        const val DAY_COVERS = 4
        const val MIN_FORGOTTEN = 3
        const val UNHEARD_ROWS = 3
        const val MIN_PACE_SONGS = 10
        const val MILESTONE_SONGS = 3
    }
}
