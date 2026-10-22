package com.tanos.inami.feature.library.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.library.browse.CaptionedCoverTile
import com.tanos.inami.model.Album
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import kotlinx.coroutines.launch

/**
 * Apple Music style artist page: the photo runs edge to edge and melts into a page coloured from its lower edge,
 * the name (or the artist's logo) sits large and centred over it, and the page below is themed to match.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistApplePresentation(
    backdropUri: String?,
    title: String,
    subtitle: String,
    logoUrl: String?,
    pageColor: Long?,
    accentColor: Long?,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    albums: List<Album>,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onlineHasMore: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: (() -> Unit)?,
    onOpenAlbum: (Long) -> Unit,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onOnlineSongOptions: (RemoteTrack) -> Unit = {},
    onOpenOnlineSongs: (() -> Unit)? = null,
    onlineResolvingIds: Set<String> = emptySet(),
) {
    ArtistPageTheme(pageColor, accentColor) {
        val page = MaterialTheme.colorScheme.background
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val topSongs = remember(songs, favoriteSongIds) { rankedArtistSongs(songs, favoriteSongIds).take(TOP_SONGS) }
        val latest = remember(albums) { albums.maxWithOrNull(compareBy<Album> { it.year ?: 0 }.thenBy { it.id }) }
        val otherAlbums = remember(albums, latest) { albums.filter { it.id != latest?.id }.sortedByDescending { it.year ?: 0 } }
        val playable = songs.isNotEmpty() || onlineSongs.isNotEmpty()
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val barFill by remember(listState) {
            derivedStateOf { if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / 600f).coerceIn(0f, 1f) }
        }
        Box(modifier.fillMaxSize().background(page)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
            ) {
                item(key = "apple-hero") {
                    AppleArtistHero(
                        backdropUri = backdropUri,
                        title = title,
                        subtitle = subtitle,
                        logoUrl = logoUrl,
                        playable = playable,
                        onPlay = onPlay,
                        onRadio = onRadio,
                        onInfo = footer?.let {
                            { scope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) } }
                        },
                    )
                }
                latest?.let { album ->
                    item(key = "apple-latest") {
                        LatestReleaseCard(album, onClick = { onOpenAlbum(album.id) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
                if (topSongs.isNotEmpty()) {
                    item(key = "apple-top-header") { ArtistSectionHeader("Top Songs", onOpenLocalSongs) }
                    itemsIndexed(topSongs, key = { _, song -> "apple-top:${song.id}" }) { index, song ->
                        CollectionSongRow(
                            index,
                            song,
                            showCover = true,
                            selected = false,
                            current = song.id == LocalNowPlaying.current.songId,
                            onClick = { onSongClick(song) },
                            onLongClick = { onSongSelect(song) },
                            onOptions = { onSongOptions(song) },
                        )
                    }
                }
                if (otherAlbums.isNotEmpty()) {
                    item(key = "apple-albums-header") { ArtistSectionHeader("Albums", null) }
                    item(key = "apple-albums") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(otherAlbums, key = Album::id) { album ->
                                CaptionedCoverTile(
                                    artwork = album.artworkUri,
                                    title = album.name,
                                    subtitle = album.year?.takeIf { it > 0 }?.toString(),
                                    circle = false,
                                    onClick = { onOpenAlbum(album.id) },
                                    onLongClick = { onOpenAlbum(album.id) },
                                    modifier = Modifier.width(148.dp),
                                )
                            }
                        }
                    }
                }
                if (onlineSongs.isNotEmpty() || onlineLoading) {
                    item(key = "apple-online-header") {
                        ArtistSectionHeader(
                            title = "Online songs",
                            onClick = onOpenOnlineSongs?.takeIf { onlineSongs.size > ARTIST_ONLINE_PREVIEW || onlineHasMore },
                            loading = onlineLoading,
                        )
                    }
                }
                items(onlineSongs.take(ARTIST_ONLINE_PREVIEW), key = { "apple-online:${it.backend}:${it.sourceId}" }) { track ->
                    ArtistOnlineSongRow(
                        track = track,
                        resolving = track.sourceId in onlineResolvingIds,
                        onClick = { onOnlineSongClick(track) },
                        onOptions = { onOnlineSongOptions(track) },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (!playable && !onlineLoading) {
                    item(key = "apple-empty") {
                        Text(
                            "No songs by $title yet.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                        )
                    }
                }
                footer?.let { content -> item(key = "apple-footer") { content() } }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 64.dp)
                    .drawBehind { drawRect(page, alpha = barFill) },
            )
            if (onNavigateUp != null) {
                FilledTonalIconButton(
                    onClick = onNavigateUp,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.32f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.statusBarsPadding().padding(12.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppleArtistHero(
    backdropUri: String?,
    title: String,
    subtitle: String,
    logoUrl: String?,
    playable: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onInfo: (() -> Unit)?,
) {
    val page = MaterialTheme.colorScheme.background
    val name = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticController.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val heroHeight = (maxWidth * 1.25f).coerceAtMost(HERO_MAX_HEIGHT)
        Box(Modifier.fillMaxWidth().height(heroHeight)) {
            ArtworkImage(
                model = backdropUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                shape = RectangleShape,
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.28f),
                                0.16f to Color.Transparent,
                                0.48f to Color.Transparent,
                                0.72f to page.copy(alpha = 0.72f),
                                1f to page,
                            ),
                        )
                    },
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = heroHeight * 0.52f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            ArtistNameplate(title, logoUrl, name)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundAction(
                    onClick = { onInfo?.invoke() },
                    enabled = onInfo != null,
                    description = "About $title",
                ) { Icon(Icons.Outlined.Info, contentDescription = null) }
                FilledIconButton(
                    onClick = {
                        haptic.quickClick()
                        onPlay()
                    },
                    enabled = playable,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.size(76.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play $title", modifier = Modifier.size(40.dp))
                }
                RoundAction(
                    onClick = {
                        haptic.quickClick()
                        onRadio()
                    },
                    enabled = playable,
                    description = "Shuffle $title",
                ) { Icon(Icons.Filled.Shuffle, contentDescription = null) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** The logo once it has loaded, the name set large until then or when none exists. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistNameplate(title: String, logoUrl: String?, color: Color) {
    var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
    val logoAlpha by animateFloatAsState(if (logoLoaded) 1f else 0f, InamiMotion.current.effects(), label = "artistLogoFade")
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp).animateContentSize(InamiMotion.current.spatial()),
        contentAlignment = Alignment.Center,
    ) {
        if (logoUrl != null) {
            AsyncImage(
                model = logoUrl,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(color),
                onSuccess = { logoLoaded = true },
                onError = { logoLoaded = false },
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(LOGO_HEIGHT)
                    .graphicsLayer { alpha = logoAlpha },
            )
        }
        if (!logoLoaded || logoAlpha < 1f) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayMediumEmphasized,
                fontWeight = FontWeight.Black,
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = 1f - logoAlpha },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoundAction(onClick: () -> Unit, enabled: Boolean, description: String, icon: @Composable () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = Modifier.size(56.dp).semantics { contentDescription = description },
    ) { icon() }
}

@Composable
private fun LatestReleaseCard(album: Album, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    Surface(
        onClick = {
            haptic.microDialPrecision()
            onClick()
        },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = album.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(104.dp),
                shape = InamiArtworkShapes.tile,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    listOfNotNull("Latest release", album.year?.takeIf { it > 0 }?.toString()).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    album.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.trackCount > 0) {
                    Text(
                        if (album.trackCount == 1) "1 song" else "${album.trackCount} songs",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 24.dp),
            )
        }
    }
}

/**
 * Themes the page from the photo: the background takes the photo's lower edge so the fade has no seam, and the
 * accent becomes the name and Play colour when it reads on that background, plain white or black otherwise.
 */
@Composable
private fun ArtistPageTheme(pageColor: Long?, accentColor: Long?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val spec = InamiMotion.current.slowEffects<Color>()
    val targetPage = pageTone(pageColor?.let { Color(it.toInt()) } ?: base.primaryContainer)
    val page by animateColorAsState(targetPage, spec, label = "artistPage")
    val dark = targetPage.luminance() < 0.45f
    val onPage = if (dark) Color.White else Color(0xFF111111)
    val rawAccent = accentColor?.let { Color(it.toInt()) } ?: base.primary
    val targetAccent = if (contrast(rawAccent, targetPage) >= MIN_NAME_CONTRAST) rawAccent else onPage
    val accent by animateColorAsState(targetAccent, spec, label = "artistAccent")
    val seeded: ColorScheme = remember(rawAccent, dark) { ThemePresets.schemeFromSeed(rawAccent.toArgb().toLong(), dark) }
    val scheme = seeded.copy(
        primary = accent,
        onPrimary = if (accent.luminance() > 0.5f) Color.Black else Color.White,
        background = page,
        onBackground = onPage,
        surface = page,
        onSurface = onPage,
        onSurfaceVariant = onPage.copy(alpha = 0.68f),
        surfaceContainerLow = lerp(page, onPage, 0.04f),
        surfaceContainer = lerp(page, onPage, 0.07f),
        surfaceContainerHigh = lerp(page, onPage, 0.1f),
        surfaceContainerHighest = lerp(page, onPage, 0.14f),
        outlineVariant = onPage.copy(alpha = 0.14f),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Apple's pages sit on a deep, muted version of the photo's edge so white type and the photo both read. */
private fun pageTone(edge: Color): Color {
    var tone = lerp(edge, Color.Black, 0.18f)
    repeat(PAGE_DARKEN_STEPS) { if (tone.luminance() > MAX_PAGE_LUMINANCE) tone = lerp(tone, Color.Black, 0.2f) }
    return if (tone.luminance() < 0.008f) lerp(tone, Color.White, 0.05f) else tone
}

private fun contrast(a: Color, b: Color): Float {
    val lighter = maxOf(a.luminance(), b.luminance())
    val darker = minOf(a.luminance(), b.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}

private val HERO_MAX_HEIGHT = 640.dp
private val LOGO_HEIGHT = 112.dp
private const val TOP_SONGS = 6
private const val MIN_NAME_CONTRAST = 4.5f
private const val MAX_PAGE_LUMINANCE = 0.06f
private const val PAGE_DARKEN_STEPS = 10
