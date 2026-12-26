package com.tanos.inami.feature.library.browse

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.countOf
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.feature.library.home.isExternalGenre
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.feature.library.lastfm.notInLibraryMessage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.LastFmTagTaste
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.Song
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class GenreKey(val id: Long, val name: String)

sealed interface GenreDetailEvent {
    data class PlayLocal(val songId: Long) : GenreDetailEvent
    data class Message(val text: String) : GenreDetailEvent
}

/**
 * One genre's songs. Every genre entry on the back stack shares this view model, so each screen keeps only the
 * emissions tagged with its own [genreId]; otherwise the previous genre's list shows until the new query lands.
 */
data class GenreTracks(
    val genreId: Long? = null,
    val state: UiState<List<Song>> = UiState.Loading,
)

data class GenreOnlineSections(
    val genreId: Long? = null,
    val personal: UiState<LastFmTagTaste> = UiState.Loading,
    val popular: UiState<List<LastFmTrackPlayCount>> = UiState.Loading,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GenreDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    private val lastFmAccess: Lazy<LastFmAccessRepository>,
    private val bridge: LastFmLibraryBridge,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val genre = MutableStateFlow<GenreKey?>(null)
    private val retries = MutableStateFlow(0)
    private val lastFmRepository =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }
    private val eventChannel = Channel<GenreDetailEvent>(Channel.BUFFERED)
    val events: Flow<GenreDetailEvent> = eventChannel.receiveAsFlow()
    val resolvingKey = MutableStateFlow<String?>(null)

    fun setGenre(id: Long, name: String) {
        genre.value = GenreKey(id, name)
    }

    fun retry() {
        retries.value++
    }

    val tracks: StateFlow<GenreTracks> =
        genre.filterNotNull()
            .flatMapLatest { key ->
                if (isExternalGenre(key.id)) {
                    flowOf(GenreTracks(key.id, UiState.Empty))
                } else {
                    musicRepository.observeGenreTracks(key.id)
                        .map<List<Song>, UiState<List<Song>>> { it.toUiState() }
                        .catch { emit(UiState.Error(it.userMessage ?: "Failed to load genre")) }
                        .map { GenreTracks(key.id, it) }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GenreTracks())

    private val externalKeys = combine(genre.filterNotNull(), retries) { key, _ -> key }

    private fun personal(key: GenreKey): Flow<UiState<LastFmTagTaste>> =
        flow {
            emit(UiState.Loading)
            val repository = lastFmRepository.await()
            val taste = repository.tagTaste(key.name)
            if (taste.scrobbledTracks.isEmpty() && taste.artistPicks.isEmpty()) {
                val refused = lastFmAccess.get().changes.first().scrobblesOnly
                emit(if (refused) UiState.Error("Last.fm shares this only with API keys that have Last.fm Pro") else UiState.Empty)
            } else {
                emitAll(
                    combine(
                        repository.coveredTracks(taste.scrobbledTracks),
                        repository.coveredTracks(taste.artistPicks),
                    ) { scrobbled, picks -> UiState.Content(LastFmTagTaste(scrobbled, picks)) },
                )
            }
        }.catch { emit(UiState.Error(it.userMessage ?: "Couldn't load your Last.fm listening")) }

    private fun popular(key: GenreKey): Flow<UiState<List<LastFmTrackPlayCount>>> =
        flow {
            emit(UiState.Loading)
            val repository = lastFmRepository.await()
            val top = repository.tagTopTracks(key.name, LAST_FM_TAG_LIMIT)
            if (top.isEmpty()) emit(UiState.Empty) else emitAll(repository.coveredTracks(top).map { it.toUiState() })
        }.catch { emit(UiState.Error(it.userMessage ?: "Couldn't reach Last.fm")) }

    val online: StateFlow<GenreOnlineSections> = externalKeys.flatMapLatest { key ->
        if (!isExternalGenre(key.id)) return@flatMapLatest flowOf(GenreOnlineSections(key.id, UiState.Empty, UiState.Empty))
        combine(personal(key), popular(key)) { mine, chart ->
            val owned = (mine as? UiState.Content)?.data?.let { taste ->
                (taste.scrobbledTracks + taste.artistPicks).mapTo(HashSet()) { it.key() }
            }.orEmpty()
            val dedupedChart = if (chart is UiState.Content && owned.isNotEmpty()) {
                chart.data.filterNot { it.key() in owned }.toUiState()
            } else {
                chart
            }
            GenreOnlineSections(key.id, mine, dedupedChart)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GenreOnlineSections())

    fun play(track: LastFmTrackPlayCount) {
        if (resolvingKey.value != null) return
        resolvingKey.value = track.key()
        viewModelScope.launch {
            try {
                when (val result = bridge.launch(track.name, track.artist)) {
                    is LastFmLaunchResult.Local -> eventChannel.send(GenreDetailEvent.PlayLocal(result.songId))
                    LastFmLaunchResult.Streaming -> Unit
                    LastFmLaunchResult.NotInLibrary -> eventChannel.send(GenreDetailEvent.Message(notInLibraryMessage(track.name)))
                    LastFmLaunchResult.NotFound -> eventChannel.send(GenreDetailEvent.Message("Couldn't find \"${track.name}\" to play"))
                    LastFmLaunchResult.Failed -> eventChannel.send(GenreDetailEvent.Message("Couldn't start \"${track.name}\""))
                }
            } finally {
                resolvingKey.value = null
            }
        }
    }

    private companion object {
        const val LAST_FM_TAG_LIMIT = 50
    }
}

private fun LastFmTrackPlayCount.key() = "${artist.lowercase()}|${name.lowercase()}"

@Composable
fun GenreDetailScreen(
    genreId: Long,
    genreName: String,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: GenreDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(genreId, genreName) { viewModel.setGenre(genreId, genreName) }
    val context = LocalContext.current
    val currentOnSongClick by rememberUpdatedState(onSongClick)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is GenreDetailEvent.PlayLocal -> currentOnSongClick(event.songId)
                is GenreDetailEvent.Message -> Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val listState = rememberLazyListState()
    val heroScrolledAway by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val external = isExternalGenre(genreId)

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = if (heroScrolledAway) genreName else "", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        val listModifier = Modifier.padding(top = innerPadding.calculateTopPadding()).fillMaxSize()
        val layoutDirection = LocalLayoutDirection.current
        val listContentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding(),
        )
        if (external) {
            val canStream = LocalProviders.current.supports(ProviderCapability.STREAM)
            val sectionsFlow = remember(viewModel, genreId) { viewModel.online.filter { it.genreId == genreId } }
            val sections by sectionsFlow.collectAsStateWithLifecycle(GenreOnlineSections(genreId))
            val resolving by viewModel.resolvingKey.collectAsStateWithLifecycle()
            LazyColumn(state = listState, modifier = listModifier, contentPadding = listContentPadding) {
                item(key = "hero") {
                    GenreHero(
                        name = genreName,
                        subtitle = if (canStream) "Not in your library yet · tap a song to stream it" else "Popular on Last.fm · not in your library yet",
                        onLastFm = true,
                    )
                }
                onlineSections(sections, genreName, resolving, viewModel::play, viewModel::retry)
            }
        } else {
            val tracksFlow = remember(viewModel, genreId) {
                viewModel.tracks.filter { it.genreId == genreId }.map { it.state }
            }
            val state by tracksFlow.collectAsStateWithLifecycle<UiState<List<Song>>>(UiState.Loading)
            LibraryStateHost(
                state = state,
                emptyMessage = "No tracks in this genre",
                emptyHint = "Tracks appear here once tagged with this genre.",
                modifier = listModifier,
            ) { songs ->
                val subtitle = remember(songs) { librarySubtitle(songs) }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = listContentPadding) {
                    item(key = "hero") {
                        GenreHero(name = genreName, subtitle = subtitle, onLastFm = false) {
                            GenrePlayButtons(onPlayAll = onPlayAll, onShuffle = onShuffle)
                        }
                    }
                    items(songs, key = { it.id }) { song ->
                        SongRow(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUri = song.artworkUri,
                            onClick = { onSongClick(song.id) },
                            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
            }
        }
    }
}

private fun librarySubtitle(songs: List<Song>): String {
    val count = "${songs.size} ${if (songs.size == 1) "track" else "tracks"}"
    val totalMinutes = songs.sumOf { it.durationMs.coerceAtLeast(0L) } / 60_000L
    val duration = when {
        totalMinutes <= 0L -> null
        totalMinutes < 60L -> "$totalMinutes min"
        else -> "${totalMinutes / 60} h ${totalMinutes % 60} min"
    }
    return listOfNotNull(count, duration).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GenreHero(
    name: String,
    subtitle: String,
    onLastFm: Boolean,
    actions: @Composable () -> Unit = {},
) {
    val tone = genreTone(name, MaterialTheme.colorScheme)
    val icon = remember(name) { genreIcon(name) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .background(tone.container, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (onLastFm) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = badgeShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text("From your Last.fm", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}

@Composable
private fun GenrePlayButtons(onPlayAll: () -> Unit, onShuffle: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                haptic.successPulse()
                onPlayAll()
            },
            modifier = Modifier.weight(1f),
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text("Play all", modifier = Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(
            onClick = {
                haptic.successPulse()
                onShuffle()
            },
            modifier = Modifier.weight(1f),
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.Filled.Shuffle, contentDescription = null)
            Text("Shuffle", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private fun LazyListScope.onlineSections(
    sections: GenreOnlineSections,
    genreName: String,
    resolvingKey: String?,
    onPlay: (LastFmTrackPlayCount) -> Unit,
    onRetry: () -> Unit,
) {
    when (val personal = sections.personal) {
        UiState.Loading -> {
            sectionHeader("From your scrobbles", null)
            item(key = "personal-loading") { SectionLoading("Matching your Last.fm listening to $genreName…") }
        }
        is UiState.Error -> {
            sectionHeader("From your scrobbles", null)
            item(key = "personal-error") { SectionMessage(personal.message, onRetry) }
        }
        UiState.Empty -> {
            sectionHeader("From your scrobbles", null)
            item(key = "personal-empty") {
                SectionMessage("Nothing you scrobble is tagged $genreName on Last.fm yet.", onRetry = null)
            }
        }
        is UiState.Content -> {
            val taste = personal.data
            if (taste.scrobbledTracks.isNotEmpty()) {
                sectionHeader("From your scrobbles", "Songs you play that Last.fm files under $genreName")
                onlineRows("mine", taste.scrobbledTracks, resolvingKey, onPlay, showPlays = true)
            }
            if (taste.artistPicks.isNotEmpty()) {
                sectionHeader("From artists you listen to", "Their most played songs in this genre")
                onlineRows("artists", taste.artistPicks, resolvingKey, onPlay, showPlays = false)
            }
        }
    }
    when (val popular = sections.popular) {
        UiState.Loading -> {
            sectionHeader("Popular in $genreName", null)
            item(key = "popular-loading") { SectionLoading("Loading Last.fm's chart…") }
        }
        is UiState.Error -> {
            sectionHeader("Popular in $genreName", null)
            item(key = "popular-error") { SectionMessage(popular.message, onRetry) }
        }
        UiState.Empty -> Unit
        is UiState.Content -> {
            sectionHeader("Popular in $genreName", "Most played on Last.fm")
            onlineRows("popular", popular.data, resolvingKey, onPlay, showPlays = false)
        }
    }
}

private fun LazyListScope.sectionHeader(title: String, subtitle: String?) {
    item(key = "header:$title", contentType = "header") {
        Column(Modifier.fillMaxWidth().animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.semantics { heading() })
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun LazyListScope.onlineRows(
    section: String,
    tracks: List<LastFmTrackPlayCount>,
    resolvingKey: String?,
    onPlay: (LastFmTrackPlayCount) -> Unit,
    showPlays: Boolean,
) {
    items(tracks.size, key = { "$section:${tracks[it].key()}#$it" }, contentType = { "online" }) { index ->
        val track = tracks[index]
        OnlineTrackRow(
            track = track,
            resolving = resolvingKey == track.key(),
            enabled = resolvingKey == null,
            showPlays = showPlays,
            onClick = { onPlay(track) },
            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnlineTrackRow(
    track: LastFmTrackPlayCount,
    resolving: Boolean,
    enabled: Boolean,
    showPlays: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button) {
                haptic.quickClick()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(track.artworkUrl, null, Modifier.size(52.dp), InamiArtworkShapes.thumbnail)
            if (resolving) LoadingIndicator(Modifier.size(40.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(track.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (showPlays && track.playCount > 0) "${track.artist} · ${countOf(track.playCount, "play")}" else track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.Cloud,
            contentDescription = "Online",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionLoading(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingIndicator(Modifier.size(32.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionMessage(text: String, onRetry: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = text,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        label = "genreSectionMessage",
    ) { message ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        onRetry()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Retry", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}
