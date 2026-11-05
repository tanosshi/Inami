package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.CarouselItemDrawInfo
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.ScrollItemHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiDecorativeShape
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.model.Song
import java.util.Calendar

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleLink: TitleLink? = null,
) {
    val haptic = LocalHapticController.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (titleLink == null) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            } else {
                LinkedTitle(title, titleLink)
            }
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onAction()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(actionLabel)
            }
        }
        trailing?.invoke()
    }
}

/** Turns the first occurrence of [text] inside a section title into a tappable, accent-colored link. */
@Immutable
internal class TitleLink(val text: String, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkedTitle(title: String, link: TitleLink) {
    val color = MaterialTheme.colorScheme.primary
    val annotated = remember(title, link, color) {
        val start = title.indexOf(link.text)
        buildAnnotatedString {
            append(title)
            if (start >= 0) {
                addLink(
                    LinkAnnotation.Clickable(
                        tag = link.text,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = color),
                            pressedStyle = SpanStyle(color = color, textDecoration = TextDecoration.Underline),
                        ),
                        linkInteractionListener = { link.onClick() },
                    ),
                    start,
                    start + link.text.length,
                )
            }
        }
    }
    Text(annotated, style = MaterialTheme.typography.titleLargeEmphasized)
}

@Composable
internal fun HomeSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleLink: TitleLink? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HomeSectionHeader(
            title = title,
            subtitle = subtitle,
            actionLabel = actionLabel,
            onAction = onAction,
            trailing = trailing,
            titleLink = titleLink,
            modifier = Modifier.padding(horizontal = HomeEdgePadding),
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeGreeting(modifier: Modifier = Modifier) {
    val greeting = remember { greetingFor(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(greeting, style = MaterialTheme.typography.headlineMediumEmphasized)
        Text(
            "Pick up where you left off",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    in 18..22 -> "Good evening"
    else -> "Late night listening"
}

private enum class HomeShortcut(val label: String, val icon: ImageVector, val pressRotation: Float) {
    RECENTLY_PLAYED("Recently played", Icons.Rounded.History, 40f),
    RECENTLY_ADDED("Recently added", Icons.Rounded.CalendarMonth, 45f),
    MOST_PLAYED("Most played", Icons.AutoMirrored.Rounded.TrendingUp, 30f),
    FAVOURITES("Favourites", Icons.Rounded.Favorite, 0f),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeShortcutRow(
    onOpenRecentlyPlayed: () -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        HomeShortcut.entries.forEach { shortcut ->
            val (shape, container, content) = when (shortcut) {
                HomeShortcut.RECENTLY_PLAYED ->
                    Triple(MaterialShapes.Cookie9Sided.toShape(), colors.primaryContainer, colors.onPrimaryContainer)
                HomeShortcut.RECENTLY_ADDED ->
                    Triple(MaterialShapes.Clover4Leaf.toShape(), colors.secondaryContainer, colors.onSecondaryContainer)
                HomeShortcut.MOST_PLAYED ->
                    Triple(MaterialShapes.SoftBurst.toShape(), colors.tertiaryContainer, colors.onTertiaryContainer)
                HomeShortcut.FAVOURITES ->
                    Triple(MaterialShapes.Heart.toShape(), colors.primaryContainer, colors.onPrimaryContainer)
            }
            HomeShortcutTile(
                shortcut = shortcut,
                shape = shape,
                containerColor = container,
                contentColor = content,
                onClick = when (shortcut) {
                    HomeShortcut.RECENTLY_PLAYED -> onOpenRecentlyPlayed
                    HomeShortcut.RECENTLY_ADDED -> onOpenRecentlyAdded
                    HomeShortcut.MOST_PLAYED -> onOpenMostPlayed
                    HomeShortcut.FAVOURITES -> onOpenFavourites
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HomeShortcutTile(
    shortcut: HomeShortcut,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val rotation by animateFloatAsState(
        targetValue = if (pressed) shortcut.pressRotation else 0f,
        animationSpec = InamiMotion.current.spatial(),
        label = "shortcutRotation",
    )
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button) {
                haptic.quickClick()
                onClick()
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .pressScale(interactionSource, pressedScale = 0.88f)
                .graphicsLayer { rotationZ = rotation }
                .background(containerColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = shortcut.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = -rotation },
            )
        }
        Text(
            text = shortcut.label,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SuggestionCarousel(
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    resolvingIds: Set<Long> = emptySet(),
) {
    val motion = InamiMotion.current
    val itemCount by rememberUpdatedState(songs.size)
    val state = rememberCarouselState { itemCount }
    ScrollItemHaptics(state)
    val shape = InamiArtworkShapes.hero
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = HomeEdgePadding)) {
        val wide = maxWidth >= 600.dp
        HorizontalMultiBrowseCarousel(
            state = state,
            preferredItemWidth = if (wide) 280.dp else maxWidth * 0.64f,
            itemSpacing = 8.dp,
            modifier = Modifier.fillMaxWidth().height(if (wide) 280.dp else 228.dp),
        ) { index ->
            val song = songs.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
            val drawInfo = carouselItemDrawInfo
            AnimatedContent(
                targetState = song,
                contentKey = Song::id,
                transitionSpec = { homeTileSwap(motion, index) },
                modifier = Modifier
                    .fillMaxSize()
                    .maskClip(shape)
                    .semantics(mergeDescendants = true) { contentDescription = "${song.title} by ${song.artist}" }
                    .homeSongClickable(song, onClick = { onSongClick(song.id) }),
                label = "madeForYouItem",
            ) { shown -> SuggestionCard(shown, drawInfo, resolving = shown.id in resolvingIds) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionCard(song: Song, drawInfo: CarouselItemDrawInfo, resolving: Boolean) {
    Box(Modifier.fillMaxSize()) {
        ArtworkImage(song.artworkUri, null, Modifier.fillMaxSize(), RectangleShape)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .graphicsLayer {
                    val range = drawInfo.maxSize - drawInfo.minSize
                    val fraction = if (range <= 0f) 1f else (drawInfo.size - drawInfo.minSize) / range
                    alpha = ((fraction - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    translationX = drawInfo.maskRect.left
                }
                .padding(16.dp),
        ) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OnlinePickOverlay(
            song = song,
            resolving = resolving,
            badgeModifier = Modifier.graphicsLayer { translationX = drawInfo.maskRect.left },
        )
    }
}

/** Row state for Home's horizontal shelves; each card passing the leading edge plays a light tick. */
@Composable
internal fun rememberHomeRowState(): LazyListState {
    val state = rememberLazyListState()
    ScrollItemHaptics(state)
    return state
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TopArtistsRow(artists: List<HomeArtist>, onArtistClick: (Long) -> Unit) {
    val motion = InamiMotion.current
    LazyRow(
        state = rememberHomeRowState(),
        contentPadding = PaddingValues(horizontal = HomeEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(artists, key = HomeArtist::id) { artist ->
            MediaTile(
                width = 104.dp,
                description = artist.name,
                onClick = { onArtistClick(artist.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.animateItem(
                    fadeInSpec = motion.effects(),
                    placementSpec = motion.spatial(),
                    fadeOutSpec = motion.fastEffects(),
                ),
                artwork = { pressModifier ->
                    ArtworkImage(artist.artworkUri, null, pressModifier.size(96.dp), CircleShape)
                },
            ) {
                Text(
                    artist.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.playCount > 0) {
                    Text(
                        if (artist.playCount == 1) "1 play" else "${artist.playCount} plays",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RecentlyAddedRow(songs: List<Song>, onSongClick: (Long) -> Unit) {
    val shape = InamiArtworkShapes.tile
    LazyRow(
        state = rememberHomeRowState(),
        contentPadding = PaddingValues(horizontal = HomeEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(songs, key = Song::id) { song ->
            val openMenu = LocalHomeSongMenu.current
            MediaTile(
                width = 136.dp,
                description = "${song.title} by ${song.artist}",
                onClick = { onSongClick(song.id) },
                onLongClick = openMenu?.let { open -> { open(HomeSongMenu(song) { onSongClick(song.id) }) } },
                artwork = { pressModifier ->
                    ArtworkImage(song.artworkUri, null, pressModifier.fillMaxWidth().aspectRatio(1f), shape)
                },
            ) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Artwork with text below; the artwork itself carries the press feedback instead of a rectangular ripple. */
@Composable
internal fun MediaTile(
    width: Dp,
    description: String,
    onClick: () -> Unit,
    artwork: @Composable (Modifier) -> Unit,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    text: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(width)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onLongClickLabel = SONG_MENU_LABEL.takeIf { onLongClick != null },
                onLongClick = onLongClick?.let { longClick ->
                    {
                        haptic.sectionOpen()
                        longClick()
                    }
                },
            ) {
                haptic.quickClick()
                onClick()
            },
        horizontalAlignment = horizontalAlignment,
    ) {
        artwork(Modifier.pressScale(interactionSource))
        Column(Modifier.padding(top = 8.dp), horizontalAlignment = horizontalAlignment) { text() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeEmptyLibrary(isRefreshing: Boolean, onRescan: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(104.dp).background(MaterialTheme.colorScheme.secondaryContainer, InamiDecorativeShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Text(
            "Nothing here yet",
            style = MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Scan your device for music, then play a few songs to fill your home.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onRescan,
            enabled = !isRefreshing,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            if (isRefreshing) {
                LoadingIndicator(Modifier.size(20.dp))
                Text("Scanning", Modifier.padding(start = 8.dp))
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Scan library", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
internal fun HomeLoadingSkeleton(modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val pulse = if (!motion.decorative) null else rememberInfiniteTransition(label = "homeSkeleton").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 850), RepeatMode.Reverse),
        label = "homeSkeletonPulse",
    )
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    val heroShape = InamiArtworkShapes.hero
    val barShape = MaterialTheme.shapes.small
    Column(
        modifier = modifier
            .semantics {
                contentDescription = "Loading home"
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
            .graphicsLayer { alpha = pulse?.value ?: 0.75f },
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(horizontal = HomeEdgePadding).size(width = 160.dp, height = 24.dp).background(color, barShape))
            Row(
                modifier = Modifier.fillMaxWidth().height(228.dp).padding(horizontal = HomeEdgePadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(3f).fillMaxSize().background(color, heroShape))
                Box(Modifier.weight(1.4f).fillMaxSize().background(color, heroShape))
                Box(Modifier.weight(0.5f).fillMaxSize().background(color, heroShape))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(horizontal = HomeEdgePadding).size(width = 120.dp, height = 24.dp).background(color, barShape))
            Row(
                modifier = Modifier.padding(horizontal = HomeEdgePadding),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                repeat(4) { Box(Modifier.size(96.dp).background(color, CircleShape)) }
            }
        }
    }
}
