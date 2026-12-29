package com.tanos.inami.feature.streaming.search

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.FocusedResults
import com.tanos.inami.common.TrackGroup
import com.tanos.inami.common.countOf
import com.tanos.inami.common.focusResults
import com.tanos.inami.common.groupTrackVersions
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.PlaylistArtworkFallback
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private const val MIXED_TRACK_LIMIT = 24
private const val TRAILING_ARTIST_LIMIT = 3

@Composable
fun StreamResultsList(
    phase: SearchPhase,
    localResults: List<Song>,
    favoriteSongIds: Set<Long> = emptySet(),
    downloadedTitles: Set<String> = emptySet(),
    resolvingIds: Set<String>,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack) -> Unit,
    onOpenArtist: (RemoteArtist) -> Unit = {},
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    onOpenPlaylistLink: (SearchPlaylistLink) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    filter: SearchFilter = SearchFilter.All,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
    lyricsSearchStatus: LyricsSearchStatus = LyricsSearchStatus.Idle,
    onRetryLyrics: () -> Unit = {},
    idle: SearchIdleContent = SearchIdleContent(),
    onApplyQuery: (String) -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onProviderReady: () -> Unit = {},
    hiddenMusic: String? = null,
    onlineSourceOn: Boolean = true,
    onTrackOptions: ((RemoteTrack) -> Unit)? = null,
) {
    val canSearchOnline = LocalProviders.current.supports(ProviderCapability.SEARCH)
    val gate = LocalProviders.current.uis.firstOrNull { it.providerId == filter.providerId }
    if (gate != null && gate.SearchGate(modifier, contentPadding, onProviderReady)) return
    val normalizedDownloadedTitles = remember(downloadedTitles) {
        downloadedTitles.mapTo(mutableSetOf(), String::normalizedTrackText)
    }
    val remoteTracks = (phase as? SearchPhase.Results)?.tracks.orEmpty()
    val localTrackIndex = remember(localResults) { LocalTrackIndex.from(localResults) }
    val dedupedTracks = remember(remoteTracks, localTrackIndex) {
        dedupeRemoteTracks(remoteTracks, localTrackIndex).distinctBy { it.backend to it.sourceUrl }
    }
    val sourceFilteredTracks = remember(dedupedTracks, filter) {
        when (filter) {
            SearchFilter.Soulseek -> dedupedTracks.filter { it.backend == StreamSource.SOULSEEK }
            SearchFilter.SoundCloud -> dedupedTracks.filter { it.backend == StreamSource.SOUNDCLOUD }
            SearchFilter.YouTubeMusic -> dedupedTracks.filter {
                it.backend != StreamSource.SOULSEEK && it.backend != StreamSource.SOUNDCLOUD
            }
            else -> dedupedTracks.take(MIXED_TRACK_LIMIT)
        }
    }
    val motion = InamiMotion.current
    val groupedTracks = remember(sourceFilteredTracks) { groupTrackVersions(sourceFilteredTracks) }
    var expandedGroups by rememberSaveable(
        stateSaver = listSaver(save = { it.toList() }, restore = { it.toSet() }),
    ) { mutableStateOf(emptySet<String>()) }
    val remoteArtists = (phase as? SearchPhase.Results)?.artists.orEmpty()
    val topArtist = remember(searchQuery, remoteArtists, sourceFilteredTracks) {
        topResultArtist(searchQuery, remoteArtists, sourceFilteredTracks)
    }
    val focused = remember(searchQuery, groupedTracks, topArtist, filter) {
        if (filter == SearchFilter.All && topArtist == null) focusResults(searchQuery, groupedTracks) else FocusedResults(groupedTracks)
    }
    var tailExpanded by rememberSaveable(searchQuery) { mutableStateOf(false) }

    fun LazyListScope.trackGroups(groups: List<TrackGroup>) = items(
        items = groups,
        key = { group -> "track:" + group.key },
        contentType = { "remote-track" },
    ) { group ->
        SearchTrackRow(
            track = group.lead,
            resolvingIds = resolvingIds,
            normalizedDownloadedTitles = normalizedDownloadedTitles,
            onPlay = onPlay,
            onEnqueue = onEnqueue,
            onDownload = onDownload,
            onTrackOptions = onTrackOptions,
            searchQuery = searchQuery,
            modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
        )
        if (group.versions.isNotEmpty()) {
            val expanded = group.key in expandedGroups
            ResultsExpander(
                label = when {
                    expanded -> "Hide versions"
                    group.versions.size == 1 -> "1 more version"
                    else -> "${group.versions.size} more versions"
                },
                expanded = expanded,
                onToggle = {
                    expandedGroups =
                        if (expanded) expandedGroups - group.key else expandedGroups + group.key
                },
            )
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(motion.spatial(), expandFrom = Alignment.Top) +
                    fadeIn(motion.effects()),
                exit = shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top) +
                    fadeOut(motion.effects()),
            ) {
                Column {
                    group.versions.forEach { version ->
                        SearchTrackRow(
                            track = version,
                            resolvingIds = resolvingIds,
                            normalizedDownloadedTitles = normalizedDownloadedTitles,
                            onPlay = onPlay,
                            onEnqueue = onEnqueue,
                            onDownload = onDownload,
                            onTrackOptions = onTrackOptions,
                            searchQuery = searchQuery,
                        )
                    }
                }
            }
        }
    }

    when (phase) {
        SearchPhase.Idle ->
            SearchIdlePage(
                filter = filter,
                idle = idle,
                recentlyAdded = localResults,
                favoriteSongIds = favoriteSongIds,
                normalizedDownloadedTitles = normalizedDownloadedTitles,
                onPlayLocal = onPlayLocal,
                onOpenArtist = onOpenArtist,
                onApplyQuery = onApplyQuery,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                modifier = modifier,
                contentPadding = contentPadding,
            )

        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                val libraryOnly = filter == SearchFilter.Library
                if (phase !is SearchPhase.Results && phase !is SearchPhase.PlaylistLink && localResults.isNotEmpty() && filter != SearchFilter.Artists && filter != SearchFilter.Playlists) {
                    item { SectionLabel(if (libraryOnly) "From your library" else "On this device") }
                    items(
                        items = localResults,
                        key = { song -> "local:${song.id}" },
                        contentType = { "local-track" },
                    ) { song ->
                        LocalSongRow(
                            song = song,
                            isLiked = song.id in favoriteSongIds,
                            isDownloaded = remember(song.title, normalizedDownloadedTitles) { song.title.normalizedTrackText() in normalizedDownloadedTitles },
                            onPlay = { onPlayLocal(song) },
                            searchQuery = searchQuery,
                            lyricsQuery = lyricsQuery,
                            matchedLyrics = matchedLyrics[song.id].orEmpty(),
                        )
                    }
                }

                val searchesLibrary = filter == SearchFilter.All || libraryOnly
                // The online search has its own indicator; one at a time is enough.
                val showsLyricsStatus = searchesLibrary && phase !is SearchPhase.PlaylistLink && when (lyricsSearchStatus) {
                    LyricsSearchStatus.Idle -> false
                    LyricsSearchStatus.Searching -> libraryOnly || phase !is SearchPhase.Loading
                    LyricsSearchStatus.Failed -> true
                }
                if (showsLyricsStatus) {
                    item(key = "lyrics-search-status", contentType = "lyrics-search-status") {
                        LyricsSearchRow(
                            failed = lyricsSearchStatus == LyricsSearchStatus.Failed,
                            onRetry = onRetryLyrics,
                            modifier = Modifier.animateItem(motion.effects(), motion.spatial(), motion.effects()),
                        )
                    }
                }

                if (libraryOnly && phase !is SearchPhase.Results) {
                    if (localResults.isEmpty() && lyricsSearchStatus != LyricsSearchStatus.Searching) {
                        item { InlineMessage("Nothing found in your library") }
                    }
                } else when (phase) {
                    is SearchPhase.PlaylistLink -> {
                        item(key = "playlist-link-label") {
                            SectionLabel(phase.link.label)
                        }
                        item(key = "playlist-link", contentType = "playlist") {
                            PlaylistLinkRow(
                                link = phase.link,
                                loading = phase.loading,
                                detailsFailed = phase.detailsFailed,
                                onClick = { onOpenPlaylistLink(phase.link) },
                            )
                        }
                    }
                    SearchPhase.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                    SearchPhase.Empty -> {
                        val nothing = if (localResults.isEmpty()) "No results found" else "No online results"
                        val message = when {
                            onlineSourceOn && hiddenMusic != null ->
                                "$nothing. You chose to hide $hiddenMusic in Settings › Accounts & sources."
                            onlineSourceOn -> nothing
                            // Nobody was asked online, so the songs found on the device are the whole answer.
                            localResults.isNotEmpty() -> null
                            canSearchOnline -> "Not in your library. To search online too, turn on a source in Settings › Accounts & sources."
                            else -> nothing
                        }
                        if (message != null) item { InlineMessage(message) }
                    }
                    is SearchPhase.Error -> {
                        if (shouldShowOnlineSearchError(phase.reason)) {
                            item { InlineMessage("Online search failed. ${phase.reason}") }
                        }
                    }
                    is SearchPhase.Results -> {
                        val showArtists = filter == SearchFilter.All || filter == SearchFilter.Artists
                        val showRemoteTracks = filter == SearchFilter.All ||
                            filter == SearchFilter.Soulseek ||
                            filter == SearchFilter.SoundCloud ||
                            filter == SearchFilter.YouTubeMusic
                        val playlistsOnly = filter == SearchFilter.Playlists
                        val showPlaylists = playlistsOnly || filter == SearchFilter.All || filter == SearchFilter.YouTubeMusic
                        val showLocalTracks = filter == SearchFilter.All || filter == SearchFilter.Library
                        if (showArtists && phase.artists.isNotEmpty() && (filter != SearchFilter.All || topArtist != null)) {
                            item { SectionLabel(if (filter == SearchFilter.All) "Top result" else "Artists") }
                            if (topArtist != null && filter == SearchFilter.All) {
                                item(
                                    key = "top:${topArtist.sourceId}",
                                    contentType = "artist",
                                ) {
                                    RemoteArtistRow(topArtist, onOpenArtist, searchQuery)
                                }
                            } else {
                                items(
                                    items = phase.artists,
                                    key = RemoteArtist::sourceId,
                                    contentType = { "artist" },
                                ) { artist ->
                                    RemoteArtistRow(artist, onOpenArtist, searchQuery)
                                }
                            }
                        }
                        if (showLocalTracks && localResults.isNotEmpty()) {
                            item { SectionLabel(if (filter == SearchFilter.Library) "From your library" else "On this device") }
                            items(
                                items = localResults,
                                key = { song -> "local:${song.id}" },
                                contentType = { "local-track" },
                            ) { song ->
                                LocalSongRow(
                                    song = song,
                                    isLiked = song.id in favoriteSongIds,
                                    isDownloaded = remember(song.title, normalizedDownloadedTitles) { song.title.normalizedTrackText() in normalizedDownloadedTitles },
                                    onPlay = { onPlayLocal(song) },
                                    searchQuery = searchQuery,
                                    lyricsQuery = lyricsQuery,
                                    matchedLyrics = matchedLyrics[song.id].orEmpty(),
                                )
                            }
                        }
                        if (showRemoteTracks && sourceFilteredTracks.isNotEmpty()) {
                            item {
                                SectionLabel(
                                    when (filter) {
                                        SearchFilter.Soulseek -> "Soulseek"
                                        SearchFilter.SoundCloud -> "SoundCloud"
                                        SearchFilter.YouTubeMusic -> "YouTube Music"
                                        else -> "Songs"
                                    },
                                )
                            }
                            trackGroups(focused.shown)
                            if (focused.tail.isNotEmpty()) {
                                item(key = "tail-expander", contentType = "results-expander") {
                                    ResultsExpander(
                                        label = if (tailExpanded) "Show fewer" else "Show ${focused.tail.size} more results",
                                        expanded = tailExpanded,
                                        onToggle = { tailExpanded = !tailExpanded },
                                        startPadding = 16.dp,
                                        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
                                    )
                                }
                                if (tailExpanded) trackGroups(focused.tail)
                            }
                        }
                        if (filter == SearchFilter.All && topArtist == null && phase.artists.isNotEmpty()) {
                            item { SectionLabel("Artists") }
                            items(
                                items = phase.artists.take(TRAILING_ARTIST_LIMIT),
                                key = { artist -> "artist:${artist.sourceId}" },
                                contentType = { "artist" },
                            ) { artist ->
                                RemoteArtistRow(artist, onOpenArtist, searchQuery)
                            }
                        }
                        if (showPlaylists && phase.playlists.isNotEmpty()) {
                            item {
                                if (!playlistsOnly) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                SectionLabel("Playlists")
                            }
                            items(
                                items = phase.playlists,
                                key = { playlist -> "playlist:${playlist.id}" },
                                contentType = { "playlist" },
                            ) { playlist ->
                                OnlinePlaylistSearchRow(
                                    playlist = playlist,
                                    onClick = { onOpenPlaylist(playlist) },
                                )
                            }
                        }

                        val filterStillSearching = phase.isIncremental && (
                            (filter == SearchFilter.Artists && phase.artists.isEmpty()) ||
                                (filter == SearchFilter.Soulseek && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.SoundCloud && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.YouTubeMusic && sourceFilteredTracks.isEmpty() && phase.playlists.isEmpty()) ||
                                (playlistsOnly && phase.playlists.isEmpty())
                            )
                        if (filterStillSearching) {
                            item(key = "filter-searching") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    LoadingIndicator()
                                    Text(
                                        text = "Searching ${filter.label}…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else if (phase.isIncremental && !libraryOnly) {
                            item(key = "incremental-loading") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LoadingIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }

                        val libraryEmpty = libraryOnly && localResults.isEmpty()
                        val onlineEmpty = !phase.isIncremental && (
                            (filter == SearchFilter.Artists && phase.artists.isEmpty()) ||
                                (filter == SearchFilter.Soulseek && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.SoundCloud && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.YouTubeMusic && sourceFilteredTracks.isEmpty() && phase.playlists.isEmpty()) ||
                                (playlistsOnly && phase.playlists.isEmpty())
                            )
                        if (libraryEmpty || onlineEmpty) {
                            item { InlineMessage("No ${filter.label.lowercase()} found") }
                        }
                    }
                    SearchPhase.Idle -> Unit
                }
            }
    }
}

@Composable
private fun PlaylistLinkRow(
    link: SearchPlaylistLink,
    loading: Boolean,
    detailsFailed: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val meta = remember(link) { playlistLinkMeta(link) }
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
            .clickable {
                haptic.quickClick()
                onClick()
            },
        headlineContent = {
            Text(link.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = when {
            loading -> null
            detailsFailed -> {
                { Text("Couldn't load details. Tap to open anyway.", color = MaterialTheme.colorScheme.error) }
            }
            else -> {
                {
                    Column {
                        if (meta.isNotEmpty()) Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        link.description?.let { description ->
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        leadingContent = {
            Crossfade(
                targetState = if (loading) null else link.thumbnailUrl.orEmpty(),
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                modifier = Modifier.size(52.dp),
                label = "playlist-link-art",
            ) { artwork ->
                Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    when {
                        artwork == null -> LoadingIndicator(modifier = Modifier.size(36.dp))
                        else -> ArtworkImage(
                            model = artwork.takeIf(String::isNotEmpty),
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            shape = InamiArtworkShapes.compact,
                            fallbackIcon = { PlaylistArtworkFallback() },
                        )
                    }
                }
            }
        },
    )
}

private fun playlistLinkMeta(link: SearchPlaylistLink): String = buildString {
    link.owner?.let { append(it) }
    link.trackCount?.let { count ->
        if (isNotEmpty()) append(" · ")
        append(if (count == 1) "1 song" else "$count songs")
    }
}

@Composable
private fun OnlinePlaylistSearchRow(
    playlist: YouTubeMusicPlaylist,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable {
            haptic.quickClick()
            onClick()
        },
        headlineContent = { Text(playlist.title, maxLines = 1) },
        supportingContent = {
            Text(playlist.trackCount?.let { countOf(it, "song") } ?: "YouTube Music playlist")
        },
        leadingContent = {
            ArtworkImage(
                model = playlist.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                shape = InamiArtworkShapes.compact,
                fallbackIcon = { PlaylistArtworkFallback() },
            )
        },
    )
}

@Composable
private fun SearchTrackRow(
    track: RemoteTrack,
    resolvingIds: Set<String>,
    normalizedDownloadedTitles: Set<String>,
    onPlay: (RemoteTrack) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack) -> Unit,
    onTrackOptions: ((RemoteTrack) -> Unit)?,
    searchQuery: String,
    modifier: Modifier = Modifier,
) {
    RemoteTrackRow(
        track = track,
        isResolving = track.sourceId in resolvingIds,
        isLiked = false,
        isDownloaded = remember(track.title, normalizedDownloadedTitles) { track.title.normalizedTrackText() in normalizedDownloadedTitles },
        onPlay = { onPlay(track) },
        onEnqueue = { onEnqueue(track) },
        onDownload = { onDownload(track) },
        modifier = modifier,
        searchQuery = searchQuery,
        onShowOptions = onTrackOptions?.let { open -> { open(track) } },
    )
}

@Composable
private fun ResultsExpander(
    label: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    startPadding: Dp = 76.dp,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val turn by animateFloatAsState(
        targetValue = if (expanded) HALF_TURN else 0f,
        animationSpec = motion.spatial(),
        label = "expander-chevron",
    )
    val corner by animateDpAsState(
        targetValue = if (pressed) EXPANDER_PRESSED_CORNER else EXPANDER_CORNER,
        animationSpec = motion.fastSpatial(),
        label = "expander-corner",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(cardShape(corner))
            .clickable(interactionSource = interactionSource, indication = ripple()) {
                haptic.quickClick()
                onToggle()
            }
            .padding(start = startPadding, end = 16.dp, top = 4.dp, bottom = 4.dp)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = Icons.Filled.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(18.dp).rotate(turn),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val EXPANDER_CORNER = 12.dp
private val EXPANDER_PRESSED_CORNER = 20.dp
private const val HALF_TURN = 180f

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
    )
}

internal fun shouldShowOnlineSearchError(reason: String): Boolean =
    !reason.contains("offline mode", ignoreCase = true)

@Composable
private fun LyricsSearchRow(failed: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!failed) {
            LoadingIndicator(Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = if (failed) "The lyrics couldn't be searched" else "Searching the lyrics",
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (failed) {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onRetry()
                },
            ) { Text("Try again") }
        }
    }
}

@Composable
private fun InlineMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun RemoteArtistRow(
    artist: RemoteArtist,
    onClick: (RemoteArtist) -> Unit,
    searchQuery: String,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable {
            haptic.quickClick()
            onClick(artist)
        }.padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            model = artist.imageUrl,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(artist.name, searchQuery) { highlightSearchMatch(artist.name, searchQuery) },
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Artist",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun LocalSongRow(
    song: Song,
    isLiked: Boolean,
    isDownloaded: Boolean,
    onPlay: () -> Unit,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: List<String> = emptyList(),
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.quickClick()
                onPlay()
            }
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = InamiArtworkShapes.compact,
            )
            Column(modifier = Modifier.weight(1f)) {
                val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary)
                Text(
                    text = remember(song.title, searchQuery, highlight) { highlightSearchMatch(song.title, searchQuery, highlight) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TrackStatusIcons(isLiked = isLiked, isDownloaded = isDownloaded)
                    Text(
                        text = remember(song.artist, song.album, searchQuery, highlight) {
                            highlightSearchMatch(
                                listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                                searchQuery,
                                highlight,
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        
        if (lyricsQuery != null && matchedLyrics.isNotEmpty()) {
            matchedLyrics.forEach { line ->
                val highlightedText = remember(line, lyricsQuery) {
                    if (lyricsQuery.isNotBlank()) highlightSearchMatch(line, lyricsQuery) else AnnotatedString(line)
                }
                Text(
                    text = highlightedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 60.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    InamiEmptyState(
        message = title,
        modifier = modifier,
        icon = icon,
        hint = body,
        actionLabel = actionLabel,
        onAction = onAction,
    )
}

@Preview(showBackground = true)
@Composable
private fun StreamResultsListPreview() {
    val localSongs = listOf(
        Song(1, "Resonance", "Home", "Odyssey", 212_000, sourceUri = "content://1", source = SongSource.LOCAL)
    )
    val remoteTracks = listOf(
        RemoteTrack(
            sourceId = "abc",
            sourceUrl = "https://youtube.com/abc",
            title = "Moonlight Sunrise",
            artist = "TWICE",
            durationMs = 180_000,
            backend = StreamSource.YT_DLP
        )
    )
    InamiTheme {
        StreamResultsList(
            phase = SearchPhase.Results(
                tracks = remoteTracks,
                artists = listOf(
                    RemoteArtist(
                        sourceId = "deezer:161553",
                        name = "TWICE",
                        imageUrl = "https://cdn-images.dzcdn.net/images/artist/example/250x250.jpg",
                    )
                ),
            ),
            localResults = localSongs,
            resolvingIds = emptySet(),
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = {}
        )
    }
}
