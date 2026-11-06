package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Waves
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
import androidx.compose.ui.unit.isSpecified
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.playerLyricsFontScale
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.feature.player.style.PlayerStylePreviewSurface
import com.tanos.inami.feature.player.style.headerSized
import com.tanos.inami.feature.player.style.headerWeightOr
import com.tanos.inami.feature.player.style.playerGlass
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.ui.unit.sp
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.withEdgeActions
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import kotlin.math.roundToInt
import com.tanos.inami.designsystem.LocalHapticController

internal enum class PlayerLookSection(val title: String, val hint: String, val icon: ImageVector) {
    STYLE("Style", "Background, cover and the look of every button", Icons.Filled.Palette),
    TOP_BAR("Top bar", "Back button, title, actions and song options", Icons.Filled.VerticalAlignTop),
    ARTWORK("Cover", "Layout, artwork and lyrics behaviour", Icons.Filled.Album),
    TRACK_INFO("Details", "Title, artist and the actions beside them", Icons.Filled.TextFields),
    PROGRESS("Progress", "Progress style, time and the quality tag", Icons.Filled.LinearScale),
    CONTROLS("Controls", "Play button, skip buttons and volume", Icons.Filled.PlayCircle),
    BOTTOM("Actions", "Output device, then place and order every action", Icons.Filled.VerticalAlignBottom),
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
    palette: ArtworkPalette? = null,
) {
    val style = settings.playerStyle
    val lyricsFirst = settings.playerAlwaysShowLyrics || settings.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    val fullBleed = style.coverStyle == PlayerCoverStyle.FULL_BLEED
    val centered = settings.playerCenterTrackInfo
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    val overflow = style.overflowPosition.takeIf { settings.playerTopShowSongProperties }
    val badgeLabel = when (style.qualityBadge) {
        QualityBadgeStyle.HIDDEN -> null
        QualityBadgeStyle.LOSSLESS -> "Lossless"
        QualityBadgeStyle.DETAILED -> "FLAC 24/96kHz"
    }
    val badgeAt: @Composable (QualityBadgePosition) -> Unit = { position ->
        if (badgeLabel != null && style.qualityBadgePosition == position) PreviewBadge(badgeLabel, style.resolvedQualityBadgeLook(position))
    }
    val outputAt: @Composable (OutputDevicePosition) -> Unit = { position ->
        if (style.showOutputDevice && style.outputDevicePosition == position) PreviewOutput(style)
    }
    BoxWithConstraints(modifier) {
        val coverHeight = (maxWidth * (1f - style.coverFadePercent / 200f) - 64.dp).coerceAtLeast(120.dp)
        PlayerStylePreviewSurface(
            style = style,
            artworkUri = artworkUri,
            palette = palette,
            shape = MaterialTheme.shapes.extraLargeIncreased,
            coverBottomFraction = 1.0f,
        ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PreviewRegion(PlayerLookSection.TOP_BAR, selected, onSelect) {
                if (settings.playerShowDragHandle) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(width = 28.dp, height = 3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (settings.playerTopShowBack) PreviewIcon(Icons.Filled.ExpandMore, style.controlStyle)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PreviewHeader(style, songArtist)
                        outputAt(OutputDevicePosition.CENTER_TOP_BAR)
                    }
                    // Only the Material layout collapses its top actions.
                    val collapsible = settings.playerTopBarStyle == PlayerTopBarStyle.COLLAPSIBLE && style.controlStyle == PlayerControlStyle.MATERIAL
                    when (if (collapsible) PlayerTopBarStyle.COLLAPSIBLE else PlayerTopBarStyle.ACTIONS) {
                        PlayerTopBarStyle.COLLAPSIBLE -> PreviewIcon(Icons.Filled.ChevronLeft, style.controlStyle)
                        PlayerTopBarStyle.ACTIONS,
                        PlayerTopBarStyle.OVERFLOW,
                        -> settings.actionsAt(PlayerActionPosition.TOP_BAR).forEach { PreviewIcon(it.icon(), style.controlStyle) }
                    }
                    outputAt(OutputDevicePosition.TOP_BAR)
                    if (overflow == PlayerOverflowPosition.TOP_BAR) PreviewIcon(Icons.Filled.MoreHoriz, style.controlStyle)
                }
            }
            PreviewRegion(PlayerLookSection.ARTWORK, selected, onSelect) {
                Box(
                    Modifier.fillMaxWidth().height(if (fullBleed && !lyricsFirst) coverHeight else 168.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        lyricsFirst -> PreviewLyrics()
                        fullBleed -> Unit
                        else -> ArtworkImage(
                            model = artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(168.dp),
                            shape = MaterialTheme.shapes.extraLarge,
                        )
                    }
                }
            }
            PreviewRegion(PlayerLookSection.TRACK_INFO, selected, onSelect) {
                val lyricLine: @Composable (Modifier) -> Unit = { lyricModifier ->
                    if (settings.playerShowOneLineLyric && !lyricsFirst) {
                        Text(
                            "A shame, you seemed an honest man",
                            style = MaterialTheme.typography.labelMedium.let {
                                val scale = playerLyricsFontScale(settings.playerOneLineLyricsFontScalePercent)
                                it.copy(fontSize = it.fontSize * scale, lineHeight = if (it.lineHeight.isSpecified) it.lineHeight * scale else it.lineHeight)
                            },
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = textAlign,
                            maxLines = 1,
                            modifier = lyricModifier.fillMaxWidth(),
                        )
                    }
                }
                if (style.lyricLinePosition == LyricLinePosition.ABOVE_TITLE) lyricLine(Modifier.padding(bottom = 2.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO_START).forEach { PreviewIcon(it.icon(), style.controlStyle) }
                    Column(
                        Modifier.weight(1f).padding(horizontal = 4.dp),
                        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        Text(
                            songTitle,
                            style = when (style.titleSize) {
                                PlayerTitleSize.COMPACT -> MaterialTheme.typography.titleSmallEmphasized
                                PlayerTitleSize.REGULAR -> MaterialTheme.typography.titleMediumEmphasized
                                PlayerTitleSize.LARGE -> MaterialTheme.typography.titleLargeEmphasized
                            },
                            maxLines = 1,
                            overflow = if (style.marqueeTitle) TextOverflow.Clip else TextOverflow.Ellipsis,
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
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO).forEach {
                        PreviewIcon(it.icon(), style.controlStyle, disc = style.controlStyle == PlayerControlStyle.PLAIN)
                    }
                    outputAt(OutputDevicePosition.TRACK_INFO)
                    if (overflow == PlayerOverflowPosition.TRACK_INFO) {
                        PreviewIcon(Icons.Filled.MoreHoriz, style.controlStyle, disc = style.controlStyle == PlayerControlStyle.PLAIN)
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
                    badgeAt(QualityBadgePosition.TRACK_INFO)
                }
                if (style.lyricLinePosition == LyricLinePosition.ABOVE_PROGRESS) lyricLine(Modifier.padding(top = 4.dp))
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
                    inactiveColor = if (style.immersive) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerHighest,
                    fluid = settings.fluidProgressEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("1:41", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        badgeAt(QualityBadgePosition.UNDER_PROGRESS)
                        outputAt(OutputDevicePosition.UNDER_PROGRESS)
                    }
                    Text(
                        if (style.remainingTime) "\u22122:37" else "4:18",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PreviewRegion(PlayerLookSection.CONTROLS, selected, onSelect) {
                val seek = style.transportIcons == TransportIconStyle.SEEK
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TransportSlot(settings.actionsAt(PlayerActionPosition.TRANSPORT_START).firstOrNull(), style.controlStyle)
                    PreviewSkip(if (seek) Icons.Filled.FastRewind else Icons.Filled.SkipPrevious, style.controlStyle)
                    if (style.playButtonStyle == PlayButtonStyle.SHAPE) {
                        PreviewPlayButton(radiusDp = playButtonRadiusDp, wide = settings.playerPlayButtonWide)
                    } else {
                        PreviewStyledPlay(style.playButtonStyle, style.controlStyle)
                    }
                    PreviewSkip(if (seek) Icons.Filled.FastForward else Icons.Filled.SkipNext, style.controlStyle)
                    TransportSlot(settings.actionsAt(PlayerActionPosition.TRANSPORT_END).firstOrNull(), style.controlStyle)
                }
                if (style.showVolumeSlider) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(
                            Modifier.weight(1f).height(4.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)),
                        ) {
                            Box(Modifier.fillMaxWidth(0.7f).height(4.dp).background(MaterialTheme.colorScheme.onSurface))
                        }
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            PreviewRegion(PlayerLookSection.BOTTOM, selected, onSelect) {
                val bottomActions = settings.actionsAt(PlayerActionPosition.BOTTOM).withEdgeActions()
                val overflowInBottom = overflow == PlayerOverflowPosition.BOTTOM ||
                    (!settings.playerTopShowSongProperties && bottomActions.isNotEmpty())
                val outputInBottom = style.showOutputDevice && style.outputDevicePosition == OutputDevicePosition.BOTTOM
                val outputAtEdge = style.showOutputDevice && style.outputDevicePosition.inBottomRow && !outputInBottom
                val hasCenter = outputInBottom || outputAtEdge || overflowInBottom ||
                    (badgeLabel != null && style.qualityBadgePosition == QualityBadgePosition.BOTTOM)
                Row(
                    Modifier.fillMaxWidth().height(32.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (bottomActions.isEmpty() && !hasCenter) {
                        Text(
                            "No bottom actions",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val half = (bottomActions.size + 1) / 2
                        outputAt(OutputDevicePosition.BOTTOM_LEFT)
                        bottomActions.take(half).forEach { PreviewIcon(it.icon(), style.controlStyle) }
                        badgeAt(QualityBadgePosition.BOTTOM)
                        outputAt(OutputDevicePosition.BOTTOM)
                        if (overflowInBottom) PreviewIcon(Icons.Filled.MoreHoriz, style.controlStyle)
                        bottomActions.drop(half).forEach { PreviewIcon(it.icon(), style.controlStyle) }
                        outputAt(OutputDevicePosition.BOTTOM_RIGHT)
                    }
                }
                if (outputInBottom && style.resolvedOutputDeviceLook == OutputDeviceLook.MATCH_BUTTONS) {
                    Text(
                        "This phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
    val haptic = LocalHapticController.current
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
            .selectable(selected = isSelected, role = Role.Tab, onClick = { haptic.quickClick(); onSelect(section) })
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
            style = MaterialTheme.typography.titleMediumEmphasized,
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
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Pause, null, Modifier.size(28.dp)) }
    }
}

@Composable
private fun PreviewStyledPlay(play: PlayButtonStyle, controls: PlayerControlStyle) {
    val scheme = MaterialTheme.colorScheme
    val shape = CircleShape
    val container = when {
        play == PlayButtonStyle.GLYPH -> Modifier
        controls == PlayerControlStyle.GLASS -> Modifier.playerGlass(shape)
        controls == PlayerControlStyle.PLAIN -> Modifier.clip(shape).background(scheme.onSurface)
        else -> Modifier.clip(shape).background(scheme.primaryContainer)
    }
    val tint = when {
        play == PlayButtonStyle.GLYPH || controls == PlayerControlStyle.GLASS -> scheme.onSurface
        controls == PlayerControlStyle.PLAIN -> scheme.surface
        else -> scheme.onPrimaryContainer
    }
    Row(
        modifier = Modifier
            .height(if (play == PlayButtonStyle.PILL) 48.dp else 56.dp)
            .then(if (play == PlayButtonStyle.PILL) Modifier.width(112.dp) else Modifier.size(56.dp))
            .then(container),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Pause, null, Modifier.size(if (play == PlayButtonStyle.GLYPH) 40.dp else 26.dp), tint = tint)
        if (play == PlayButtonStyle.PILL) {
            Spacer(Modifier.width(6.dp))
            Text("Pause", style = MaterialTheme.typography.labelLarge, color = tint)
        }
    }
}

@Composable
private fun PreviewSkip(icon: ImageVector, controls: PlayerControlStyle) {
    when (controls) {
        PlayerControlStyle.GLASS -> Box(Modifier.size(40.dp).playerGlass(CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
        PlayerControlStyle.PLAIN -> Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurface)
        PlayerControlStyle.MATERIAL -> Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewBadge(label: String, look: QualityBadgeLook) {
    val shape = RoundedCornerShape(if (look == QualityBadgeLook.GLASS) 50 else 6)
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (look == QualityBadgeLook.TEXT) FontWeight.SemiBold else null,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .then(
                when (look) {
                    QualityBadgeLook.GLASS -> Modifier.playerGlass(shape)
                    QualityBadgeLook.TEXT -> Modifier
                    QualityBadgeLook.CHIP, QualityBadgeLook.MATCH_BUTTONS ->
                        Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), shape)
                },
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun PreviewOutput(style: PlayerStyle) {
    when (style.resolvedOutputDeviceLook) {
        OutputDeviceLook.MATCH_BUTTONS, OutputDeviceLook.ICON -> PreviewIcon(Icons.Filled.PhoneAndroid, style.controlStyle)
        OutputDeviceLook.CHIP -> PreviewBadge("This phone", QualityBadgeLook.CHIP)
        OutputDeviceLook.GLASS -> PreviewBadge("This phone", QualityBadgeLook.GLASS)
        OutputDeviceLook.TEXT -> PreviewBadge("This phone", QualityBadgeLook.TEXT)
    }
}

@Composable
private fun PreviewHeader(style: PlayerStyle, source: String) {
    when (style.header) {
        PlayerHeaderStyle.NONE -> Unit
        PlayerHeaderStyle.NOW_PLAYING -> Text(
            "NOW PLAYING",
            style = style.headerSized(MaterialTheme.typography.labelSmall),
            fontWeight = style.headerWeightOr(FontWeight.Bold),
            letterSpacing = 1.2.sp,
            maxLines = 1,
        )
        PlayerHeaderStyle.PLAYING_FROM -> Text(
            "Playing from $source",
            style = style.headerSized(MaterialTheme.typography.labelSmall),
            fontWeight = style.headerWeightOr(FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        PlayerHeaderStyle.NAME_ONLY -> Text(
            source,
            style = style.headerSized(MaterialTheme.typography.labelMedium),
            fontWeight = style.headerWeightOr(FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TransportSlot(action: PlayerCustomAction?, controls: PlayerControlStyle) {
    if (action != null) PreviewIcon(action.icon(), controls) else Spacer(Modifier.size(28.dp))
}

@Composable
private fun PreviewIcon(icon: ImageVector, controls: PlayerControlStyle = PlayerControlStyle.MATERIAL, disc: Boolean = false, size: Int = 20) {
    val scheme = MaterialTheme.colorScheme
    val container = when {
        controls == PlayerControlStyle.GLASS -> Modifier.size(30.dp).playerGlass(CircleShape)
        disc -> Modifier.size(28.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.12f))
        else -> Modifier.size(size.dp + 8.dp)
    }
    Box(Modifier.padding(horizontal = 2.dp).then(container), contentAlignment = Alignment.Center) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(if (controls == PlayerControlStyle.MATERIAL) size.dp else (size - 4).dp),
            tint = if (controls == PlayerControlStyle.MATERIAL) scheme.onSurfaceVariant else scheme.onSurface,
        )
    }
}

internal fun PlayerCustomAction.label(): String = when (this) {
    PlayerCustomAction.LIKE -> "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> "Lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> "Shuffle"
    PlayerCustomAction.REPEAT -> "Repeat"
    PlayerCustomAction.COMMENTS -> "Comments"
    PlayerCustomAction.AMBIENCE -> "Ambience"
}

internal fun PlayerCustomAction.icon(): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
    PlayerCustomAction.AMBIENCE -> Icons.Filled.Waves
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

internal fun PlayerActionPosition.isTransportSide(): Boolean =
    this == PlayerActionPosition.TRANSPORT_START || this == PlayerActionPosition.TRANSPORT_END

internal fun AppSettings.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
    PlayerCustomAction.AMBIENCE -> ambience.playerPosition
}

internal fun AppSettings.isActionEnabled(action: PlayerCustomAction): Boolean = when (action) {
    PlayerCustomAction.LIKE -> playerShowLike
    PlayerCustomAction.SLEEP_TIMER -> playerTopShowSleepTimer
    PlayerCustomAction.LYRICS -> playerTopShowLyrics && playerShowLyrics
    PlayerCustomAction.QUEUE -> playerTopShowQueue
    PlayerCustomAction.SHUFFLE -> playerShowShuffle
    PlayerCustomAction.REPEAT -> playerShowRepeat
    PlayerCustomAction.COMMENTS -> playerCommentButtonEnabled
    PlayerCustomAction.AMBIENCE -> ambience.showInPlayer
}

/** Effective placement: an action switched off reads as hidden wherever it was last placed. */
internal fun AppSettings.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionEnabled(action)) positionOf(action) else PlayerActionPosition.HIDDEN

internal fun AppSettings.actionsAt(position: PlayerActionPosition): List<PlayerCustomAction> =
    playerActionOrder.filter { positionOf(it) == position && isActionEnabled(it) }
