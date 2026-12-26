package com.tanos.inami.feature.shell

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.songVersionKey
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.ArtistDiscography
import com.tanos.inami.model.ArtistRelease
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Optional
import javax.inject.Inject

enum class ArtistReleaseFilter(val label: String, val type: ReleaseType?) {
    ALL("All", null),
    ALBUMS("Albums", ReleaseType.ALBUM),
    EPS("EPs", ReleaseType.EP),
    SINGLES("Singles", ReleaseType.SINGLE),
}

@Immutable
data class ArtistDiscographyUiState(
    /** The list of releases itself is on its way. */
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val rows: List<ArtistMusicRow> = emptyList(),
    /** Only the types this artist has; empty when there is nothing to choose between. */
    val filters: List<ArtistReleaseFilter> = emptyList(),
    val filter: ArtistReleaseFilter = ArtistReleaseFilter.ALL,
    val sort: ArtistMusicSort = ArtistMusicSort.NEWEST,
    val releaseCount: Int = 0,
    val settledReleases: Int = 0,
    val songCount: Int = 0,
    val failedReleases: Int = 0,
    val imageUrl: String? = null,
) {
    val isLoadingSongs: Boolean get() = isLoading || settledReleases < releaseCount
}

/** Which of the two play buttons is waiting for songs. */
enum class ArtistPlayRequest { PLAY, SHUFFLE }

/** The stream in the player, so its row can be marked. */
@Immutable
data class NowPlayingStream(val mediaKey: String? = null, val isPlaying: Boolean = false)

/**
 * All online music of one artist: the catalog's albums, EPs and singles with their songs, then what the search finds
 * that is on none of them. Releases load newest first, the ones on screen before the rest.
 */
@HiltViewModel
class ArtistDiscographyViewModel @Inject constructor(
    streamingRepository: StreamingRepository,
    settingsRepository: SettingsRepository,
    playerController: PlayerController,
    soulseekController: Optional<SoulseekDownloadController>,
    private val catalog: YouTubeMusicRepository,
    @param:Dispatcher(InamiDispatcher.Default) private val computation: CoroutineDispatcher,
) : ArtistDetailStateModel(
    streamingRepository, settingsRepository, playerController,
    playSoulseek = artistPageSoulseekPlayer(soulseekController),
) {
    private data class Catalog(
        val isLoading: Boolean = true,
        val failed: Boolean = false,
        val discography: ArtistDiscography? = null,
        val tracks: Map<String, List<RemoteTrack>> = emptyMap(),
        val failedIds: Set<String> = emptySet(),
        val songs: List<RemoteTrack> = emptyList(),
    ) {
        val releases: List<ArtistRelease> get() = discography?.releases.orEmpty()
        val settled: Boolean get() = !isLoading && tracks.size + failedIds.size >= releases.size
    }

    private data class Choices(
        val filter: ArtistReleaseFilter = ArtistReleaseFilter.ALL,
        val sort: ArtistMusicSort = ArtistMusicSort.NEWEST,
        val collapsed: Set<String> = emptySet(),
    )

    private class Page(val ui: ArtistDiscographyUiState, val tracks: Map<String, RemoteTrack>)

    private val artist = MutableStateFlow<String?>(null)
    private val attempt = MutableStateFlow(0)
    private val catalogState = MutableStateFlow(Catalog())
    private val choices = MutableStateFlow(Choices())
    private val playRequest = MutableStateFlow<ArtistPlayRequest?>(null)
    private val pendingReleases = LinkedHashSet<String>()
    private val releaseLoads = HashMap<String, Deferred<Boolean>>()
    private var visibleReleases: List<String> = emptyList()
    private var playJob: Job? = null

    private val page: StateFlow<Page> = combine(
        catalogState,
        choices,
        state.map { it.songs }.distinctUntilChanged(),
    ) { catalog, choices, found -> Triple(catalog, choices, found) }
        .conflate()
        .map { (catalog, choices, found) -> buildPage(catalog, choices, found) }
        .flowOn(computation)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), Page(ArtistDiscographyUiState(), emptyMap()))

    val discography: StateFlow<ArtistDiscographyUiState> = page.map { it.ui }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArtistDiscographyUiState())

    val preparing: StateFlow<ArtistPlayRequest?> = playRequest

    val nowPlaying: StateFlow<NowPlayingStream> = combine(
        playerController.structuralState.map { it.currentSong?.streamSourceUrl to it.isPlaying }.distinctUntilChanged(),
        page,
    ) { (url, playing), page ->
        val current = url?.let { page.tracks.values.firstOrNull { track -> track.sourceUrl == it } }
        NowPlayingStream(current?.sourceId, playing)
    }
        .flowOn(computation)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NowPlayingStream())

    init {
        viewModelScope.launch {
            combine(
                artist.filterNotNull(),
                settingsRepository.observeSettings()
                    .map { it.streamingEnabled && !it.networking.isOffline }
                    .distinctUntilChanged(),
                attempt,
            ) { name, enabled, _ -> name to enabled }.collectLatest { (name, enabled) ->
                if (enabled) loadCatalog(name) else catalogState.value = Catalog(isLoading = false)
            }
        }
    }

    fun open(artistName: String) {
        val name = artistName.trim()
        if (name.isEmpty()) return
        artist.value = name
        load(name, limit = SEARCH_SONGS)
    }

    fun setFilter(filter: ArtistReleaseFilter) = choices.update { it.copy(filter = filter) }

    fun setSort(sort: ArtistMusicSort) = choices.update { it.copy(sort = sort) }

    fun toggleRelease(id: String) = choices.update {
        it.copy(collapsed = if (id in it.collapsed) it.collapsed - id else it.collapsed + id)
    }

    /** Releases on screen load first. */
    fun showReleases(ids: List<String>) {
        visibleReleases = ids
    }

    fun retry() {
        if (catalogState.value.discography == null) attempt.update { it + 1 } else retryFailedReleases()
        searchAgain()
    }

    fun retryFailedReleases() {
        val ids = catalogState.value.failedIds
        if (ids.isEmpty()) return
        catalogState.update { it.copy(failedIds = emptySet()) }
        viewModelScope.launch { loadReleases(ids) }
    }

    fun retryRelease(id: String) {
        viewModelScope.launch { loadRelease(id) }
    }

    fun trackFor(songKey: String): RemoteTrack? = page.value.tracks[songKey]

    /** Plays a song and queues the list as it is shown. */
    fun playSong(songKey: String) {
        playJob?.cancel()
        val tracks = page.value.tracks
        val track = tracks[songKey] ?: return
        play(track, tracks.values.distinctBy(RemoteTrack::sourceId))
    }

    fun playRelease(id: String) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            if (id !in catalogState.value.tracks && !loadRelease(id)) {
                showMessage("Couldn't load this release")
                return@launch
            }
            val tracks = catalogState.value.tracks[id].orEmpty()
            if (tracks.isEmpty()) showMessage("This release can't be played") else play(tracks.first(), tracks)
        }
    }

    /** Plays everything the list shows, giving songs that are still loading a moment to arrive. */
    fun playShown(request: ArtistPlayRequest) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            playRequest.value = request
            try {
                val ready = withTimeoutOrNull(PLAY_WAIT_MS) { page.first { !it.ui.isLoadingSongs } }
                    ?: page.first { it.tracks.isNotEmpty() || !it.ui.isLoadingSongs }
                val tracks = withContext(computation) {
                    ready.tracks.values.toList().dedupeArtistTracks()
                        .let { if (request == ArtistPlayRequest.SHUFFLE) it.shuffled() else it }
                }
                val first = tracks.firstOrNull { it.backend != StreamSource.SOULSEEK } ?: tracks.firstOrNull()
                if (first == null) showMessage("No songs to play") else play(first, tracks)
            } finally {
                if (playJob === coroutineContext[Job]) playRequest.value = null
            }
        }
    }

    private suspend fun loadCatalog(name: String) = coroutineScope {
        pendingReleases.clear()
        catalogState.value = Catalog()
        val found = catalog.artistDiscography(name).getOrElse {
            catalogState.value = Catalog(isLoading = false, failed = true)
            return@coroutineScope
        }
        catalogState.value = Catalog(isLoading = false, discography = found)
        if (found == null) return@coroutineScope
        launch {
            val songs = catalog.artistSongs(found).getOrDefault(emptyList())
            catalogState.update { it.copy(songs = songs) }
        }
        loadReleases(found.releases.sortedByDescending { it.year ?: 0 }.map(ArtistRelease::id))
    }

    private suspend fun loadReleases(ids: Collection<String>) = coroutineScope {
        pendingReleases += ids
        var failuresInRow = 0
        repeat(PARALLEL_RELEASES) {
            launch {
                while (true) {
                    val id = visibleReleases.firstOrNull(pendingReleases::contains) ?: pendingReleases.firstOrNull() ?: break
                    pendingReleases -= id
                    if (id in catalogState.value.tracks) continue
                    if (loadRelease(id)) {
                        failuresInRow = 0
                    } else if (++failuresInRow >= GIVE_UP_AFTER) {
                        // The connection or the catalog is gone; asking for the rest would only repeat the failure.
                        val rest = pendingReleases.toSet()
                        pendingReleases.clear()
                        catalogState.update { it.copy(failedIds = it.failedIds + (rest - it.tracks.keys)) }
                    }
                }
            }
        }
    }

    /** Loads a release's songs once, however many callers ask. */
    private suspend fun loadRelease(id: String): Boolean {
        val release = catalogState.value.releases.firstOrNull { it.id == id } ?: return false
        val load = releaseLoads.getOrPut(id) {
            viewModelScope.async(start = CoroutineStart.LAZY) {
                try {
                    val tracks = catalog.releaseTracks(release).getOrNull()
                    catalogState.update {
                        when {
                            it.releases.none { known -> known.id == id } -> it
                            tracks != null -> it.copy(tracks = it.tracks + (id to tracks), failedIds = it.failedIds - id)
                            else -> it.copy(failedIds = it.failedIds + id)
                        }
                    }
                    tracks != null
                } finally {
                    releaseLoads -= id
                }
            }
        }
        return load.await()
    }

    private fun buildPage(catalog: Catalog, choices: Choices, found: List<RemoteTrack>): Page {
        val types = catalog.releases.mapTo(HashSet(), ArtistRelease::type)
        val filters = ArtistReleaseFilter.entries.filter { it.type == null || it.type in types }
            .takeIf { it.size > 2 }.orEmpty()
        val filter = choices.filter.takeIf { it in filters } ?: ArtistReleaseFilter.ALL
        val releases = catalog.releases
            .filter { filter.type == null || it.type == filter.type }
            .map { release -> release.toUi(catalog.tracks[release.id], release.id in catalog.failedIds) }
            .inListOrder(choices.sort)
        val tracks = LinkedHashMap<String, RemoteTrack>()
        releases.forEach { release ->
            val known = catalog.tracks[release.key].orEmpty()
            release.songs?.forEachIndexed { index, song -> tracks[song.key] = known[index] }
        }
        val loose = if (filter == ArtistReleaseFilter.ALL && catalog.settled) looseSongs(catalog, found) else emptyList()
        loose.forEach { (_, songs) -> songs.forEach { tracks[it.looseKey()] = it } }
        val rows = artistMusicRows(
            releases = releases,
            collapsed = choices.collapsed,
            loose = loose.map { (title, songs) -> ArtistLooseSongs(title, songs.map { it.toLooseUi() }) },
        )
        return Page(
            ui = ArtistDiscographyUiState(
                isLoading = catalog.isLoading,
                failed = catalog.failed,
                rows = rows,
                filters = filters,
                filter = filter,
                sort = choices.sort,
                releaseCount = catalog.releases.size,
                settledReleases = catalog.tracks.size + catalog.failedIds.size,
                songCount = tracks.values.distinctBy(RemoteTrack::sourceId).size,
                failedReleases = catalog.failedIds.size,
                imageUrl = catalog.discography?.imageUrl,
            ),
            tracks = tracks,
        )
    }

    /** Features, uploads and other sources: whatever is not already on one of the releases. */
    private fun looseSongs(catalog: Catalog, found: List<RemoteTrack>): List<Pair<String, List<RemoteTrack>>> {
        val ids = HashSet<String>()
        val versions = HashSet<String>()
        catalog.tracks.values.forEach { tracks ->
            tracks.forEach {
                ids += it.sourceId
                versions += songVersionKey(it.title, it.artist)
            }
        }
        val rest = (catalog.songs + found)
            .filter { it.sourceId !in ids && songVersionKey(it.title, it.artist) !in versions }
            .dedupeArtistTracks()
        val hasReleases = catalog.releases.isNotEmpty()
        return rest.groupBy { it.backend.family() }.map { (source, songs) ->
            (if (source == StreamSource.NEWPIPE && hasReleases) "More songs" else source.sourceLabel()) to songs
        }
    }

    private companion object {
        const val SEARCH_SONGS = 50
        const val PARALLEL_RELEASES = 4
        const val GIVE_UP_AFTER = 4
        const val PLAY_WAIT_MS = 4_000L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private fun ArtistRelease.toUi(tracks: List<RemoteTrack>?, failed: Boolean) = ArtistReleaseUi(
    key = id,
    title = title,
    type = type,
    year = year,
    artwork = artworkUrl,
    songs = tracks?.mapIndexed { index, track ->
        ArtistSongUi(
            key = "$id:${track.sourceId}",
            mediaKey = track.sourceId,
            title = track.title,
            number = index + 1,
            // The page already names the artist; only a different credit is worth the space.
            detail = listOfNotNull(
                track.artist?.takeUnless { it.equals(artist, ignoreCase = true) },
                track.durationMs.takeIf { it > 0L }?.let(::songClock),
            ).joinToString(" · "),
            artwork = artworkUrl,
        )
    },
    durationMs = tracks?.sumOf(RemoteTrack::durationMs) ?: 0L,
    failed = failed,
)

private fun RemoteTrack.looseKey(): String = "$backend:$sourceId"

private fun RemoteTrack.toLooseUi() = ArtistSongUi(
    key = looseKey(),
    mediaKey = sourceId,
    title = title,
    detail = listOfNotNull(
        artist?.takeIf(String::isNotBlank),
        durationMs.takeIf { it > 0L }?.let(::songClock),
    ).joinToString(" · "),
    artwork = thumbnailUrl,
)

internal fun StreamSource.family(): StreamSource = when (this) {
    StreamSource.SOUNDCLOUD, StreamSource.SOULSEEK, StreamSource.SERVER -> this
    else -> StreamSource.NEWPIPE
}

internal fun StreamSource.sourceLabel(): String = when (this) {
    StreamSource.SOUNDCLOUD -> "SoundCloud"
    StreamSource.SOULSEEK -> "Soulseek"
    StreamSource.SERVER -> "Your server"
    else -> "YouTube"
}
