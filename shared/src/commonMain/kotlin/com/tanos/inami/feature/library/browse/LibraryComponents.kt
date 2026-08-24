package com.tanos.inami.feature.library.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.highlightSearchMatch
import com.tanos.inami.designsystem.input.secondaryClickable
import com.tanos.inami.designsystem.input.modifiedPrimaryClickable
import com.tanos.inami.feature.library.model.UiState

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().semantics {
            contentDescription = "Loading library"
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp).semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
        ) {
            Icon(
                imageVector = Icons.Outlined.MusicOff,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(message, style = MaterialTheme.typography.titleMedium)
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (actionLabel != null) {
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ErrorState(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Assertive
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
fun <T> LibraryStateHost(
    state: UiState<List<T>>,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    content: @Composable (List<T>) -> Unit,
) {
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = {
            fadeIn(tween(durationMillis = 140, delayMillis = 30)) togetherWith
                fadeOut(tween(durationMillis = 90))
        },
        label = "library-state",
    ) { targetState ->
        when (targetState) {
            UiState.Loading -> LoadingState(modifier)
            UiState.Empty -> EmptyState(emptyMessage, modifier, emptyHint, emptyActionLabel, onEmptyAction)
            is UiState.Error -> ErrorState(targetState.message, modifier)
            is UiState.Content -> content(targetState.data)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    title: String,
    artist: String,
    album: String,
    artworkUri: String?,
    modifier: Modifier = Modifier,
    artworkRequestSizePx: Int? = null,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onSecondaryClick: (() -> Unit)? = null,
    onShiftClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    selected: Boolean = false,
    isCurrent: Boolean = false,
    enabled: Boolean = true,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: List<String> = emptyList(),
) {
    val haptic = LocalHapticController.current
    var suppressNextPrimaryClick by remember { mutableStateOf(false) }
    val subtitle = remember(artist, album) {
        when {
            artist.isBlank() -> album
            album.isBlank() -> artist
            else -> "$artist • $album"
        }
    }
    val clickModifier = when {
        !enabled -> Modifier
        onLongClick != null -> Modifier.combinedClickable(
            onClick = {
                if (suppressNextPrimaryClick) {
                    suppressNextPrimaryClick = false
                } else {
                    haptic.microDialPrecision()
                    onClick()
                }
            },
            onLongClick = onLongClick,
        )
        else -> Modifier.clickable {
            haptic.microDialPrecision()
            onClick()
        }
    }
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        label = "songRowColor",
    )
    val pointerModifier = if (onSecondaryClick == null) Modifier else Modifier.secondaryClickable(onSecondaryClick)
    val selectionModifier = if (onLongClick == null || onShiftClick == null) Modifier else Modifier.modifiedPrimaryClickable(
        onCtrlClick = {
            suppressNextPrimaryClick = true
            onLongClick()
        },
        onShiftClick = {
            suppressNextPrimaryClick = true
            onShiftClick()
        },
    )
    ListItem(
        modifier = modifier.then(pointerModifier).then(selectionModifier).then(clickModifier).semantics {
            if (isCurrent) stateDescription = "Currently playing"
        },
        colors = ListItemDefaults.colors(containerColor = containerColor),
        headlineContent = {
            val highlightedTitle = remember(title, searchQuery) { highlightSearchMatch(title, searchQuery) }
            Text(highlightedTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                val highlightedSubtitle = remember(subtitle, searchQuery) { highlightSearchMatch(subtitle, searchQuery) }
                Text(highlightedSubtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)

                if (lyricsQuery != null && matchedLyrics.isNotEmpty()) {
                    matchedLyrics.forEach { line ->
                        val highlightedLine = remember(line, lyricsQuery) { highlightSearchMatch(line, lyricsQuery) }
                        Text(
                            text = highlightedLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        leadingContent = {
            ArtworkImage(
                model = artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
                requestSizePx = artworkRequestSizePx,
                crossfade = false,
            )
        },
        trailingContent = trailing,
    )
}

@Composable
fun IconRow(
    title: String,
    subtitle: String,
    leadingIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        modifier = modifier,
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = leadingIcon,
        trailingContent = trailing,
    )
}
