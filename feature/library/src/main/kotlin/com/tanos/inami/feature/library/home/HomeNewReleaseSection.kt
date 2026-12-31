package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwipeLeft
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseTrack
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun NewReleaseSection(
    releases: List<NewRelease>,
    onOpenRelease: (NewRelease) -> Unit,
    onOpenArtist: (String) -> Unit,
    resolvingIds: Set<Long>,
    modifier: Modifier = Modifier,
) {
    if (releases.isEmpty()) return
    if (releases.size == 1) {
        NewReleaseCard(
            release = releases.single(),
            onOpenRelease = onOpenRelease,
            onOpenArtist = onOpenArtist,
            resolving = releases.single().resolvingKey() in resolvingIds,
            modifier = modifier.padding(horizontal = HomeEdgePadding),
        )
        return
    }
    val pagerState = rememberPagerState { releases.size }
    PagerSwipeHaptics(pagerState)
    var counterVisible by remember { mutableStateOf(true) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                counterVisible = true
            } else {
                delay(COUNTER_LINGER_MS)
                counterVisible = false
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val release = releases[page]
                NewReleaseCard(
                    release = release,
                    onOpenRelease = onOpenRelease,
                    onOpenArtist = onOpenArtist,
                    resolving = release.resolvingKey() in resolvingIds,
                    modifier = Modifier.padding(horizontal = HomeEdgePadding),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = counterVisible,
                enter = fadeIn(InamiMotion.current.effects()),
                exit = fadeOut(InamiMotion.current.effects()),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = HomeEdgePadding),
            ) {
                PageCounter("${pagerState.currentPage + 1} of ${releases.size}")
            }
        }
        PagerDots(count = releases.size, selected = pagerState.currentPage)
    }
}

@Composable
private fun PageCounter(label: String) {
    Surface(shape = badgeShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Rounded.SwipeLeft, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewReleaseCard(
    release: NewRelease,
    onOpenRelease: (NewRelease) -> Unit,
    onOpenArtist: (String) -> Unit,
    resolving: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val releaseInteraction = remember { MutableInteractionSource() }
    Box(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ArtworkImage(
                    model = release.artistImageUrl,
                    contentDescription = "Open ${release.artistName}",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            haptic.quickClick()
                            onOpenArtist(release.artistName)
                        },
                    shape = CircleShape,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        "New release",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        release.artistName,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(releaseInteraction)
                    .clip(cardShapes.largeIncreased)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${release.type.label} ${release.title} by ${release.artistName}"
                    }
                    .clickable(interactionSource = releaseInteraction, indication = null, role = Role.Button) {
                        haptic.quickClick()
                        onOpenRelease(release)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box {
                    ArtworkImage(
                        model = release.coverUrl,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp),
                        shape = partShape(CornerPart.GRID_COVER, 32.dp),
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = resolving,
                        enter = fadeIn(InamiMotion.current.effects()),
                        exit = fadeOut(InamiMotion.current.effects()),
                        modifier = Modifier.matchParentSize(),
                    ) {
                        Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            ContainedLoadingIndicator(modifier = Modifier.size(44.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        release.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${release.type.label} • ${releaseDateLabel(release.releaseDate)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (release.type == com.tanos.inami.model.ReleaseType.SINGLE) {
                        Icons.Rounded.PlayArrow
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NewReleaseSheet(
    state: NewReleaseSheetState,
    onDismiss: () -> Unit,
    onPlayTrack: (NewReleaseTrack) -> Unit,
    onRetry: () -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val haptic = LocalHapticController.current
    val release = state.release
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ArtworkImage(
                        model = release.coverUrl,
                        contentDescription = null,
                        modifier = Modifier.size(112.dp),
                        shape = InamiArtworkShapes.hero,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(release.title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(
                            release.artistName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                haptic.quickClick()
                                onDismiss()
                                onOpenArtist(release.artistName)
                            },
                        )
                        Text(
                            "${release.type.label} • ${releaseDateLabel(release.releaseDate)}" +
                                if (state.tracks.isNotEmpty()) " • ${countOf(state.tracks.size, "song")}" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            when {
                state.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                state.tracks.isEmpty() -> item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.NewReleases, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Couldn't load the tracklist", style = MaterialTheme.typography.titleMedium)
                        FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
                    }
                }
                else -> itemsIndexed(state.tracks, key = { index, _ -> "track$index" }) { index, track ->
                    val first = index == 0
                    val last = index == state.tracks.lastIndex
                    val resolving = state.resolvingTitle == track.title
                    Surface(
                        onClick = {
                            haptic.quickClick()
                            onPlayTrack(track)
                        },
                        enabled = state.resolvingTitle == null,
                        shape = groupRowShape(first, last, inner = groupInnerCorner(standard = 4.dp), outer = groupOuterCorner(20.dp)),
                        color = if (resolving) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                track.position.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(24.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (track.durationMs > 0L) {
                                    Text(
                                        formatTrackDuration(track.durationMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (resolving) {
                                LoadingIndicator(Modifier.size(28.dp))
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val COUNTER_LINGER_MS = 700L

internal fun NewRelease.resolvingKey(): Long = onlineSongId(onlineTrackKey(title, artistName))

/**
 * Marks every release found as seen: the section folds away and stays gone until a release it has not shown yet
 * turns up.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NewReleaseDismissButton(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    InamiTooltip("Mark new releases as seen") {
        FilledTonalIconButton(
            onClick = {
                haptic.successPulse()
                onDismiss()
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = modifier.size(IconButtonDefaults.smallContainerSize()),
        ) {
            Icon(Icons.Rounded.Done, contentDescription = "Mark new releases as seen", modifier = Modifier.size(20.dp))
        }
    }
}

internal fun newReleaseHint(state: NewReleaseState, windowDays: Int): String = when {
    state.needsSource -> "Install the Deezer source in Settings › Song info › Get more sources to look for new music from your top artists."
    state.caughtUp -> "You're all caught up. New music from your top artists shows up here."
    state.loading || !state.checked -> "Checking your top artists for new music…"
    else -> "None of your top artists released anything in the last $windowDays days."
}

private fun releaseDateLabel(date: String): String = runCatching {
    val parsed = LocalDate.parse(date)
    if (parsed.year == LocalDate.now().year) {
        parsed.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    } else {
        parsed.year.toString()
    }
}.getOrDefault(date.take(4))

private fun formatTrackDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
