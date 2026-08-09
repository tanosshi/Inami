package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.AnimationSpeed
import java.util.Locale

@Composable
internal fun FeaturedHistoryArtworkCard(
    mode: ListeningHistoryMode,
    activeSort: LibrarySortFilterState,
    entry: HistoryEntryUi,
    animationSpeed: AnimationSpeed,
    highlighted: Boolean,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val targetAlbumColor = remember(entry.albumColorArgb, fallback) {
        Color(
            resolveHistoryAlbumColorArgb(
                albumColorArgb = entry.albumColorArgb,
                fallbackArgb = fallback.toArgb().toLong() and 0xFFFFFFFFL,
            ).toInt(),
        )
    }
    val albumColor by animateColorAsState(
        targetValue = targetAlbumColor,
        animationSpec = tween(animationSpeed.historyDurationMillis(220), easing = FastOutSlowInEasing),
        label = "history-featured-album-color",
    )
    val scrimColor = remember(targetAlbumColor) { readableAlbumScrimColor(targetAlbumColor) }
    val shape = RoundedCornerShape(26.dp)

    Surface(
        onClick = onCardClick,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .aspectRatio(1.62f)
            .semantics {
                contentDescription = featuredHistoryAccessibilityLabel(mode, entry)
                role = Role.Button
            },
        shape = shape,
        color = albumColor,
        border = if (highlighted) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(Modifier.fillMaxSize()) {
            ArtworkImage(
                model = entry.artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                shape = RectangleShape,
                crossfade = animationSpeed != AnimationSpeed.NONE,
                fallbackIcon = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(listOf(albumColor, scrimColor))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.34f),
                            modifier = Modifier.size(64.dp),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            FeaturedAlbumGradient(
                albumColor = albumColor,
                scrimColor = scrimColor,
                modifier = Modifier.fillMaxSize(),
            )

            entry.durationMs?.takeIf { it > 0 }?.let { durationMs ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.40f),
                    contentColor = Color.White,
                ) {
                    Text(
                        text = formatHistoryDuration(durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    )
                }
            }

            IconButton(
                onClick = onMoreClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.34f), CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options for ${entry.title}",
                    tint = Color.White,
                )
            }

            AnimatedContent(
                targetState = entry,
                transitionSpec = {
                    fadeIn(tween(animationSpeed.historyDurationMillis(160))) togetherWith
                        fadeOut(tween(animationSpeed.historyDurationMillis(120)))
                },
                contentKey = HistoryEntryUi::stableKey,
                label = "history-featured-text",
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 88.dp, bottom = 18.dp),
            ) { displayed ->
                FeaturedHistoryText(mode, activeSort, displayed)
            }

            Surface(
                onClick = onPlayClick,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .size(54.dp)
                    .semantics {
                        contentDescription = if (entry.isPlayingNow) {
                            "Pause ${entry.title}"
                        } else {
                            "Play ${entry.title}"
                        }
                        role = Role.Button
                    },
                shape = CircleShape,
                color = Color.White,
                contentColor = scrimColor,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MorphingPlayPauseIcon(
                        isPlaying = entry.isPlayingNow,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedAlbumGradient(
    albumColor: Color,
    scrimColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.drawWithCache {
            val wash = albumColor.copy(alpha = 0.13f)
            val vertical = Brush.verticalGradient(
                0.00f to Color.Transparent,
                0.28f to Color.Transparent,
                0.52f to scrimColor.copy(alpha = 0.24f),
                0.72f to scrimColor.copy(alpha = 0.68f),
                1.00f to scrimColor.copy(alpha = 0.96f),
            )
            val horizontal = Brush.horizontalGradient(
                0.00f to scrimColor.copy(alpha = 0.60f),
                0.42f to scrimColor.copy(alpha = 0.24f),
                0.78f to Color.Transparent,
                1.00f to Color.Transparent,
            )
            onDrawBehind {
                drawRect(wash)
                drawRect(vertical)
                drawRect(horizontal)
            }
        },
    )
}

@Composable
private fun FeaturedHistoryText(
    mode: ListeningHistoryMode,
    activeSort: LibrarySortFilterState,
    entry: HistoryEntryUi,
) {
    Column {
        Text(
            text = historyFeaturedLabel(mode, activeSort, entry.isPlayingNow),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.86f),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = entry.artist,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.album ?: "Unknown album",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.76f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text("·", color = Color.White.copy(alpha = 0.64f))
            Spacer(Modifier.width(6.dp))
            Text(
                text = entry.trailingInfo,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
            )
        }
    }
}

internal fun historyFeaturedLabel(
    mode: ListeningHistoryMode,
    activeSort: LibrarySortFilterState,
    isPlayingNow: Boolean,
): String = when (mode) {
    ListeningHistoryMode.RECENTLY_PLAYED -> if (isPlayingNow) "PLAYING NOW" else "LATEST PLAY"
    ListeningHistoryMode.MOST_PLAYED -> if (
        activeSort.field == LibrarySortField.MOST_PLAYED &&
        activeSort.direction == LibrarySortDirection.DESCENDING
    ) {
        "#1 MOST PLAYED"
    } else {
        "FEATURED"
    }
}

internal fun resolveHistoryAlbumColorArgb(
    albumColorArgb: Long?,
    fallbackArgb: Long,
): Long = albumColorArgb?.takeIf { (it ushr 24) != 0L } ?: fallbackArgb

internal fun readableAlbumScrimColor(albumColor: Color): Color {
    val blackMix = when {
        albumColor.luminance() > 0.75f -> 0.74f
        albumColor.luminance() > 0.50f -> 0.64f
        albumColor.luminance() > 0.25f -> 0.52f
        else -> 0.34f
    }
    var result = lerp(albumColor, Color.Black, blackMix)
    repeat(4) {
        val contrastWithWhite = 1.05f / (result.luminance() + 0.05f)
        if (contrastWithWhite < 4.5f) result = lerp(result, Color.Black, 0.16f)
    }
    return result
}

private fun AnimationSpeed.historyDurationMillis(baseDurationMillis: Int): Int = when (this) {
    AnimationSpeed.NONE -> 0
    AnimationSpeed.FAST -> baseDurationMillis
    AnimationSpeed.SLOW -> baseDurationMillis * 2
}

private fun featuredHistoryAccessibilityLabel(
    mode: ListeningHistoryMode,
    entry: HistoryEntryUi,
): String = when (mode) {
    ListeningHistoryMode.RECENTLY_PLAYED ->
        "${entry.title}, by ${entry.artist}, latest play ${entry.trailingInfo}"
    ListeningHistoryMode.MOST_PLAYED ->
        "${entry.title}, by ${entry.artist}, ${entry.trailingInfo}"
}

private fun formatHistoryDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0) / 1_000
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds % 3_600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
