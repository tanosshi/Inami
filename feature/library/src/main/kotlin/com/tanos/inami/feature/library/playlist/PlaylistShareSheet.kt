package com.tanos.inami.feature.library.playlist

import com.tanos.inami.designsystem.component.AppMessages
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SpotifyCollection
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.YOUTUBE_LIBRARY_SONGS_ID
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.rememberSaveable
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import com.tanos.inami.common.removeIfEmpty

/** Where a playlist lives online, so the share sheet can offer its link. */
internal data class PlaylistLink(val service: String, val url: String)

/** Null for the liked and library songs, which nobody else can open. */
internal fun onlinePlaylistLink(remotePlaylistId: String): PlaylistLink? = when {
    remotePlaylistId == SpotifyIds.LIKED_SONGS || remotePlaylistId == YOUTUBE_LIBRARY_SONGS_ID -> null
    OnlineService.ofPlaylist(remotePlaylistId) == OnlineService.SPOTIFY -> spotifyPlaylistLink(remotePlaylistId.substringAfterLast(':'))
    else -> youtubeMusicPlaylistLink(remotePlaylistId)
}

private fun youtubeMusicPlaylistLink(remotePlaylistId: String) = PlaylistLink(
    service = "YouTube Music",
    url = "https://music.youtube.com/playlist?list=${remotePlaylistId.removePrefix("VL")}",
)

internal fun spotifyPlaylistLink(spotifyPlaylistId: String) = PlaylistLink(
    service = "Spotify",
    url = (SpotifyCollection.ofKey(spotifyPlaylistId) ?: SpotifyCollection(spotifyPlaylistId, isAlbum = false)).url,
)

internal sealed interface PlaylistShareSongs {
    data object Loading : PlaylistShareSongs
    data object Failed : PlaylistShareSongs
    data class Ready(val songs: List<Song>, val onlineTracks: List<RemoteTrack>) : PlaylistShareSongs {
        val count: Int get() = songs.size + onlineTracks.size
    }
}

internal data class PlaylistShareContent(val songs: PlaylistShareSongs.Ready, val link: PlaylistLink?)

private fun songLine(artist: String?, title: String): String =
    if (artist.isNullOrBlank()) title else "$artist - $title"

internal fun playlistSongLines(songs: List<Song>, onlineTracks: List<RemoteTrack>): String =
    (songs.map { songLine(it.artist, it.title) } + onlineTracks.map { songLine(it.artist, it.title) })
        .joinToString("\n")

internal fun buildPlaylistShareText(
    name: String,
    songs: List<Song>,
    onlineTracks: List<RemoteTrack> = emptyList(),
    link: PlaylistLink? = null,
): String = buildString {
    append(name)
    val lines = playlistSongLines(songs, onlineTracks)
    if (lines.isNotEmpty()) append("\n\n").append(lines)
    if (link != null) append("\n\n").append(link.url)
}

internal fun buildM3u(songs: List<Song>, onlineTracks: List<RemoteTrack>): String = buildString {
    appendLine("#EXTM3U")
    songs.forEach { song ->
        appendLine("#EXTINF:${song.durationMs / 1_000},${songLine(song.artist, song.title)}")
        appendLine(song.sourceUri)
    }
    onlineTracks.forEach { track ->
        appendLine("#EXTINF:${track.durationMs / 1_000},${songLine(track.artist, track.title)}")
        appendLine(track.sourceUrl)
    }
}

/** Library long-press entry: loads the songs and any link itself, the sheet opens straight away. */
@Composable
internal fun LibraryPlaylistShareSheet(
    playlist: Playlist,
    viewModel: PlaylistViewModel,
    onDismiss: () -> Unit,
) {
    var attempt by remember(playlist.id) { mutableIntStateOf(0) }
    val state by produceState<Pair<PlaylistShareSongs, PlaylistLink?>>(PlaylistShareSongs.Loading to null, playlist.id, attempt) {
        value = PlaylistShareSongs.Loading to value.second
        val content = viewModel.localShareContent(playlist.id)
        value = (content?.songs ?: PlaylistShareSongs.Failed) to (content?.link ?: value.second)
    }
    PlaylistShareSheet(
        name = playlist.name,
        artworkModel = playlist.coverModel,
        link = state.second,
        songs = state.first,
        onRetrySongs = { attempt++ },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun OnlineLibraryPlaylistShareSheet(
    playlist: YouTubeMusicPlaylist,
    viewModel: PlaylistViewModel,
    onDismiss: () -> Unit,
) {
    var attempt by remember(playlist.id) { mutableIntStateOf(0) }
    val songs by produceState<PlaylistShareSongs>(PlaylistShareSongs.Loading, playlist.id, attempt) {
        value = PlaylistShareSongs.Loading
        value = viewModel.onlineShareSongs(playlist.id)
    }
    PlaylistShareSheet(
        name = playlist.title,
        artworkModel = playlist.thumbnailUrl,
        link = onlinePlaylistLink(playlist.id),
        songs = songs,
        onRetrySongs = { attempt++ },
        onDismiss = onDismiss,
    )
}

private enum class ExportState { Idle, Saving, Failed }

private const val CopiedFeedbackMs = 2_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistShareSheet(
    name: String,
    artworkModel: Any?,
    link: PlaylistLink?,
    songs: PlaylistShareSongs,
    onRetrySongs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentSongs by rememberUpdatedState(songs)
    var linkCopied by remember { mutableStateOf(false) }
    var namesCopied by remember { mutableStateOf(false) }
    var exportState by remember { mutableStateOf(ExportState.Idle) }
    // Saved: Android can make this sheet again behind the file picker, and then the songs still have to load.
    var exportTo by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(linkCopied) {
        if (linkCopied) {
            delay(CopiedFeedbackMs)
            linkCopied = false
        }
    }
    LaunchedEffect(namesCopied) {
        if (namesCopied) {
            delay(CopiedFeedbackMs)
            namesCopied = false
        }
    }

    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    fun shareText(text: String, chooserTitle: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, name)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }
        close()
    }

    val m3uExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        exportTo = uri?.toString()
        if (uri == null) exportState = ExportState.Idle
    }
    LaunchedEffect(exportTo) {
        val target = exportTo?.let(Uri::parse) ?: return@LaunchedEffect
        exportState = ExportState.Saving
        val ready = snapshotFlow { currentSongs }.first { it !is PlaylistShareSongs.Loading } as? PlaylistShareSongs.Ready
        val saved = withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            runCatching {
                checkNotNull(ready)
                checkNotNull(resolver.openOutputStream(target, "wt")).use { stream ->
                    stream.write(buildM3u(ready.songs, ready.onlineTracks).toByteArray())
                }
            }.onFailure { resolver.removeIfEmpty(target) }.isSuccess
        }
        exportState = if (saved) ExportState.Idle else ExportState.Failed
        if (saved) {
            haptic.successPulse()
            AppMessages.show("Saved $name.m3u")
            close()
        }
        exportTo = null
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            ShareHeader(name = name, artworkModel = artworkModel, link = link, songs = songs)
            AnimatedContent(
                targetState = link,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f))
                        .togetherWith(fadeOut(motion.fastEffects()))
                        .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
                },
                contentKey = { it?.url },
                label = "shareLink",
            ) { shownLink ->
                if (shownLink != null) {
                    LinkCard(
                        link = shownLink,
                        copied = linkCopied,
                        onCopy = {
                            copyToClipboard(context, label = name, text = shownLink.url)
                            haptic.successPulse()
                            linkCopied = true
                        },
                        onShare = {
                            haptic.quickClick()
                            shareText(shownLink.url, "Share playlist link")
                        },
                        modifier = Modifier.padding(top = 20.dp),
                    )
                }
            }
            SegmentedListHeader("Songs")
            AnimatedContent(
                targetState = songs,
                transitionSpec = {
                    fadeIn(motion.effects())
                        .togetherWith(fadeOut(motion.fastEffects()))
                        .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
                },
                contentKey = { it::class },
                label = "shareSongs",
            ) { state ->
                when (state) {
                    PlaylistShareSongs.Loading -> Box(
                        modifier = Modifier.fillMaxWidth().height(SongRowsPlaceholderHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                    PlaylistShareSongs.Failed -> SegmentedListItem(
                        index = 0,
                        count = 1,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        ShareIconTile(
                            icon = Icons.Filled.ErrorOutline,
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        ShareRowText("Couldn't load songs", "Check your connection and try again")
                        FilledTonalButton(onClick = onRetrySongs, shapes = ButtonDefaults.shapes()) {
                            Text("Retry")
                        }
                    }
                    is PlaylistShareSongs.Ready -> SongShareRows(
                        songs = state,
                        namesCopied = namesCopied,
                        exportState = exportState,
                        onShareList = {
                            haptic.quickClick()
                            shareText(buildPlaylistShareText(name, state.songs, state.onlineTracks, link), "Share playlist")
                        },
                        onCopyNames = {
                            copyToClipboard(context, label = name, text = playlistSongLines(state.songs, state.onlineTracks))
                            haptic.successPulse()
                            namesCopied = true
                        },
                        onExport = {
                            haptic.quickClick()
                            exportState = ExportState.Saving
                            runCatching { m3uExporter.launch("$name.m3u") }
                                .onFailure { exportState = ExportState.Failed }
                        },
                    )
                }
            }
        }
    }
}

private val SongRowsPlaceholderHeight = 212.dp

@Composable
private fun ShareHeader(
    name: String,
    artworkModel: Any?,
    link: PlaylistLink?,
    songs: PlaylistShareSongs,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ArtworkImage(
            model = artworkModel,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            shape = cardShape(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val count = (songs as? PlaylistShareSongs.Ready)?.count
            val detail = listOfNotNull(
                link?.service ?: "Local playlist",
                count?.let { if (it == 1) "1 song" else "$it songs" },
            ).joinToString(" · ")
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LinkCard(
    link: PlaylistLink,
    copied: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    // Outer 32 dp, 16 dp padding: the URL well takes 16 dp and the pill buttons sit inside it.
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, cardShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${link.service} link",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = link.url.removePrefix("https://"),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onCopy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = {
                            (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f))
                                .togetherWith(fadeOut(motion.fastEffects()))
                        },
                        label = "copyLink",
                    ) { done ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (done) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(if (done) "Link copied" else "Copy link")
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onShare,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Share")
                }
            }
        }
    }
}

@Composable
private fun SongShareRows(
    songs: PlaylistShareSongs.Ready,
    namesCopied: Boolean,
    exportState: ExportState,
    onShareList: () -> Unit,
    onCopyNames: () -> Unit,
    onExport: () -> Unit,
) {
    val empty = songs.count == 0
    val emptyHint = "This playlist has no songs yet"
    val rowColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListItem(
            index = 0,
            count = 3,
            onClick = onShareList,
            enabled = !empty,
            containerColor = rowColor,
        ) {
            ShareIconTile(Icons.AutoMirrored.Filled.Notes)
            ShareRowText("Send song list", if (empty) emptyHint else "Names as text, to any app")
        }
        SegmentedListItem(
            index = 1,
            count = 3,
            onClick = onCopyNames,
            enabled = !empty,
            containerColor = rowColor,
        ) {
            ShareIconTile(Icons.Filled.ContentCopy)
            ShareRowText(
                title = "Copy song names",
                subtitle = when {
                    empty -> emptyHint
                    namesCopied -> "Copied ${if (songs.count == 1) "1 song" else "${songs.count} songs"}"
                    else -> "Artist - Title, one per line"
                },
            )
            RowTrailingCheck(visible = namesCopied)
        }
        SegmentedListItem(
            index = 2,
            count = 3,
            onClick = { if (exportState != ExportState.Saving) onExport() },
            enabled = !empty,
            containerColor = rowColor,
        ) {
            ShareIconTile(Icons.Filled.SaveAlt)
            ShareRowText(
                title = "Export M3U file",
                subtitle = when {
                    empty -> emptyHint
                    exportState == ExportState.Failed -> "Couldn't save the file. Try again"
                    else -> "A playlist file other players can open"
                },
                subtitleIsError = exportState == ExportState.Failed,
            )
            if (exportState == ExportState.Saving) LoadingIndicator(Modifier.size(32.dp))
        }
    }
}

@Composable
private fun RowScope.RowTrailingCheck(visible: Boolean) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = visible,
        transitionSpec = {
            (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.4f))
                .togetherWith(fadeOut(motion.fastEffects()))
        },
        label = "copiedCheck",
    ) { shown ->
        if (shown) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Copied",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ShareIconTile(
    icon: ImageVector,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    // Squared tile against the pill buttons and the round sheet: the deliberate shape tension.
    Box(
        modifier = Modifier.size(40.dp).background(container, cardShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun RowScope.ShareRowText(title: String, subtitle: String, subtitleIsError: Boolean = false) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (subtitleIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}
