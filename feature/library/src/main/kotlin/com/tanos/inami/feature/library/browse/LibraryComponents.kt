package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiDecorativeShape
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.highlightSearchMatch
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
        LoadingIndicator()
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
            StateIllustration(
                icon = Icons.Outlined.MusicOff,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                message,
                style = MaterialTheme.typography.titleLargeEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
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
                    shapes = ButtonDefaults.shapes(),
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
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            StateIllustration(
                icon = Icons.Outlined.ErrorOutline,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun StateIllustration(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .size(96.dp)
            .background(containerColor, InamiDecorativeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = contentColor,
        )
    }
}

@Composable
fun <T> LibraryStateHost(
    state: UiState<T>,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = {
            fadeIn(motion.effects()) togetherWith
                fadeOut(motion.fastEffects())
        },
        modifier = modifier,
        label = "library-state",
    ) { targetState ->
        when (targetState) {
            UiState.Loading -> LoadingState()
            UiState.Empty -> EmptyState(emptyMessage, hint = emptyHint, actionLabel = emptyActionLabel, onAction = onEmptyAction)
            is UiState.Error -> ErrorState(targetState.message)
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
    trailing: @Composable (() -> Unit)? = null,
    selected: Boolean = false,
    selectionRun: SelectionRun = SelectionRun.NONE,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    enabled: Boolean = true,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: List<String> = emptyList(),
) {
    val haptic = LocalHapticController.current
    val subtitle = remember(artist, album) {
        when {
            artist.isBlank() -> album
            album.isBlank() -> artist
            else -> "$artist • $album"
        }
    }
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val indication = LocalIndication.current
    val clickModifier = when {
        !enabled -> Modifier
        onLongClick != null -> Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = indication,
            onClick = {
                haptic.microDialPrecision()
                onClick()
            },
            onLongClick = {
                haptic.toggleSwitch()
                onLongClick()
            },
        )
        else -> Modifier.clickable(interactionSource = interactionSource, indication = indication) {
            haptic.microDialPrecision()
            onClick()
        }
    }
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = CurrentRowTint)
            else -> Color.Transparent
        },
        animationSpec = motion.fastEffects(),
        label = "songRowColor",
    )
    val corners = animateSelectionRunCorners(
        run = if (selected && selectionRun == SelectionRun.NONE) SelectionRun.SINGLE else selectionRun,
        restingCorner = SongRowCorner,
        pressedCorner = SongRowPressedCorner,
        pressed = pressed,
    )
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = InamiMotion.current.effects(),
        label = "songRowTitleColor",
    )
    ListItem(
        modifier = modifier
            .padding(horizontal = SongRowInset, vertical = 1.dp)
            .graphicsLayer {
                shape = corners.shape()
                clip = true
            }
            .background(containerColor)
            .then(clickModifier)
            .semantics {
                if (isCurrent) stateDescription = "Currently playing"
                if (selected) this.selected = true
            },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            SearchMatchText(
                text = title,
                query = searchQuery,
                style = if (isCurrent) {
                    MaterialTheme.typography.bodyLargeEmphasized
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                color = titleColor,
            )
        },
        supportingContent = {
            if (lyricsQuery == null || matchedLyrics.isEmpty()) {
                SearchMatchText(text = subtitle, query = searchQuery)
            } else {
                Column {
                    SearchMatchText(text = subtitle, query = searchQuery)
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
            val artworkShape = InamiArtworkShapes.thumbnail
            Box(Modifier.size(48.dp)) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = artworkShape,
                    requestSizePx = artworkRequestSizePx,
                    crossfade = false,
                )
                if (isCurrent) {
                    NowPlayingArtworkOverlay(
                        playing = isPlaying,
                        shape = artworkShape,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                val selectionMark = remember { MutableTransitionState(selected) }
                selectionMark.targetState = selected
                if (selectionMark.currentState || selectionMark.targetState) androidx.compose.animation.AnimatedVisibility(
                    visibleState = selectionMark,
                    enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial()),
                    exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary, artworkShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        },
        trailingContent = trailing,
    )
}

@Composable
private fun SearchMatchText(
    text: String,
    query: String,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    val highlighted = remember(text, query) {
        highlightSearchMatch(text, query).takeIf { it.spanStyles.isNotEmpty() }
    }
    if (highlighted == null) {
        Text(text, color = color, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    } else {
        Text(highlighted, color = color, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val SongRowInset = 8.dp
private val SongRowCorner = 16.dp
private val SongRowPressedCorner = 28.dp
private const val CurrentRowTint = 0.08f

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
