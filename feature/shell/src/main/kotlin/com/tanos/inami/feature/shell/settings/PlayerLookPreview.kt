package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import kotlin.math.roundToInt

internal enum class PlayerLookSection(val title: String, val hint: String, val icon: ImageVector) {
    TOP_BAR("Top bar", "Back button, actions and song properties", Icons.Filled.VerticalAlignTop),
    ARTWORK("Cover", "Artwork and lyrics behaviour", Icons.Filled.Album),
    TRACK_INFO("Details", "Title, artist and the actions beside them", Icons.Filled.TextFields),
    PROGRESS("Progress", "How playback progress is drawn", Icons.Filled.LinearScale),
    CONTROLS("Controls", "Play button shape and transport actions", Icons.Filled.PlayCircle),
    BOTTOM("Actions", "Place and order every action", Icons.Filled.VerticalAlignBottom),
}

/** Live miniature of the expanded player; every region is a tap target for its settings section. */
@Composable
internal fun PlayerLookPreview(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    playButtonRadiusDp: Int,
    selected: PlayerLookSection?,
    onSelect: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lyricsFirst = settings.playerAlwaysShowLyrics || settings.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    val centered = settings.playerCenterTrackInfo
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PreviewRegion(PlayerLookSection.TOP_BAR, selected, onSelect) {
                Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (settings.playerTopShowBack) PreviewIcon(Icons.AutoMirrored.Filled.ArrowBack)
                    Spacer(Modifier.weight(1f))
                    when (settings.playerTopBarStyle) {
                        PlayerTopBarStyle.COLLAPSIBLE -> PreviewIcon(Icons.Filled.ChevronLeft)
                        PlayerTopBarStyle.ACTIONS,
                        PlayerTopBarStyle.OVERFLOW,
                        -> settings.actionsAt(PlayerActionPosition.TOP_BAR).forEach { PreviewIcon(it.icon()) }
                    }
                    if (settings.playerTopShowSongProperties) PreviewIcon(Icons.Filled.MoreHoriz)
                }
            }
            PreviewRegion(PlayerLookSection.ARTWORK, selected, onSelect) {
                Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
                    if (lyricsFirst) {
                        PreviewLyrics()
                    } else {
                        ArtworkImage(
                            model = artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(168.dp),
                            shape = RoundedCornerShape(28.dp),
                        )
                    }
                }
            }
            PreviewRegion(PlayerLookSection.TRACK_INFO, selected, onSelect) {
                if (settings.playerShowOneLineLyric && !lyricsFirst) {
                    Text(
                        "A shame, you seemed an honest man",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = textAlign,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO_START).forEach { PreviewIcon(it.icon()) }
                    Column(
                        Modifier.weight(1f).padding(horizontal = 4.dp),
                        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        Text(
                            songTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = textAlign,
                        )
                        Text(
                            songArtist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = textAlign,
                        )
                    }
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO).forEach { PreviewIcon(it.icon()) }
                }
                if (settings.playerShowSectionSeparator) {
                    HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            PreviewRegion(PlayerLookSection.PROGRESS, selected, onSelect) {
                PlaybackProgressBar(
                    progress = .38f,
                    onProgressChange = {},
                    onProgressChangeFinished = {},
                    style = settings.progressBarStyle,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    fluid = settings.fluidProgressEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("1:41", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("4:18", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            PreviewRegion(PlayerLookSection.CONTROLS, selected, onSelect) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TransportSlot(settings.actionsAt(PlayerActionPosition.TRANSPORT_START).firstOrNull())
                    PreviewIcon(Icons.Filled.SkipPrevious, size = 26)
                    PreviewPlayButton(radiusDp = playButtonRadiusDp, wide = settings.playerPlayButtonWide)
                    PreviewIcon(Icons.Filled.SkipNext, size = 26)
                    TransportSlot(settings.actionsAt(PlayerActionPosition.TRANSPORT_END).firstOrNull())
                }
            }
            PreviewRegion(PlayerLookSection.BOTTOM, selected, onSelect) {
                val bottomActions = settings.actionsAt(PlayerActionPosition.BOTTOM)
                Row(
                    Modifier.fillMaxWidth().height(32.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (bottomActions.isEmpty()) {
                        Text(
                            "No bottom actions",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        bottomActions.forEach { PreviewIcon(it.icon()) }
                    }
                }
            }
        }
    }
}

/** Scales content down (never up) so it fits the available height, keeping it centred at the top. */
internal fun Modifier.fitToHeight(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val scale = if (constraints.hasBoundedHeight && placeable.height > constraints.maxHeight) {
        constraints.maxHeight / placeable.height.toFloat()
    } else {
        1f
    }
    layout(placeable.width, (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0.5f, 0f)
        }
    }
}

@Composable
private fun PreviewRegion(
    section: PlayerLookSection,
    selected: PlayerLookSection?,
    onSelect: (PlayerLookSection) -> Unit,
    content: @Composable () -> Unit,
) {
    val isSelected = section == selected
    val motion = InamiMotion.current
    val fill by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = motion.fastEffects(),
        label = "previewRegionFill",
    )
    val corner by animateDpAsState(
        targetValue = if (isSelected) 20.dp else 12.dp,
        animationSpec = motion.fastSpatial(),
        label = "previewRegionCorner",
    )
    val shape = RoundedCornerShape(corner)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(section) })
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) { content() }
}

@Composable
private fun PreviewLyrics() {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("And you don't seem to understand", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "A shame, you seemed an honest man",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Text("And all the fears you hold so dear", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewPlayButton(radiusDp: Int, wide: Boolean) {
    val motion = InamiMotion.current
    val corner by animateDpAsState(radiusDp.coerceIn(0, 36).dp * (28f / 36f), motion.fastSpatial(), label = "previewPlayCorner")
    val width by animateDpAsState(if (wide) 84.dp else 56.dp, motion.fastSpatial(), label = "previewPlayWidth")
    Surface(
        modifier = Modifier.width(width).height(56.dp),
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Pause, null, Modifier.size(28.dp)) }
    }
}

@Composable
private fun TransportSlot(action: PlayerCustomAction?) {
    if (action != null) PreviewIcon(action.icon()) else Spacer(Modifier.size(28.dp))
}

@Composable
private fun PreviewIcon(icon: ImageVector, size: Int = 20) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier.padding(horizontal = 4.dp).size(size.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun PlayerCustomAction.label(): String = when (this) {
    PlayerCustomAction.LIKE -> "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> "Lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> "Shuffle"
    PlayerCustomAction.REPEAT -> "Repeat"
    PlayerCustomAction.COMMENTS -> "Comments"
}

internal fun PlayerCustomAction.icon(): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
}

internal fun PlayerActionPosition.label(): String = when (this) {
    PlayerActionPosition.HIDDEN -> "Hidden"
    PlayerActionPosition.TOP_BAR -> "Top bar"
    PlayerActionPosition.TRACK_INFO_START -> "Left of title"
    PlayerActionPosition.TRACK_INFO -> "Right of title"
    PlayerActionPosition.TRANSPORT_START -> "Left control"
    PlayerActionPosition.TRANSPORT_END -> "Right control"
    PlayerActionPosition.BOTTOM -> "Bottom row"
}

internal fun PlayerActionPosition.supportsOrdering(): Boolean = when (this) {
    PlayerActionPosition.TOP_BAR,
    PlayerActionPosition.TRACK_INFO_START,
    PlayerActionPosition.TRACK_INFO,
    PlayerActionPosition.BOTTOM,
    -> true
    PlayerActionPosition.HIDDEN,
    PlayerActionPosition.TRANSPORT_START,
    PlayerActionPosition.TRANSPORT_END,
    -> false
}

internal fun AppSettings.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
}

internal fun AppSettings.isActionEnabled(action: PlayerCustomAction): Boolean = when (action) {
    PlayerCustomAction.LIKE -> playerShowLike
    PlayerCustomAction.SLEEP_TIMER -> playerTopShowSleepTimer
    PlayerCustomAction.LYRICS -> playerTopShowLyrics && playerShowLyrics
    PlayerCustomAction.QUEUE -> playerTopShowQueue
    PlayerCustomAction.SHUFFLE -> playerShowShuffle
    PlayerCustomAction.REPEAT -> playerShowRepeat
    PlayerCustomAction.COMMENTS -> playerCommentButtonEnabled
}

/** Effective placement: an action switched off reads as hidden wherever it was last placed. */
internal fun AppSettings.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionEnabled(action)) positionOf(action) else PlayerActionPosition.HIDDEN

internal fun AppSettings.actionsAt(position: PlayerActionPosition): List<PlayerCustomAction> =
    playerActionOrder.filter { positionOf(it) == position && isActionEnabled(it) }
