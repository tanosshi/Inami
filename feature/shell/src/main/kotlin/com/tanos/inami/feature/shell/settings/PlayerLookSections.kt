package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.model.FeatureId
import com.tanos.inami.data.toggle
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.model.MAX_DIM_PERCENT
import com.tanos.inami.model.HEADER_SCALE_RANGE
import com.tanos.inami.model.HEADER_WEIGHT_RANGE
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlainPlayerLayout
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.model.TransportShape
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.model.LyricLinePosition

private val Defaults = PlayerLookSnapshot()

@Composable
internal fun PlayerLookSectionBody(
    section: PlayerLookSection,
    editor: LookEditor,
    onOpenProgressStyles: () -> Unit,
    onJump: (PlayerLookSection) -> Unit,
) {
    when (section) {
        PlayerLookSection.COVER -> CoverSection(editor)
        PlayerLookSection.DETAILS -> DetailsSection(editor, onJump)
        PlayerLookSection.PROGRESS -> ProgressSection(editor, onOpenProgressStyles)
        PlayerLookSection.CONTROLS -> ControlsSection(editor, onJump)
        PlayerLookSection.TOP_BAR -> TopBarSection(editor, onJump)
        PlayerLookSection.BOTTOM -> BottomSection(editor, onJump)
        PlayerLookSection.ACTIONS -> ActionsSection(editor)
        PlayerLookSection.OPTIONS -> Unit
    }
}

@Composable
private fun CoverSection(editor: LookEditor) {
    val look = editor.look
    val style = look.playerStyle
    val modernEffects = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    LookGroup {
        LookChoice(
            title = "Cover",
            options = PlayerCoverStyle.entries,
            selected = style.coverStyle,
            label = { if (it == PlayerCoverStyle.CARD) "Card" else "Edge to edge" },
            onSelect = { cover -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = cover)) } },
            supporting = "Card keeps the artwork inside the page; edge to edge lets it run past the top",
            modified = style.coverStyle != Defaults.playerStyle.coverStyle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = Defaults.playerStyle.coverStyle)) }
            },
        )
        LookChoice(
            title = "Shape",
            options = PlayerCoverShape.entries,
            selected = style.coverShape,
            label = {
                when (it) {
                    PlayerCoverShape.ROUNDED -> "Rounded"
                    PlayerCoverShape.SQUARE -> "Square"
                    PlayerCoverShape.CIRCLE -> "Circle"
                }
            },
            onSelect = { shape -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverShape = shape)) } },
            disabledReason = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                "An edge-to-edge cover fills the width, so it has no outline to round"
            } else {
                null
            },
            disabledFix = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                LookFix("Use a card cover") {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = PlayerCoverStyle.CARD)) }
                }
            } else {
                null
            },
            modified = style.coverShape != Defaults.playerStyle.coverShape,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverShape = Defaults.playerStyle.coverShape)) }
            },
        )
        LookReveal(style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
            LookSlider(
                title = "Cover fade",
                value = style.coverFadePercent,
                range = 10..80,
                defaultValue = Defaults.playerStyle.coverFadePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(coverFadePercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverFadePercent = v)) } },
            )
        }
    }
    LookGroup {
        LookChoice(
            title = "Background",
            options = PlayerBackdrop.entries,
            selected = style.backdrop,
            label = { it.label() },
            onSelect = { backdrop -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(backdrop = backdrop)) } },
            supporting = style.backdrop.hint(),
            modified = style.backdrop != Defaults.playerStyle.backdrop,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(backdrop = Defaults.playerStyle.backdrop)) }
            },
        )
        LookReveal(style.backdrop == PlayerBackdrop.BLUR || style.backdrop == PlayerBackdrop.FLUID) {
            LookSlider(
                title = "Blur",
                value = style.blurPercent,
                range = 0..100,
                steps = 9,
                defaultValue = Defaults.playerStyle.blurPercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(blurPercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(blurPercent = v)) } },
            )
        }
        LookReveal(style.backdrop != PlayerBackdrop.THEME) {
            LookSlider(
                title = "Dim",
                value = style.dimPercent,
                range = 0..MAX_DIM_PERCENT,
                defaultValue = Defaults.playerStyle.dimPercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(dimPercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(dimPercent = v)) } },
            )
        }
        LookReveal(style.backdrop == PlayerBackdrop.FLUID) {
            LookSwitch(
                title = "Flowing motion",
                supporting = "Keeps the background moving while music plays",
                checked = style.animatedBackdrop && modernEffects,
                onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(animatedBackdrop = on)) } },
                enabled = modernEffects,
                disabledReason = if (modernEffects) null else "Needs Android 12",
                modified = style.animatedBackdrop != Defaults.playerStyle.animatedBackdrop,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(animatedBackdrop = Defaults.playerStyle.animatedBackdrop))
                    }
                },
            )
        }
    }
    LookGroup {
        LookSwitch(
            title = "Tap cover for lyrics",
            supporting = "Swap the artwork for synced lyrics",
            checked = look.playerArtworkTapShowsLyrics,
            onCheckedChange = { on -> editor.commit { it.copy(playerArtworkTapShowsLyrics = on) } },
            modified = look.playerArtworkTapShowsLyrics != Defaults.playerArtworkTapShowsLyrics,
            onReset = { editor.commit { it.copy(playerArtworkTapShowsLyrics = Defaults.playerArtworkTapShowsLyrics) } },
        )
        LookSwitch(
            title = "Start with lyrics",
            supporting = "Open the player on lyrics instead of artwork",
            checked = look.playerAlwaysShowLyrics,
            onCheckedChange = { on -> editor.commit { it.copy(playerAlwaysShowLyrics = on) } },
            modified = look.playerAlwaysShowLyrics != Defaults.playerAlwaysShowLyrics,
            onReset = { editor.commit { it.copy(playerAlwaysShowLyrics = Defaults.playerAlwaysShowLyrics) } },
        )
    }
}

@Composable
private fun DetailsSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookChoice(
            title = "Title size",
            options = PlayerTitleSize.entries,
            selected = style.titleSize,
            label = {
                when (it) {
                    PlayerTitleSize.COMPACT -> "Compact"
                    PlayerTitleSize.REGULAR -> "Regular"
                    PlayerTitleSize.LARGE -> "Large"
                }
            },
            onSelect = { size -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(titleSize = size)) } },
            modified = style.titleSize != Defaults.playerStyle.titleSize,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(titleSize = Defaults.playerStyle.titleSize)) }
            },
        )
        LookSwitch(
            title = "Scroll long titles",
            supporting = "One line that glides instead of wrapping",
            checked = style.marqueeTitle,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(marqueeTitle = on)) } },
            modified = style.marqueeTitle != Defaults.playerStyle.marqueeTitle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(marqueeTitle = Defaults.playerStyle.marqueeTitle)) }
            },
        )
        LookSwitch(
            title = "Center title and artist",
            supporting = null,
            checked = look.playerCenterTrackInfo,
            onCheckedChange = { on -> editor.commit { it.copy(playerCenterTrackInfo = on) } },
            modified = look.playerCenterTrackInfo != Defaults.playerCenterTrackInfo,
            onReset = { editor.commit { it.copy(playerCenterTrackInfo = Defaults.playerCenterTrackInfo) } },
        )
        LookSwitch(
            title = "One-line lyric",
            supporting = "Shows the current line while artwork is visible",
            checked = look.playerShowOneLineLyric,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowOneLineLyric = on) } },
            modified = look.playerShowOneLineLyric != Defaults.playerShowOneLineLyric,
            onReset = { editor.commit { it.copy(playerShowOneLineLyric = Defaults.playerShowOneLineLyric) } },
        )
        LookReveal(look.playerShowOneLineLyric) {
            LookChoice(
                title = "Lyric line position",
                options = LyricLinePosition.entries,
                selected = style.lyricLinePosition,
                label = {
                    when (it) {
                        LyricLinePosition.ABOVE_TITLE -> "Above title"
                        LyricLinePosition.ABOVE_PROGRESS -> "Above progress bar"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(lyricLinePosition = position)) }
                },
                modified = style.lyricLinePosition != Defaults.playerStyle.lyricLinePosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(lyricLinePosition = Defaults.playerStyle.lyricLinePosition))
                    }
                },
            )
            LookSlider(
                title = "Lyric line size",
                value = look.playerOneLineLyricsFontScalePercent,
                range = PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT..PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
                defaultValue = Defaults.playerOneLineLyricsFontScalePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerOneLineLyricsFontScalePercent = v) } },
                onCommit = { v -> editor.commit { it.copy(playerOneLineLyricsFontScalePercent = v) } },
            )
        }
        LookSwitch(
            title = "Section separator",
            supporting = "Divider under the track details",
            checked = look.playerShowSectionSeparator,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowSectionSeparator = on) } },
            modified = look.playerShowSectionSeparator != Defaults.playerShowSectionSeparator,
            onReset = { editor.commit { it.copy(playerShowSectionSeparator = Defaults.playerShowSectionSeparator) } },
        )
    }
    LookGroup {
        LookChoice(
            title = "Header",
            options = PlayerHeaderStyle.entries,
            selected = style.header,
            label = {
                when (it) {
                    PlayerHeaderStyle.NONE -> "None"
                    PlayerHeaderStyle.NOW_PLAYING -> "Now playing"
                    PlayerHeaderStyle.PLAYING_FROM -> "Playing from"
                    PlayerHeaderStyle.NAME_ONLY -> "Name only"
                }
            },
            onSelect = { header -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(header = header)) } },
            supporting = if (style.header == PlayerHeaderStyle.NAME_ONLY) {
                "Just the album, or the artist when there is none"
            } else {
                "The small line above the artwork"
            },
            modified = style.header != Defaults.playerStyle.header,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(header = Defaults.playerStyle.header)) }
            },
        )
        LookReveal(style.header != PlayerHeaderStyle.NONE) {
            LookSlider(
                title = "Header size",
                value = style.headerScalePercent,
                range = HEADER_SCALE_RANGE,
                defaultValue = Defaults.playerStyle.headerScalePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(headerScalePercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(headerScalePercent = v)) } },
            )
            LookSlider(
                title = "Header weight",
                value = style.headerWeight,
                range = HEADER_WEIGHT_RANGE,
                steps = HEADER_WEIGHT_RANGE.last - HEADER_WEIGHT_RANGE.first - 1,
                defaultValue = Defaults.playerStyle.headerWeight,
                valueLabel = ::headerWeightLabel,
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(headerWeight = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(headerWeight = v)) } },
            )
        }
    }
    LookPlacedActions(
        title = "Beside the title",
        actions = look.actionsAt(PlayerActionPosition.TRACK_INFO_START) + look.actionsAt(PlayerActionPosition.TRACK_INFO),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

@Composable
private fun ProgressSection(editor: LookEditor, onOpenProgressStyles: () -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookLink(
            title = "Seek bar style",
            value = look.progressBarStyle.displayName(),
            buttonLabel = "Browse",
            onClick = onOpenProgressStyles,
        )
        LookSwitch(
            title = "Fluid movement",
            supporting = "Glide between positions instead of stepping",
            checked = look.fluidProgressEnabled,
            onCheckedChange = { on -> editor.commit { it.copy(fluidProgressEnabled = on) } },
            modified = look.fluidProgressEnabled != Defaults.fluidProgressEnabled,
            onReset = { editor.commit { it.copy(fluidProgressEnabled = Defaults.fluidProgressEnabled) } },
        )
        LookSwitch(
            title = "Time remaining",
            supporting = "Counts down instead of showing the length",
            checked = style.remainingTime,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(remainingTime = on)) } },
            modified = style.remainingTime != Defaults.playerStyle.remainingTime,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(remainingTime = Defaults.playerStyle.remainingTime)) }
            },
        )
        LookSwitch(
            title = "Seek bar micro-transitions",
            supporting = "Time digits roll, and the bar thickens while you drag it",
            checked = style.microTransitions,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(microTransitions = on)) } },
            modified = style.microTransitions != Defaults.playerStyle.microTransitions,
            onReset = {
                editor.commit {
                    it.copy(playerStyle = it.playerStyle.copy(microTransitions = Defaults.playerStyle.microTransitions))
                }
            },
        )
    }
    LookGroup {
        LookChoice(
            title = "Quality tag",
            options = QualityBadgeStyle.entries,
            selected = style.qualityBadge,
            label = {
                when (it) {
                    QualityBadgeStyle.HIDDEN -> "Off"
                    QualityBadgeStyle.LOSSLESS -> "Lossless"
                    QualityBadgeStyle.DETAILED -> "Detailed"
                }
            },
            onSelect = { badge -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadge = badge)) } },
            supporting = when (style.qualityBadge) {
                QualityBadgeStyle.HIDDEN -> null
                QualityBadgeStyle.LOSSLESS -> "Only appears for lossless and hi-res sources"
                QualityBadgeStyle.DETAILED -> "Codec, bit depth and sample rate for every song"
            },
            modified = style.qualityBadge != Defaults.playerStyle.qualityBadge,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadge = Defaults.playerStyle.qualityBadge)) }
            },
        )
        LookReveal(style.qualityBadge != QualityBadgeStyle.HIDDEN) {
            LookChoice(
                title = "Quality tag position",
                options = QualityBadgePosition.entries,
                selected = style.qualityBadgePosition,
                label = {
                    when (it) {
                        QualityBadgePosition.UNDER_PROGRESS -> "Under progress"
                        QualityBadgePosition.TRACK_INFO -> "By the title"
                        QualityBadgePosition.BOTTOM -> "Bottom"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgePosition = position)) }
                },
                modified = style.qualityBadgePosition != Defaults.playerStyle.qualityBadgePosition,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(qualityBadgePosition = Defaults.playerStyle.qualityBadgePosition),
                        )
                    }
                },
            )
            LookChoice(
                title = "Quality tag look",
                options = QualityBadgeLook.entries,
                selected = style.qualityBadgeLook,
                label = {
                    when (it) {
                        QualityBadgeLook.MATCH_BUTTONS -> "Auto"
                        QualityBadgeLook.CHIP -> "Chip"
                        QualityBadgeLook.GLASS -> "Glass"
                        QualityBadgeLook.TEXT -> "Text"
                    }
                },
                onSelect = { badgeLook ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgeLook = badgeLook)) }
                },
                supporting = when (style.qualityBadgeLook) {
                    QualityBadgeLook.MATCH_BUTTONS -> "Follows the player layout"
                    QualityBadgeLook.CHIP -> "A tonal tag"
                    QualityBadgeLook.GLASS -> "A frosted glass pill"
                    QualityBadgeLook.TEXT -> "Bare text with a headphone glyph"
                },
                modified = style.qualityBadgeLook != Defaults.playerStyle.qualityBadgeLook,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(qualityBadgeLook = Defaults.playerStyle.qualityBadgeLook))
                    }
                },
            )
            LookSwitch(
                title = "Show where it streams from",
                supporting = "Online songs name their source in the tag, like Soulseek · FLAC or YouTube",
                checked = style.qualityBadgeSource,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgeSource = on)) }
                },
                modified = style.qualityBadgeSource != Defaults.playerStyle.qualityBadgeSource,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(qualityBadgeSource = Defaults.playerStyle.qualityBadgeSource))
                    }
                },
            )
        }
    }
}

@Composable
private fun ControlsSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookPictureChoice(
            title = "Play button",
            options = PlayButtonStyle.entries,
            art = { PlayButtonMini(it) },
            selected = style.playButtonStyle,
            label = {
                when (it) {
                    PlayButtonStyle.SHAPE -> "Shape"
                    PlayButtonStyle.PILL -> "Pill"
                    PlayButtonStyle.CIRCLE -> "Circle"
                    PlayButtonStyle.GLYPH -> "Icon"
                }
            },
            onSelect = { play -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = play)) } },
            modified = style.playButtonStyle != Defaults.playerStyle.playButtonStyle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = Defaults.playerStyle.playButtonStyle)) }
            },
        )
        LookReveal(style.playButtonStyle == PlayButtonStyle.SHAPE) {
            LookSlider(
                title = if (look.playerPlayButtonAnimateRadius) "Paused corner radius" else "Play button corner radius",
                value = look.playerPlayButtonCornerRadiusDp,
                range = 0..MaxPlayRadiusDp,
                steps = MaxPlayRadiusDp - 1,
                defaultValue = Defaults.playerPlayButtonCornerRadiusDp,
                valueLabel = { "$it dp" },
                onPreview = { v -> editor.draft { it.copy(playerPlayButtonCornerRadiusDp = v) } },
                onCommit = { v -> editor.commit { it.copy(playerPlayButtonCornerRadiusDp = v) } },
            )
            LookSwitch(
                title = "Wide play button",
                supporting = null,
                checked = look.playerPlayButtonWide,
                onCheckedChange = { on -> editor.commit { it.copy(playerPlayButtonWide = on) } },
                modified = look.playerPlayButtonWide != Defaults.playerPlayButtonWide,
                onReset = { editor.commit { it.copy(playerPlayButtonWide = Defaults.playerPlayButtonWide) } },
            )
            LookSwitch(
                title = "Morph while playing",
                supporting = "Animate to a second radius during playback",
                checked = look.playerPlayButtonAnimateRadius,
                onCheckedChange = { on -> editor.commit { it.copy(playerPlayButtonAnimateRadius = on) } },
                modified = look.playerPlayButtonAnimateRadius != Defaults.playerPlayButtonAnimateRadius,
                onReset = { editor.commit { it.copy(playerPlayButtonAnimateRadius = Defaults.playerPlayButtonAnimateRadius) } },
            )
            LookReveal(look.playerPlayButtonAnimateRadius) {
                LookSlider(
                    title = "Playing corner radius",
                    value = look.playerPlayButtonPlayingRadiusDp,
                    range = 0..MaxPlayRadiusDp,
                    steps = MaxPlayRadiusDp - 1,
                    defaultValue = Defaults.playerPlayButtonPlayingRadiusDp,
                    valueLabel = { "$it dp" },
                    onPreview = { v -> editor.draft { it.copy(playerPlayButtonPlayingRadiusDp = v) } },
                    onCommit = { v -> editor.commit { it.copy(playerPlayButtonPlayingRadiusDp = v) } },
                )
            }
        }
        LookPictureChoice(
            title = "Skip buttons",
            options = TransportIconStyle.entries,
            art = { TransportIconMini(it) },
            selected = style.transportIcons,
            label = {
                when (it) {
                    TransportIconStyle.SKIP -> "Skip"
                    TransportIconStyle.SEEK -> "Seek arrows"
                    TransportIconStyle.SEEK_10 -> "10 seconds"
                }
            },
            supporting = if (style.transportIcons == TransportIconStyle.SEEK_10) "Jump back or forward 10 seconds in the song" else null,
            onSelect = { icons -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportIcons = icons)) } },
            modified = style.transportIcons != Defaults.playerStyle.transportIcons,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportIcons = Defaults.playerStyle.transportIcons)) }
            },
        )
        LookPictureChoice(
            title = "Skip button size",
            options = TransportShape.entries,
            art = { TransportShapeMini(it) },
            selected = style.transportShape,
            label = { if (it == TransportShape.STANDARD) "Standard" else "Large round" },
            onSelect = { shape -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportShape = shape)) } },
            modified = style.transportShape != Defaults.playerStyle.transportShape,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportShape = Defaults.playerStyle.transportShape)) }
            },
        )
        LookChoice(
            title = "Button style",
            options = PlayerControlStyle.entries,
            selected = style.controlStyle,
            label = {
                when (it) {
                    PlayerControlStyle.MATERIAL -> "Material"
                    PlayerControlStyle.PLAIN -> "Plain"
                    PlayerControlStyle.GLASS -> "Glass"
                }
            },
            onSelect = { control -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = control)) } },
            supporting = "Material uses the theme's buttons; Plain and Glass give the player its own skin",
            modified = style.controlStyle != Defaults.playerStyle.controlStyle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = Defaults.playerStyle.controlStyle)) }
            },
        )
        LookSwitch(
            title = "Volume slider",
            supporting = "Media volume under the controls",
            checked = style.showVolumeSlider,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = on)) } },
            modified = style.showVolumeSlider != Defaults.playerStyle.showVolumeSlider,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = Defaults.playerStyle.showVolumeSlider)) }
            },
        )
        if (style.controlStyle == PlayerControlStyle.PLAIN) {
            LookSwitch(
                title = "Stacked layout",
                supporting = "Cover under the status bar, side actions below play, times above the seek bar",
                checked = style.plainLayout == PlainPlayerLayout.FROSTED_STACK,
                onCheckedChange = { on ->
                    val layout = if (on) PlainPlayerLayout.FROSTED_STACK else PlainPlayerLayout.LEGACY
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(plainLayout = layout)) }
                },
                modified = style.plainLayout != Defaults.playerStyle.plainLayout,
                onReset = {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(plainLayout = Defaults.playerStyle.plainLayout)) }
                },
            )
        }
    }
    val stacked = style.controlStyle == PlayerControlStyle.PLAIN && style.plainLayout == PlainPlayerLayout.FROSTED_STACK
    LookPlacedActions(
        title = if (stacked) "Below play" else "Beside play",
        actions = look.actionsAt(PlayerActionPosition.TRANSPORT_START) + look.actionsAt(PlayerActionPosition.TRANSPORT_END),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

@Composable
private fun TopBarSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    val material = style.controlStyle == PlayerControlStyle.MATERIAL
    LookGroup {
        LookChoice(
            title = "Top actions",
            options = listOf(PlayerHeaderTopStyle.ACTIONS, PlayerHeaderTopStyle.COLLAPSIBLE),
            selected = if (look.playerTopBarStyle == com.tanos.inami.model.PlayerTopBarStyle.COLLAPSIBLE) {
                PlayerHeaderTopStyle.COLLAPSIBLE
            } else {
                PlayerHeaderTopStyle.ACTIONS
            },
            label = { if (it == PlayerHeaderTopStyle.COLLAPSIBLE) "Collapsible" else "Icons" },
            onSelect = { picked ->
                editor.commit {
                    it.copy(
                        playerTopBarStyle = if (picked == PlayerHeaderTopStyle.COLLAPSIBLE) {
                            com.tanos.inami.model.PlayerTopBarStyle.COLLAPSIBLE
                        } else {
                            com.tanos.inami.model.PlayerTopBarStyle.ACTIONS
                        },
                    )
                }
            },
            supporting = "Icons stay in the bar; collapsible hides them behind a chevron",
            disabledReason = if (material) null else "Only the Material layout collapses its top actions",
            disabledFix = if (material) {
                null
            } else {
                LookFix("Use the Material layout") {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = PlayerControlStyle.MATERIAL)) }
                }
            },
            modified = look.playerTopBarStyle != Defaults.playerTopBarStyle,
            onReset = { editor.commit { it.copy(playerTopBarStyle = Defaults.playerTopBarStyle) } },
        )
        LookSwitch(
            title = "Drag handle",
            supporting = DragHandleHint,
            checked = look.playerShowDragHandle,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowDragHandle = on) } },
            modified = look.playerShowDragHandle != Defaults.playerShowDragHandle,
            onReset = { editor.commit { it.copy(playerShowDragHandle = Defaults.playerShowDragHandle) } },
        )
        LookSwitch(
            title = "Back button",
            supporting = null,
            checked = look.playerTopShowBack,
            onCheckedChange = { on -> editor.commit { it.copy(playerTopShowBack = on) } },
            modified = look.playerTopShowBack != Defaults.playerTopShowBack,
            onReset = { editor.commit { it.copy(playerTopShowBack = Defaults.playerTopShowBack) } },
        )
        LookSwitch(
            title = "Song properties",
            supporting = "Overflow button with details and tags",
            checked = look.playerTopShowSongProperties,
            onCheckedChange = { on -> editor.commit { it.copy(playerTopShowSongProperties = on) } },
            modified = look.playerTopShowSongProperties != Defaults.playerTopShowSongProperties,
            onReset = { editor.commit { it.copy(playerTopShowSongProperties = Defaults.playerTopShowSongProperties) } },
        )
        LookReveal(look.playerTopShowSongProperties) {
            LookChoice(
                title = "Song options button",
                options = PlayerOverflowPosition.entries,
                selected = style.overflowPosition,
                label = {
                    when (it) {
                        PlayerOverflowPosition.TOP_BAR -> "Top bar"
                        PlayerOverflowPosition.TRACK_INFO -> "By title"
                        PlayerOverflowPosition.BOTTOM -> "Bottom"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(overflowPosition = position)) }
                },
                modified = style.overflowPosition != Defaults.playerStyle.overflowPosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(overflowPosition = Defaults.playerStyle.overflowPosition))
                    }
                },
            )
        }
    }
    LookPlacedActions(
        title = "In the top bar",
        actions = look.actionsAt(PlayerActionPosition.TOP_BAR),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

@Composable
private fun BottomSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookSwitch(
            title = "Output device",
            supporting = "Where audio plays",
            checked = style.showOutputDevice,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = on)) } },
            modified = style.showOutputDevice != Defaults.playerStyle.showOutputDevice,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = Defaults.playerStyle.showOutputDevice)) }
            },
        )
        LookReveal(style.showOutputDevice) {
            LookSwitch(
                title = "Only with other devices",
                supporting = "Show it only when another Inami device is nearby or playing here",
                checked = style.outputDeviceOnlyWithDevices,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDeviceOnlyWithDevices = on)) }
                },
                modified = style.outputDeviceOnlyWithDevices != Defaults.playerStyle.outputDeviceOnlyWithDevices,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(
                                outputDeviceOnlyWithDevices = Defaults.playerStyle.outputDeviceOnlyWithDevices,
                            ),
                        )
                    }
                },
            )
            LookChoice(
                title = "Output device position",
                options = OutputDevicePosition.entries,
                selected = style.outputDevicePosition,
                label = {
                    when (it) {
                        OutputDevicePosition.TOP_BAR -> "Top bar"
                        OutputDevicePosition.CENTER_TOP_BAR -> "Centre top bar"
                        OutputDevicePosition.TRACK_INFO -> "By title"
                        OutputDevicePosition.UNDER_PROGRESS -> "Under progress"
                        OutputDevicePosition.BOTTOM -> "Bottom centre"
                        OutputDevicePosition.BOTTOM_LEFT -> "Bottom left"
                        OutputDevicePosition.BOTTOM_RIGHT -> "Bottom right"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDevicePosition = position)) }
                },
                modified = style.outputDevicePosition != Defaults.playerStyle.outputDevicePosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(outputDevicePosition = Defaults.playerStyle.outputDevicePosition))
                    }
                },
            )
            LookChoice(
                title = "Output device look",
                options = OutputDeviceLook.entries,
                selected = style.outputDeviceLook,
                label = {
                    when (it) {
                        OutputDeviceLook.MATCH_BUTTONS -> "Auto"
                        OutputDeviceLook.ICON -> "Icon"
                        OutputDeviceLook.CHIP -> "Chip"
                        OutputDeviceLook.GLASS -> "Glass"
                        OutputDeviceLook.TEXT -> "Text"
                    }
                },
                onSelect = { deviceLook ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDeviceLook = deviceLook)) }
                },
                supporting = when (style.outputDeviceLook) {
                    OutputDeviceLook.MATCH_BUTTONS -> "Follows the layout: a chip on Material, the device name on Poster, a button on Desktop"
                    OutputDeviceLook.ICON -> "Just the button, no device name"
                    OutputDeviceLook.CHIP -> "A coloured tag with the device name; opens your other devices too"
                    OutputDeviceLook.GLASS -> "A frosted glass pill with the device name"
                    OutputDeviceLook.TEXT -> "The device name with a small glyph"
                },
                modified = style.outputDeviceLook != Defaults.playerStyle.outputDeviceLook,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(outputDeviceLook = Defaults.playerStyle.outputDeviceLook))
                    }
                },
            )
        }
    }
    if (style.controlStyle == PlayerControlStyle.PLAIN) {
        LookGroup {
            LookSwitch(
                title = "Separate bottom buttons",
                supporting = "Instead of one shared pill",
                checked = style.separatedBottomActions,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(separatedBottomActions = on)) }
                },
                modified = style.separatedBottomActions != Defaults.playerStyle.separatedBottomActions,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(separatedBottomActions = Defaults.playerStyle.separatedBottomActions),
                        )
                    }
                },
            )
        }
    }
    LookPlacedActions(
        title = "In the bottom row",
        actions = look.actionsAt(PlayerActionPosition.BOTTOM),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}


private enum class PlayerHeaderTopStyle { ACTIONS, COLLAPSIBLE }

internal const val MaxPlayRadiusDp = 36

@Composable
private fun ActionsSection(editor: LookEditor) {
    ActionsBoard(editor)
    LookNote("Ambience lives in its own settings page, so it is not placed here.")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsBoard(editor: LookEditor) {
    val look = editor.look
    val haptic = LocalHapticController.current
    // Read only from drag handlers, so plain maps: writing them during layout must not invalidate composition.
    val slotBounds = remember { mutableMapOf<PlayerActionPosition, Rect>() }
    val chipBounds = remember { mutableMapOf<PlayerCustomAction, Rect>() }
    var dragged by remember { mutableStateOf<PlayerCustomAction?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var hovered by remember { mutableStateOf<PlayerActionPosition?>(null) }
    var menuFor by remember { mutableStateOf<PlayerCustomAction?>(null) }

    fun slotActions(slot: PlayerActionPosition): List<PlayerCustomAction> = look.playerActionOrder.filter { action ->
        action != PlayerCustomAction.AMBIENCE && look.effectivePositionOf(action).boardSlot() == slot
    }

    fun endDrag() {
        dragged = null
        dragOffset = Offset.Zero
        hovered = null
    }

    fun drop() {
        val action = dragged
        val point = action?.let { chipBounds[it]?.center }?.plus(dragOffset)
        val target = point?.let { p -> slotBounds.entries.firstOrNull { it.value.contains(p) }?.key }
        if (action != null && target != null && look.effectivePositionOf(action).boardSlot() != target) {
            editor.commit { it.withPosition(action, target, preferFreeSide = true) }
            haptic.quickClick()
        }
        endDrag()
    }

    val offTray = slotActions(PlayerActionPosition.HIDDEN)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoardSlots.forEach { slot ->
            LookGroupLabel(
                when (slot) {
                    PlayerActionPosition.TOP_BAR -> "Top bar"
                    PlayerActionPosition.TRACK_INFO -> "Beside the title"
                    PlayerActionPosition.TRANSPORT_START -> "Beside play"
                    else -> "Bottom row"
                },
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { slotBounds[slot] = it.boundsInRoot() },
                shape = RoundedCornerShape(20.dp),
                color = if (hovered == slot) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                val actions = slotActions(slot)
                if (actions.isEmpty()) {
                    Text(
                        "Drop an action here",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actions.forEach { action ->
                            ActionChip(
                                action = action,
                                position = look.effectivePositionOf(action),
                                dragging = dragged == action,
                                offset = if (dragged == action) dragOffset else Offset.Zero,
                                onBounds = { if (dragged != action) chipBounds[action] = it },
                                onDragStart = {
                                    dragged = action
                                    dragOffset = Offset.Zero
                                    haptic.sectionOpen()
                                },
                                onDrag = { delta ->
                                    dragOffset += delta
                                    val bounds = chipBounds[action]
                                    if (bounds != null) {
                                        val point = bounds.center.plus(dragOffset)
                                        val slotUnder = slotBounds.entries.firstOrNull { it.value.contains(point) }?.key
                                        if (slotUnder != hovered) {
                                            hovered = slotUnder
                                            if (slotUnder != null) haptic.dockIconMagnetism(0.6f)
                                        }
                                    }
                                },
                                onDragEnd = ::drop,
                                onDragCancel = ::endDrag,
                                onClick = { menuFor = action },
                            )
                        }
                    }
                }
            }
        }
        LookGroupLabel("Off")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { slotBounds[PlayerActionPosition.HIDDEN] = it.boundsInRoot() },
            shape = RoundedCornerShape(20.dp),
            color = if (hovered == PlayerActionPosition.HIDDEN) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ) {
            if (offTray.isEmpty()) {
                Text(
                    "Every action is on the player",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    offTray.forEach { action ->
                        ActionChip(
                            action = action,
                            position = PlayerActionPosition.HIDDEN,
                            dragging = dragged == action,
                            offset = if (dragged == action) dragOffset else Offset.Zero,
                            onBounds = { if (dragged != action) chipBounds[action] = it },
                            onDragStart = {
                                dragged = action
                                dragOffset = Offset.Zero
                            },
                            onDrag = { delta ->
                                dragOffset += delta
                                val bounds = chipBounds[action]
                                if (bounds != null) {
                                    val point = bounds.center.plus(dragOffset)
                                    val slotUnder = slotBounds.entries.firstOrNull { it.value.contains(point) }?.key
                                    if (slotUnder != hovered) {
                                        hovered = slotUnder
                                        if (slotUnder != null) haptic.dockIconMagnetism(0.6f)
                                    }
                                }
                            },
                            onDragEnd = ::drop,
                            onDragCancel = ::endDrag,
                            onClick = { menuFor = action },
                        )
                    }
                }
            }
        }
        Text(
            "Drag a chip to another row, or tap it to pick a place. Play has one free side each way; a third action there moves the other one to the bottom row.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    val health = LocalFeatureHealth.current
    menuFor?.let { action ->
        ActionPlacementMenu(
            action = action,
            look = look,
            expanded = true,
            onDismiss = { menuFor = null },
            onPosition = { position ->
                menuFor = null
                health.toggle(action.feature, position != PlayerActionPosition.HIDDEN) {
                    editor.commit { it.withPosition(action, position) }
                }
            },
            onMove = { direction ->
                menuFor = null
                editor.commit { it.withActionMoved(action, direction) }
            },
            onEnabled = { on ->
                menuFor = null
                health.toggle(action.feature, on) { editor.commit { it.withActionEnabled(action, on) } }
            },
        )
    }
}

@Composable
private fun ActionChip(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
    dragging: Boolean,
    offset: Offset,
    onBounds: (Rect) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationX = offset.x
                translationY = offset.y
                scaleX = if (dragging) 1.06f else 1f
                scaleY = if (dragging) 1.06f else 1f
            }
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .pointerInput(action) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDrag = { change, delta ->
                        change.consume()
                        onDrag(delta)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragCancel() },
                )
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClickLabel = "Change its place", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${action.label()}, ${position.label()}. Double tap to change its place" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(action.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(action.label(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val PlayerCustomAction.feature: FeatureId?
    get() = FeatureId.COMMENTS.takeIf { this == PlayerCustomAction.COMMENTS }

@Composable
private fun ActionPlacementMenu(
    action: PlayerCustomAction,
    look: PlayerLookSnapshot,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPosition: (PlayerActionPosition) -> Unit,
    onMove: (Int) -> Unit,
    onEnabled: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val position = look.effectivePositionOf(action)
    val siblings = look.actionsAt(position)
    val index = look.playerActionOrder.indexOf(action)
    val canReorder = position.supportsOrdering() && siblings.size > 1
    val on = look.isActionOn(action)
    InamiDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        InamiDropdownMenuItem(
            text = if (on) "Hide it" else "Show it",
            leadingIcon = {
                Icon(if (on) Icons.Filled.VisibilityOff else Icons.Filled.Check, contentDescription = null)
            },
            onClick = { haptic.quickClick(); onEnabled(!on) },
        )
        if (canReorder) {
            InamiDropdownMenuItem(
                text = "Move earlier",
                leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) },
                enabled = siblings.indexOf(action) > 0,
                onClick = { haptic.quickClick(); onMove(-1) },
            )
            InamiDropdownMenuItem(
                text = "Move later",
                leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) },
                enabled = siblings.indexOf(action) in 0 until siblings.lastIndex,
                onClick = { haptic.quickClick(); onMove(1) },
            )
        }
        PlayerActionPosition.entries.forEach { option ->
            InamiDropdownMenuItem(
                text = option.label(),
                leadingIcon = {
                    when {
                        option == position -> Icon(Icons.Filled.Check, null)
                        option == PlayerActionPosition.HIDDEN -> Icon(Icons.Filled.VisibilityOff, null)
                        else -> Spacer(Modifier.size(24.dp))
                    }
                },
                onClick = {
                    if (option != position) {
                        haptic.quickClick()
                        onPosition(option)
                    }
                },
            )
        }
    }
}


private fun headerWeightLabel(step: Int): String = when (step) {
    0 -> "Look's own"
    1 -> "Thin"
    2 -> "Extra light"
    3 -> "Light"
    4 -> "Regular"
    5 -> "Medium"
    6 -> "Semibold"
    7 -> "Bold"
    8 -> "Extra bold"
    else -> "Black"
}

private fun PlayerBackdrop.label(): String = when (this) {
    PlayerBackdrop.THEME -> "Theme"
    PlayerBackdrop.MESH -> "Mesh"
    PlayerBackdrop.BLUR -> "Blur"
    PlayerBackdrop.FLUID -> "Fluid"
}

private fun PlayerBackdrop.hint(): String = when (this) {
    PlayerBackdrop.THEME -> "Material You surface"
    PlayerBackdrop.MESH -> "The cover's own colours, continuing below it"
    PlayerBackdrop.BLUR -> "The cover, blurred across the whole page"
    PlayerBackdrop.FLUID -> "Copies of the cover flowing under a deep blur"
}
