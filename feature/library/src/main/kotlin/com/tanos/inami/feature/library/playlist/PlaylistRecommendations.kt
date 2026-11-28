package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

/** Below this the playlist is too short to describe a taste worth continuing. */
internal const val MIN_PLAYLIST_TRACKS_FOR_RECOMMENDATIONS = 2

internal const val MAX_PLAYLIST_RECOMMENDATIONS = 12

@Immutable
data class PlaylistRecommendationsUi(
    val status: PlaylistRecommendationStatus = PlaylistRecommendationStatus.Hidden,
    val items: List<RemoteTrack> = emptyList(),
    /** Songs whose add is already applied or in flight; their card shows a check. */
    val addedIds: Set<String> = emptySet(),
    val message: String? = null,
)

enum class PlaylistRecommendationStatus { Hidden, Loading, Ready, Failed }

/**
 * The artists a playlist repeats most, one song each, as search seeds for related online songs.
 * Ties keep playlist order, so a re-open asks for the same suggestions; [offset] walks that order so a refresh
 * starts from artists the previous round did not use.
 */
internal fun playlistRecommendationSeeds(
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
    limit: Int = 2,
    offset: Int = 0,
): List<RecommendationSeed> {
    if (tracks.isEmpty() && onlineTracks.isEmpty()) return emptyList()
    val frequency = LinkedHashMap<String, Int>()
    fun count(credit: String?) {
        val key = ArtistCredit.primary(credit.orEmpty()).trim().lowercase()
        if (key.isNotEmpty()) frequency[key] = (frequency[key] ?: 0) + 1
    }
    tracks.forEach { count(it.artist) }
    onlineTracks.forEach { count(it.artist) }

    val seeds = LinkedHashMap<String, RecommendationSeed>()
    tracks.forEach { song ->
        val key = ArtistCredit.primary(song.artist).trim().lowercase()
        if (key.isEmpty() || key in seeds) return@forEach
        seeds[key] = RecommendationSeed(
            videoId = null,
            title = song.title,
            artist = song.artist,
            album = song.album,
            sourceUrl = song.streamSourceUrl,
            localSongId = song.id,
        )
    }
    onlineTracks.forEach { track ->
        val key = ArtistCredit.primary(track.artist.orEmpty()).trim().lowercase()
        if (key.isEmpty()) return@forEach
        // A song the app already knows the provider id of seeds the radio without a search.
        val seed = RecommendationSeed(
            videoId = track.youtubeInfo?.videoId,
            title = track.title,
            artist = track.artist.orEmpty(),
            album = track.album,
            sourceUrl = track.sourceUrl,
        )
        val existing = seeds[key]
        if (existing == null || (existing.videoId == null && seed.videoId != null)) seeds[key] = seed
    }
    val ordered = seeds.entries
        .sortedByDescending { frequency[it.key] ?: 0 }
        .map { it.value }
    if (ordered.size <= limit) return ordered
    val start = Math.floorMod(offset, ordered.size)
    return List(limit) { ordered[(start + it) % ordered.size] }
}

/** Identity of a song regardless of provider, so a playlist's own songs are never suggested back. */
internal fun recommendationIdentityKey(artist: String?, title: String): String =
    "${literalKey(artist)}|${literalKey(title)}"

private fun literalKey(value: String?): String =
    value.orEmpty().lowercase().filter { it.isLetterOrDigit() }

/** Round-robins the per-seed pages so one seed's tail cannot crowd out the other's picks. */
internal fun mergeRecommendationCandidates(
    batches: List<List<RecommendationCandidate>>,
    excludedKeys: Set<String>,
    excludedIds: Set<String>,
    limit: Int = MAX_PLAYLIST_RECOMMENDATIONS,
): List<RecommendationCandidate> {
    if (batches.isEmpty() || limit <= 0) return emptyList()
    val merged = ArrayList<RecommendationCandidate>(limit)
    val takenKeys = HashSet<String>()
    val takenIds = HashSet<String>(excludedIds)
    val depth = batches.maxOfOrNull { it.size } ?: 0
    for (position in 0 until depth) {
        for (batch in batches) {
            if (merged.size >= limit) break
            val candidate = batch.getOrNull(position) ?: continue
            if (candidate.remoteId.isBlank() || candidate.title.isBlank()) continue
            val key = recommendationIdentityKey(candidate.artists.firstOrNull(), candidate.title)
            if (key in excludedKeys) continue
            if (!takenIds.add(candidate.remoteId) || !takenKeys.add(key)) continue
            merged += candidate
        }
        if (merged.size >= limit) break
    }
    return merged
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistRecommendationSection(
    state: PlaylistRecommendationsUi,
    onPlay: (RemoteTrack) -> Unit,
    onAdd: (RemoteTrack) -> Unit,
    onRefresh: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.status == PlaylistRecommendationStatus.Hidden) return
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "More like this",
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.weight(1f),
            )
            val haptic = LocalHapticController.current
            InamiTooltip("Refresh suggestions") {
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        onRefresh()
                    },
                    enabled = state.status != PlaylistRecommendationStatus.Loading,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh suggestions")
                }
            }
        }
        state.message?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismissMessage, shapes = ButtonDefaults.shapes()) {
                    Text("Dismiss")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when (state.status) {
            PlaylistRecommendationStatus.Loading -> RecommendationSkeletonRow()
            PlaylistRecommendationStatus.Ready -> RecommendationRow(state, onPlay, onAdd)
            PlaylistRecommendationStatus.Failed -> RecommendationRetryRow(onRefresh)
            PlaylistRecommendationStatus.Hidden -> Unit
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun RecommendationRow(
    state: PlaylistRecommendationsUi,
    onPlay: (RemoteTrack) -> Unit,
    onAdd: (RemoteTrack) -> Unit,
) {
    val motion = InamiMotion.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.items, key = { it.sourceId }) { track ->
            RecommendationSongCard(
                track = track,
                added = track.sourceId in state.addedIds,
                onPlay = { onPlay(track) },
                onAdd = { onAdd(track) },
                modifier = Modifier.animateItem(
                    fadeInSpec = motion.effects(),
                    placementSpec = motion.spatial(),
                    fadeOutSpec = motion.fastEffects(),
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecommendationSongCard(
    track: RemoteTrack,
    added: Boolean,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val title = track.title
    val artist = track.artist?.takeIf { it.isNotBlank() } ?: "Unknown artist"
    Column(
        modifier = modifier
            .width(RecommendationCardWidth)
            .semantics(mergeDescendants = true) { contentDescription = "$title by $artist" }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
            ) {
                haptic.quickClick()
                onPlay()
            },
    ) {
        Box {
            ArtworkImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .pressScale(interactionSource),
                shape = InamiArtworkShapes.tile,
            )
            val container by animateColorAsState(
                targetValue = if (added) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                animationSpec = motion.effects(),
                label = "recommendationAddContainer",
            )
            val content by animateColorAsState(
                targetValue = if (added) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                animationSpec = motion.effects(),
                label = "recommendationAddContent",
            )
            FilledIconButton(
                onClick = {
                    if (added) {
                        haptic.quickClick()
                    } else {
                        haptic.successPulse()
                        onAdd()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = container,
                    contentColor = content,
                ),
            ) {
                AnimatedContent(
                    targetState = added,
                    transitionSpec = {
                        (fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)) togetherWith
                            fadeOut(motion.fastEffects())
                    },
                    label = "recommendationAddGlyph",
                ) { isAdded ->
                    Icon(
                        imageVector = if (isAdded) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = if (isAdded) {
                            "$title added to this playlist"
                        } else {
                            "Add $title to this playlist"
                        },
                    )
                }
            }
        }
        Column(Modifier.padding(top = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecommendationSkeletonRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(RecommendationSkeletonCount) { index ->
            val alpha = if (InamiMotion.current.decorative) {
                val pulse by rememberInfiniteTransition(label = "recommendation skeleton").animateFloat(
                    initialValue = 0.25f,
                    targetValue = 0.6f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 640, delayMillis = index * 60),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "recommendation skeleton alpha",
                )
                pulse
            } else {
                0.4f
            }
            val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
            Column(Modifier.width(RecommendationCardWidth)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(color, InamiArtworkShapes.tile),
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(12.dp)
                        .background(color, MaterialTheme.shapes.small),
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.45f)
                        .height(10.dp)
                        .background(color.copy(alpha = alpha * 0.7f), MaterialTheme.shapes.small),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecommendationRetryRow(onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Couldn’t reach the streaming catalog.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                haptic.quickClick()
                onRetry()
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Try again")
        }
    }
}

private val RecommendationCardWidth = 148.dp
private const val RecommendationSkeletonCount = 3
