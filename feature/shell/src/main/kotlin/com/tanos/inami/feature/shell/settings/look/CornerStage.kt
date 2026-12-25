package com.tanos.inami.feature.shell.settings.look

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.LocalMiniPlayerStretch
import com.tanos.inami.designsystem.component.LocalPlayerSharedTransition
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.CornersPreview
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.designsystem.theme.rememberMorphingCorners
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.shells.InamiBottomNavBar
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.CornerArea
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song

/** What the stage has on it: a bit of everything, or the parts of one area. */
internal data class CornerScene(val area: CornerArea?, val window: CornerPart = CornerPart.DIALOG)

/**
 * The app's own components with the corners being edited. It is a picture: touches, keyboard focus and screen readers
 * don't reach the parts. [dragging] follows the finger, everything else morphs.
 */
@Composable
internal fun CornerStage(
    corners: CornerSettings,
    scene: CornerScene,
    songs: List<Song>,
    dragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.corners_preview)
    val shown = rememberMorphingCorners(corners, follow = dragging)
    CompositionLocalProvider(LocalPlayerSharedTransition provides null, LocalMiniPlayerStretch provides null) {
        CornersPreview(shown) {
            Surface(
                shape = cardShape(32.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = modifier
                    .clearAndSetSemantics { contentDescription = description }
                    .focusProperties { onEnter = { cancelFocusChange() } }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    },
            ) {
                AnimatedContent(
                    targetState = scene,
                    transitionSpec = InamiMotion.current.crossfade(),
                    contentAlignment = Alignment.Center,
                    label = "cornerScene",
                    modifier = Modifier.fillMaxSize(),
                ) { current ->
                    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                        when (current.area) {
                            null -> OverviewScene(songs)
                            CornerArea.COVERS -> CoversScene(songs)
                            CornerArea.BARS -> BarsScene(songs)
                            CornerArea.LISTS -> ListsScene(songs)
                            CornerArea.CONTROLS -> ControlsScene()
                            CornerArea.WINDOWS -> WindowScene(current.window)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewScene(songs: List<Song>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SongRows(songs, count = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {}, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.corners_sample_play)) }
            SampleChip()
            Spacer(Modifier.weight(1f))
            Badge()
        }
        SampleMiniPlayer(songs)
    }
}

@Composable
private fun CoversScene(songs: List<Song>) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Cover(songs.getOrNull(1), Modifier.size(56.dp), InamiArtworkShapes.thumbnail)
        Cover(songs.getOrNull(2), Modifier.size(96.dp), InamiArtworkShapes.tile)
        Cover(songs.firstOrNull(), Modifier.weight(1f, fill = false).widthIn(max = 152.dp).size(152.dp), InamiArtworkShapes.hero)
    }
}

@Composable
private fun BarsScene(songs: List<Song>) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SampleMiniPlayer(songs)
        val tabs = remember { listOf(Home, Tracks, Albums, Playlists) }
        InamiBottomNavBar(
            style = BottomBarStyle.FLOATING,
            tabs = tabs,
            pagerState = rememberPagerState { tabs.size },
            selectedIndex = 0,
            enabled = true,
            onSelect = {},
            navigationBarInset = false,
        )
    }
}

@Composable
private fun ListsScene(songs: List<Song>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1.6f)) { SongRows(songs, count = PREVIEW_SONGS) }
        Surface(shape = cardShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.weight(1f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Badge()
                Text(
                    CornerPart.CARD.label,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlsScene() {
    val choices = listOf(stringResource(R.string.corners_sample_songs), stringResource(R.string.corners_sample_albums))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {}, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.corners_sample_play)) }
            SampleChip()
            Spacer(Modifier.weight(1f))
            Badge()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            InamiConnectedChoiceGroup(
                options = choices,
                selected = choices.first(),
                onSelect = {},
                label = { it },
                modifier = Modifier.weight(1f),
            )
            FloatingActionButton(onClick = {}, containerColor = MaterialTheme.colorScheme.tertiaryContainer) { Icon(Icons.Rounded.Add, contentDescription = null) }
        }
        TextField(
            value = "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.corners_sample_field)) },
            shape = partShape(CornerPart.FIELD),
            colors = TextFieldDefaults.colors(
                unfocusedIndicatorColor = Color.Transparent,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WindowScene(window: CornerPart) {
    when (window) {
        CornerPart.SHEET -> SheetSample()
        CornerPart.MENU -> MenuSample()
        CornerPart.MESSAGE -> Snackbar(shape = partShape(CornerPart.MESSAGE)) { Text(stringResource(R.string.corners_sample_message)) }
        else -> DialogSample()
    }
}

@Composable
private fun DialogSample() {
    Surface(
        shape = partShape(CornerPart.DIALOG),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(stringResource(R.string.corners_sample_dialog), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.corners_sample_dialog_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
            )
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {}, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
                TextButton(onClick = {}, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_apply)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetSample() {
    Box(Modifier.fillMaxSize().padding(top = 32.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(
            shape = partTopShape(CornerPart.SHEET),
            color = BottomSheetDefaults.ContainerColor,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxSize(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BottomSheetDefaults.DragHandle()
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf(R.string.corners_sample_play_next, R.string.corners_sample_add).forEach { label ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Badge()
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuSample() {
    val colors = MaterialTheme.colorScheme
    Surface(shape = partShape(CornerPart.MENU), color = colors.surfaceContainerHigh, modifier = Modifier.width(220.dp)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(R.string.corners_sample_play_next, R.string.corners_sample_add, R.string.corners_sample_share).forEachIndexed { index, label ->
                val picked = index == 0
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (picked) colors.onTertiaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (picked) colors.tertiaryContainer else Color.Transparent, partShape(CornerPart.MENU, 20.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun SongRows(songs: List<Song>, count: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(count) { index ->
            val song = songs.getOrNull(index)
            SegmentedListItem(index = index, count = count) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(song, Modifier.size(40.dp), InamiArtworkShapes.thumbnail)
                    Column {
                        Text(
                            song?.title ?: stringResource(R.string.corners_sample_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song?.artist ?: stringResource(R.string.corners_sample_artist),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SampleMiniPlayer(songs: List<Song>) {
    val title = stringResource(R.string.corners_sample_title)
    val artist = stringResource(R.string.corners_sample_artist)
    val song = songs.firstOrNull() ?: remember(title, artist) {
        Song(id = -1L, title = title, artist = artist, album = "", durationMs = SAMPLE_LENGTH_MS, sourceUri = "")
    }
    val position = remember { mutableStateOf(PlaybackPositionState(positionMs = SAMPLE_LENGTH_MS / 3, bufferedPositionMs = SAMPLE_LENGTH_MS)) }
    MiniPlayerBar(
        state = remember(song) { PlaybackState(currentSong = song, durationMs = SAMPLE_LENGTH_MS, positionMs = SAMPLE_LENGTH_MS / 3) },
        onPlayPause = {},
        onSkipNext = {},
        onClick = {},
        livePosition = position,
        includeNavigationBarInset = false,
    )
}

@Composable
private fun Cover(song: Song?, modifier: Modifier, shape: Shape) {
    ArtworkImage(model = song?.artworkUri, contentDescription = null, modifier = modifier, shape = shape)
}

@Composable
private fun SampleChip() {
    FilterChip(
        selected = false,
        onClick = {},
        label = { Text(stringResource(R.string.corners_sample_chip)) },
        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@Composable
private fun Badge() {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondary, badgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary, modifier = Modifier.size(20.dp))
    }
}

private const val SAMPLE_LENGTH_MS = 180_000L
