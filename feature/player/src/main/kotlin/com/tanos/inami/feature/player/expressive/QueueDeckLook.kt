package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.Song

/** What the queue inside a player can do; indices are positions in the playback queue. */
class PlayerQueueActions(
    val play: (index: Int) -> Unit,
    val move: (from: Int, to: Int) -> Unit,
    val remove: (index: Int) -> Unit,
)

val LocalPlayerQueueActions = staticCompositionLocalOf { PlayerQueueActions({}, { _, _ -> }, {}) }

internal class UpcomingSong(val index: Int, val song: Song, val key: String)

/** The songs after the current one in the order they will play, each with a key that stays with it when others move. */
internal fun PlaybackState.upcoming(): List<UpcomingSong> {
    val order = playOrder.takeIf { it.isNotEmpty() && currentIndex in it } ?: queue.indices.toList()
    val seen = HashMap<Long, Int>()
    return order.drop(order.indexOf(currentIndex) + 1).mapNotNull { index ->
        val song = queue.getOrNull(index) ?: return@mapNotNull null
        val copy = seen.merge(song.id, 1, Int::plus)
        UpcomingSong(index, song, "${song.id}/$copy")
    }
}

@Composable
internal fun QueueDeckCard(modifier: Modifier) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val corner = cardCorner(32.dp)
    val coverCorner = cardCorner(16.dp)
    LookSurface(colors.card, corner, modifier) {
        InkOn(colors.card) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp * look.controlScale.coerceAtMost(1f)),
            ) {
                Row(
                    Modifier.lookGestures(look.model, look.callbacks, look.swipe),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val side = look.controlHeight(148.dp)
                    val cover: @Composable () -> Unit = {
                        LookCover(Modifier.size(side)) {
                            shape = RoundedCornerShape(lerp(size.width / 2f, coverCorner.toPx(), look.playing.value).coerceAtLeast(0f))
                            clip = true
                            translationX = look.swipe.offset.value * 0.3f
                        }
                    }
                    if (!look.style.mirrored) cover()
                    Column(Modifier.weight(1f).reportPlayerRegion(PlayerPreviewTarget.DETAILS), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LyricLine(LyricLinePosition.ABOVE_TITLE)
                        LookTitle(look.song, look.model.style, TitleStep.MEDIUM, maxLines = if (look.controlScale < 0.8f) 1 else 2)
                        LookArtist(look.song)
                        look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
                        CardButtons()
                    }
                    if (look.style.mirrored) cover()
                }
                LookProgress()
                LookTransport(QueueTransport, side = colors.onCard)
            }
        }
    }
}

/** Buttons set beside the title sit under it here, where a card leaves them room. */
@Composable
internal fun CardButtons() {
    val beside = LocalLook.current.besideTitle
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val colors = LocalLookColors.current
        beside.forEach { LookAction(it, Modifier.size(MinTouch), colors.onCard) }
        TrailingExtras()
    }
}

@Composable
internal fun UpNext(modifier: Modifier) {
    val look = LocalLook.current
    val playback = look.state.playback
    val upcoming = remember(playback.queue, playback.playOrder, playback.currentIndex) { playback.upcoming() }
    val list = rememberLazyListState()
    val reorder = rememberReorderState()
    val motion = InamiMotion.current
    val queue = LocalPlayerQueueActions.current
    val haptic = LocalHapticController.current
    val canEdit = LocalBackendUiPolicy.current.playback
    // The shuffled order isn't the queue's own, so a row can't be dropped at a place in it.
    val canMove = canEdit && !playback.shuffleEnabled
    val rowHeight = with(LocalDensity.current) { (RowHeight + RowGap).toPx() }
    LaunchedEffect(look.song.id) { list.scrollToItem(0) }
    Column(modifier.reportPlayerRegion(PlayerPreviewTarget.QUEUE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                look.state.radioTitle ?: "Up next",
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                if (upcoming.size == 1) "1 song" else "${upcoming.size} songs",
                style = MaterialTheme.typography.labelLarge,
                color = LocalContentColor.current.copy(alpha = 0.78f),
            )
        }
        when {
            upcoming.isNotEmpty() -> LazyColumn(
                state = list,
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(cardCorner(20.dp))),
                verticalArrangement = Arrangement.spacedBy(RowGap),
                contentPadding = PaddingValues(0.dp),
                userScrollEnabled = reorder.draggingIndex == null,
            ) {
                itemsIndexed(upcoming, key = { _, item -> item.key }) { position, item ->
                    UpNextRow(
                        song = item.song,
                        first = position == 0,
                        last = position == upcoming.lastIndex,
                        lifted = reorder.draggingIndex == position,
                        onPlay = {
                            haptic.raindropSplashClean()
                            queue.play(item.index)
                        },
                        onRemove = {
                            haptic.dropletSplash()
                            queue.remove(item.index)
                        },
                        canEdit = canEdit,
                        modifier = Modifier
                            .animateItem(placementSpec = if (reorder.draggingIndex == null) motion.spatial() else null)
                            .reorderableRow(reorder, position),
                    ) {
                        if (canMove) {
                            ReorderHandle(
                                state = reorder,
                                index = position,
                                count = upcoming.size,
                                rowHeightPx = rowHeight,
                                onMove = { from, to -> queue.move(upcoming[from].index, upcoming[to].index) },
                                touchPadding = 12.dp,
                            )
                        }
                    }
                }
            }
            playback.smartQueuePreparing || look.state.isRadioBuilding -> QueueNote("Finding songs that fit") { LoadingIndicator(Modifier.size(48.dp)) }
            else -> QueueNote("Nothing up next. Add songs to the queue from any song's menu.")
        }
    }
}

@Composable
private fun QueueNote(text: String, picture: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        picture?.invoke()
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalContentColor.current.copy(alpha = 0.78f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}

@Composable
private fun UpNextRow(
    song: Song,
    first: Boolean,
    last: Boolean,
    lifted: Boolean,
    canEdit: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
    handle: @Composable () -> Unit,
) {
    val colors = LocalLookColors.current
    val tile = if (lifted) colors.highlight else colors.tile
    val shape = if (lifted) RoundedCornerShape(cardCorner(20.dp)) else groupRowShape(first, last, inner = cardCorner(4.dp), outer = cardCorner(20.dp))
    Row(
        modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(shape)
            .background(tile.container)
            .clickable(enabled = canEdit, role = Role.Button, onClickLabel = "Play now", onClick = onPlay)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Row corner 20 minus its 12 padding leaves 8 for the cover.
        ArtworkImage(song.artworkUri, contentDescription = null, modifier = Modifier.size(48.dp), shape = RoundedCornerShape(cardCorner(8.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.bodyLargeEmphasized, color = tile.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = tile.ink.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canEdit) {
            IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.Close, contentDescription = "Remove ${song.title} from the queue", tint = tile.ink.copy(alpha = 0.78f))
            }
        }
        Box(Modifier.padding(end = 4.dp)) { handle() }
    }
}

internal val QueueTransport = TransportDesign(76.dp, 100f, 164f, playPlaying = 16.dp, playPaused = 38.dp, sidePlaying = 16.dp, sidePaused = 16.dp)
private val RowHeight = 72.dp
private val RowGap = 2.dp
