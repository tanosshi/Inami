package com.tanos.inami.feature.shell.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDecorativeShape
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.ArtistMusicRow
import com.tanos.inami.feature.shell.ArtistMusicSort
import com.tanos.inami.feature.shell.ArtistPlayRequest
import com.tanos.inami.feature.shell.ArtistReleaseUi
import com.tanos.inami.feature.shell.ArtistSongUi
import com.tanos.inami.feature.shell.NowPlayingStream
import com.tanos.inami.feature.shell.countOf
import com.tanos.inami.feature.shell.listeningTime

/** What a tap on a release header does: fold its songs away, or open its own page. */
internal enum class ReleaseHeaderAction { TOGGLE, OPEN }

/** Page frame of the artist music screens. The bar takes over the artist's name once the hero scrolls away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistMusicScaffold(
    title: String,
    listState: LazyListState,
    snackbar: SnackbarHostState,
    contentPadding: PaddingValues,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val heroGone by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val motion = InamiMotion.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = contentPadding.calculateBottomPadding())) },
        topBar = {
            InamiTopBar(
                title = {
                    AnimatedVisibility(visible = heroGone, enter = fadeIn(motion.effects()), exit = fadeOut(motion.effects())) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
                actions = actions,
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = MAX_CONTENT_WIDTH).fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                content = content,
            )
        }
    }
}

@Composable
internal fun ArtistMusicHero(
    name: String,
    summary: String,
    artwork: Any?,
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    preparing: ArtistPlayRequest? = null,
    trailing: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ArtworkImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.size(112.dp),
                shape = InamiDecorativeShape,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 36.sp),
                    modifier = Modifier.heightIn(max = 88.dp).semantics { heading() },
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayButtons(enabled, preparing, onPlay, onShuffle, Modifier.weight(1f))
            trailing()
        }
    }
}

/** Play and shuffle in one group: the pressed button widens and its neighbour gives way. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayButtons(
    enabled: Boolean,
    preparing: ArtistPlayRequest?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val playInteraction = remember { MutableInteractionSource() }
    val shuffleInteraction = remember { MutableInteractionSource() }
    val height = ButtonDefaults.MediumContainerHeight
    val padding = PaddingValues(horizontal = 16.dp)
    val play = {
        haptic.successPulse()
        onPlay()
    }
    val shuffle = {
        haptic.successPulse()
        onShuffle()
    }
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        customItem(
            buttonGroupContent = {
                Button(
                    onClick = play,
                    enabled = enabled,
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = padding,
                    interactionSource = playInteraction,
                    modifier = Modifier.weight(1f).heightIn(min = height).animateWidth(playInteraction),
                ) { PlayButtonLabel(Icons.Filled.PlayArrow, "Play", preparing == ArtistPlayRequest.PLAY) }
            },
            menuContent = { menuState ->
                DropdownMenuItem(text = { Text("Play") }, enabled = enabled, onClick = { menuState.dismiss(); play() })
            },
        )
        customItem(
            buttonGroupContent = {
                FilledTonalButton(
                    onClick = shuffle,
                    enabled = enabled,
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = padding,
                    interactionSource = shuffleInteraction,
                    modifier = Modifier.weight(1f).heightIn(min = height).animateWidth(shuffleInteraction),
                ) { PlayButtonLabel(Icons.Filled.Shuffle, "Shuffle", preparing == ArtistPlayRequest.SHUFFLE) }
            },
            menuContent = { menuState ->
                DropdownMenuItem(text = { Text("Shuffle") }, enabled = enabled, onClick = { menuState.dismiss(); shuffle() })
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayButtonLabel(icon: ImageVector, label: String, busy: Boolean) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (busy) {
            LoadingIndicator(
                color = LocalContentColor.current,
                modifier = Modifier.size(24.dp).semantics { stateDescription = "Loading songs" },
            )
        } else {
            Icon(icon, contentDescription = null)
        }
    }
    Spacer(Modifier.width(8.dp))
    Text(label, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
}

/** What the list shows and how it is sorted. Sits on the page colour so rows pass under it while it is pinned. */
@Composable
internal fun <T> ArtistMusicToolbar(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    sort: ArtistMusicSort,
    onSort: (ArtistMusicSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (options.size > 1) {
                InamiConnectedChoiceGroup(
                    options = options,
                    selected = selected,
                    onSelect = onSelect,
                    label = label,
                    modifier = Modifier.weight(1f),
                )
                SortButton(sort, onSort, compact = true)
            } else {
                Spacer(Modifier.weight(1f))
                SortButton(sort, onSort, compact = false)
            }
        }
    }
}

@Composable
private fun SortButton(sort: ArtistMusicSort, onSort: (ArtistMusicSort) -> Unit, compact: Boolean) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    val show = {
        haptic.quickClick()
        open = true
    }
    Box {
        if (compact) {
            InamiTooltip("Sort") {
                FilledTonalIconButton(onClick = show, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort, ${sort.label}")
                }
            }
        } else {
            FilledTonalButton(onClick = show, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(sort.label, style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ArtistMusicSort.entries.forEach { option ->
                InamiDropdownMenuItem(
                    text = option.label,
                    selected = option == sort,
                    onClick = {
                        open = false
                        if (option != sort) {
                            haptic.quickClick()
                            onSort(option)
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun LazyItemScope.ArtistMusicRowItem(
    row: ArtistMusicRow,
    headerAction: ReleaseHeaderAction,
    nowPlaying: NowPlayingStream,
    resolving: Set<String>,
    onRelease: (ArtistReleaseUi) -> Unit,
    onPlayRelease: (ArtistReleaseUi) -> Unit,
    onRetryRelease: (ArtistReleaseUi) -> Unit,
    onSong: (ArtistSongUi) -> Unit,
    onSongOptions: (ArtistSongUi) -> Unit,
) {
    val motion = InamiMotion.current
    val placed = Modifier.animateItem(
        fadeInSpec = motion.effects(),
        placementSpec = motion.spatial(),
        fadeOutSpec = motion.effects(),
    )
    when (row) {
        is ArtistMusicRow.Section -> SectionTitle(row, placed)
        is ArtistMusicRow.ReleaseHeader -> ReleaseHeaderItem(row, headerAction, onRelease, onPlayRelease, onRetryRelease, placed)
        is ArtistMusicRow.ReleaseSong -> SongItem(
            song = row.song,
            index = row.index,
            count = row.count,
            showArtwork = false,
            current = row.song.mediaKey == nowPlaying.mediaKey,
            playing = nowPlaying.isPlaying,
            resolving = row.song.mediaKey in resolving,
            onClick = { onSong(row.song) },
            onOptions = { onSongOptions(row.song) },
            modifier = placed,
        )
        is ArtistMusicRow.SoloRelease -> {
            val song = row.release.songs?.firstOrNull()
            SoloReleaseItem(
                row = row,
                song = song,
                current = song != null && song.mediaKey == nowPlaying.mediaKey,
                playing = nowPlaying.isPlaying,
                resolving = song != null && song.mediaKey in resolving,
                onClick = {
                    when {
                        song != null -> onSong(song)
                        row.release.failed -> onRetryRelease(row.release)
                        else -> onPlayRelease(row.release)
                    }
                },
                onOptions = song?.let { { onSongOptions(it) } },
                modifier = placed,
            )
        }
        is ArtistMusicRow.LooseSong -> SongItem(
            song = row.song,
            index = row.index,
            count = row.count,
            showArtwork = true,
            current = row.song.mediaKey == nowPlaying.mediaKey,
            playing = nowPlaying.isPlaying,
            resolving = row.song.mediaKey in resolving,
            onClick = { onSong(row.song) },
            onOptions = { onSongOptions(row.song) },
            modifier = placed,
        )
    }
}

@Composable
private fun SectionTitle(row: ArtistMusicRow.Section, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Text(
            row.count.toString(),
            style = MaterialTheme.typography.labelLarge.tabularFigures(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReleaseHeaderItem(
    row: ArtistMusicRow.ReleaseHeader,
    action: ReleaseHeaderAction,
    onRelease: (ArtistReleaseUi) -> Unit,
    onPlay: (ArtistReleaseUi) -> Unit,
    onRetry: (ArtistReleaseUi) -> Unit,
    modifier: Modifier,
) {
    val release = row.release
    val haptic = LocalHapticController.current
    val songs = release.songs
    val clickable = if (action == ReleaseHeaderAction.OPEN) release.hasPage else !songs.isNullOrEmpty()
    SegmentedListItem(
        index = 0,
        count = row.count,
        onClick = if (!clickable) null else {
            {
                if (action == ReleaseHeaderAction.OPEN) haptic.quickClick() else haptic.accordionUnfold()
                onRelease(release)
            }
        },
        onClickLabel = when {
            action == ReleaseHeaderAction.OPEN -> "Open album"
            row.expanded -> "Hide songs"
            else -> "Show songs"
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentPadding = PaddingValues(HEADER_PADDING),
        modifier = modifier.padding(top = GROUP_SPACING),
    ) {
        ArtworkImage(release.artwork, null, Modifier.size(72.dp), HeaderArtworkShape)
        Column(Modifier.weight(1f)) {
            Text(
                release.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                release.summary(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (release.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (clickable) HeaderActionIcon(action, row.expanded)
            when {
                release.failed -> InamiTooltip("Try again") {
                    FilledTonalIconButton(
                        onClick = { haptic.quickClick(); onRetry(release) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Filled.Refresh, contentDescription = "Load ${release.title} again") }
                }
                songs == null -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(32.dp))
                }
                songs.isNotEmpty() -> InamiTooltip("Play ${release.title}") {
                    FilledTonalIconButton(
                        onClick = { haptic.successPulse(); onPlay(release) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play ${release.title}") }
                }
            }
        }
    }
}

@Composable
private fun HeaderActionIcon(action: ReleaseHeaderAction, expanded: Boolean) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    if (action == ReleaseHeaderAction.OPEN) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = tint, modifier = Modifier.padding(end = 12.dp).size(20.dp))
        return
    }
    val turn = animateFloatAsState(if (expanded) 180f else 0f, InamiMotion.current.fastSpatial(), label = "releaseChevron")
    Icon(
        Icons.Filled.ExpandMore,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.padding(end = 8.dp).size(24.dp).graphicsLayer { rotationZ = turn.value },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SoloReleaseItem(
    row: ArtistMusicRow.SoloRelease,
    song: ArtistSongUi?,
    current: Boolean,
    playing: Boolean,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: (() -> Unit)?,
    modifier: Modifier,
) {
    val release = row.release
    val unavailable = release.songs?.isEmpty() == true
    val detail = when {
        release.failed -> "Couldn't load, tap to try again"
        unavailable -> "Not available"
        else -> listOfNotNull(release.year?.toString(), song?.detail?.takeIf(String::isNotEmpty)).joinToString(" · ")
    }
    SongRow(
        title = song?.title ?: release.title,
        detail = detail,
        artwork = release.artwork,
        number = null,
        index = row.index,
        count = row.count,
        enabled = !unavailable,
        current = current,
        playing = playing,
        resolving = resolving,
        onClick = onClick,
        onOptions = onOptions,
        modifier = modifier.padding(top = if (row.index == 0) GROUP_SPACING else SegmentedListDefaults.Gap),
    )
}

@Composable
private fun SongItem(
    song: ArtistSongUi,
    index: Int,
    count: Int,
    showArtwork: Boolean,
    current: Boolean,
    playing: Boolean,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier,
) = SongRow(
    title = song.title,
    detail = song.detail,
    artwork = song.artwork.takeIf { showArtwork },
    number = song.number.takeUnless { showArtwork },
    index = index,
    count = count,
    enabled = true,
    current = current,
    playing = playing,
    resolving = resolving,
    onClick = onClick,
    onOptions = onOptions,
    modifier = modifier.padding(top = if (index == 0) GROUP_SPACING else SegmentedListDefaults.Gap),
)

/** [number] null shows the cover instead; 0 stands for a song without a track number. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongRow(
    title: String,
    detail: String,
    artwork: String?,
    number: Int?,
    index: Int,
    count: Int,
    enabled: Boolean,
    current: Boolean,
    playing: Boolean,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: (() -> Unit)?,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val options = onOptions?.let {
        {
            haptic.accordionUnfold()
            it()
        }
    }
    SegmentedListItem(
        index = index,
        count = count,
        enabled = enabled,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        onClickLabel = "Play",
        onLongClick = options,
        onLongClickLabel = "More actions",
        containerColor = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        modifier = modifier.semantics { if (current) stateDescription = "Current song" },
    ) {
        val accent = if (current) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        Box(Modifier.size(width = if (number == null) 48.dp else 32.dp, height = 48.dp), contentAlignment = Alignment.Center) {
            if (number == null) ArtworkImage(artwork, null, Modifier.size(48.dp), RowArtworkShape)
            when {
                resolving -> LoadingIndicator(Modifier.size(32.dp))
                current && number != null -> NowPlayingBars(playing = playing, color = accent)
                number != null -> Text(
                    if (number > 0) number.toString() else "•",
                    style = MaterialTheme.typography.labelLarge.tabularFigures(),
                    color = accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (current) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                color = if (current) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (current && number == null) NowPlayingBars(playing = playing, color = accent)
        if (options != null) {
            IconButton(onClick = options, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions for $title", tint = accent)
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

/** Stands where releases will be, in their shape, until the first ones are known. */
@Composable
internal fun ArtistMusicSkeleton(modifier: Modifier = Modifier) {
    val block = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier.fillMaxWidth()) {
        repeat(SKELETON_RELEASES) {
            repeat(SKELETON_ROWS) { index ->
                val header = index == 0
                SegmentedListItem(
                    index = index,
                    count = SKELETON_ROWS,
                    containerColor = if (header) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentPadding = PaddingValues(HEADER_PADDING),
                    modifier = Modifier.padding(top = if (header) GROUP_SPACING else SegmentedListDefaults.Gap),
                ) {
                    Surface(Modifier.size(if (header) 72.dp else 32.dp), HeaderArtworkShape, block) {}
                    Surface(Modifier.size(width = if (header) 160.dp else 200.dp, height = 16.dp), MaterialTheme.shapes.extraSmall, block) {}
                }
            }
        }
    }
}

private fun ArtistReleaseUi.summary(): String {
    val songs = songs
    val state = when {
        failed -> "Couldn't load songs"
        songs == null -> "Loading songs"
        songs.isEmpty() -> "Not available"
        else -> countOf(songs.size, "song")
    }
    return listOfNotNull(year?.toString(), state, listeningTime(durationMs).takeUnless { failed }).joinToString(" · ")
}

private val HEADER_PADDING = 12.dp
private val GROUP_SPACING = 12.dp
private val MAX_CONTENT_WIDTH = 840.dp
private val HeaderArtworkShape = RoundedCornerShape(SegmentedListDefaults.OuterCorner - HEADER_PADDING)
private val RowArtworkShape = RoundedCornerShape(16.dp)
private const val SKELETON_RELEASES = 2
private const val SKELETON_ROWS = 4
