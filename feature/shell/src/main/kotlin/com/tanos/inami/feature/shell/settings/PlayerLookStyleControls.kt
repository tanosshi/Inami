package com.tanos.inami.feature.shell.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.MAX_DIM_PERCENT
import com.tanos.inami.model.HEADER_SCALE_RANGE
import com.tanos.inami.model.HEADER_WEIGHT_RANGE
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import kotlin.math.roundToInt

@Composable
internal fun <T> LookChoice(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    supporting: String? = null,
    disabledReason: String? = null,
) {
    LookItem {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = if (disabledReason == null) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InamiConnectedChoiceGroup(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            modifier = Modifier.padding(top = 8.dp),
            disabledReason = { disabledReason },
        )
    }
}

@Composable
internal fun LookNote(text: String) {
    LookItem {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun LookPercentSlider(
    title: String,
    value: Int,
    range: IntRange,
    onDraft: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    steps: Int = 0,
) {
    // The draft outlives the drag until the stored value catches up, so the thumb never jumps back.
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value) { dragging = null }
    val shown = dragging?.roundToInt() ?: value
    val ticks = rememberSliderDetentHaptics(
        range.first.toFloat()..range.last.toFloat(),
        detents = if (steps > 0) steps + 1 else 20,
    )
    LookItem {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                "$shown%",
                style = MaterialTheme.typography.labelLarge.tabularFigures(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = dragging ?: value.toFloat(),
            onValueChange = {
                ticks(it)
                dragging = it
                onDraft(it.roundToInt())
            },
            onValueChangeFinished = {
                dragging?.let { onCommit(it.roundToInt()) }
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = steps,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
internal fun ColumnScope.LookReveal(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { content() }
    }
}

@Composable
internal fun StyleSectionControls(
    style: PlayerStyle,
    onStyleDraft: (PlayerStyle) -> Unit,
    onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit,
) {
    val modernEffects = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    LookGroup {
        LookChoice(
            title = "Layout",
            options = PlayerControlStyle.entries,
            selected = style.controlStyle,
            label = { it.label() },
            onSelect = { controls -> onStyleChange { it.copy(controlStyle = controls) } },
            supporting = style.controlStyle.hint(modernEffects),
        )
        LookReveal(style.controlStyle != PlayerControlStyle.MATERIAL || style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
            LookNote("In landscape the player uses the Material layout with a card cover.")
        }
    }
    LookGroup {
        LookChoice(
            title = "Background",
            options = PlayerBackdrop.entries,
            selected = style.backdrop,
            label = { it.label() },
            onSelect = { backdrop -> onStyleChange { it.copy(backdrop = backdrop) } },
            supporting = style.backdrop.hint(),
        )
        LookChoice(
            title = "Cover",
            options = PlayerCoverStyle.entries,
            selected = style.coverStyle,
            label = { if (it == PlayerCoverStyle.CARD) "Card" else "Edge to edge" },
            onSelect = { cover -> onStyleChange { it.copy(coverStyle = cover) } },
        )
        LookReveal(style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
            LookPercentSlider(
                title = "Cover fade",
                value = style.coverFadePercent,
                range = 10..80,
                onDraft = { onStyleDraft(style.copy(coverFadePercent = it)) },
                onCommit = { value -> onStyleChange { it.copy(coverFadePercent = value) } },
            )
        }
        LookReveal(style.backdrop == PlayerBackdrop.FLUID) {
            LookSwitch(
                "Flowing motion",
                if (modernEffects) "Keeps the background moving while music plays" else "Needs Android 12",
                style.animatedBackdrop && modernEffects,
                enabled = modernEffects,
            ) { enabled -> onStyleChange { it.copy(animatedBackdrop = enabled) } }
        }
        LookReveal(style.backdrop == PlayerBackdrop.BLUR || style.backdrop == PlayerBackdrop.FLUID) {
            LookPercentSlider(
                title = "Blur",
                value = style.blurPercent,
                range = 0..100,
                steps = 9,
                onDraft = { onStyleDraft(style.copy(blurPercent = it)) },
                onCommit = { value -> onStyleChange { it.copy(blurPercent = value) } },
            )
        }
        LookReveal(style.backdrop != PlayerBackdrop.THEME) {
            LookPercentSlider(
                title = "Dim",
                value = style.dimPercent,
                range = 0..MAX_DIM_PERCENT,
                onDraft = { onStyleDraft(style.copy(dimPercent = it)) },
                onCommit = { value -> onStyleChange { it.copy(dimPercent = value) } },
            )
        }
    }
}

@Composable
internal fun HeaderControls(
    style: PlayerStyle,
    onStyleDraft: (PlayerStyle) -> Unit,
    onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit,
) {
    LookChips(
        title = "Title",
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
        onSelect = { header -> onStyleChange { it.copy(header = header) } },
        supporting = if (style.header == PlayerHeaderStyle.NAME_ONLY) "Just the album, or the artist when there is none" else null,
    )
    if (style.header != PlayerHeaderStyle.NONE) {
        LookPercentSlider(
            title = "Header size",
            value = style.headerScalePercent,
            range = HEADER_SCALE_RANGE,
            onDraft = { onStyleDraft(style.copy(headerScalePercent = it)) },
            onCommit = { value -> onStyleChange { it.copy(headerScalePercent = value) } },
        )
        LookStepSlider(
            title = "Header weight",
            value = style.headerWeight,
            range = HEADER_WEIGHT_RANGE,
            valueLabel = ::headerWeightLabel,
            onDraft = { onStyleDraft(style.copy(headerWeight = it)) },
            onCommit = { value -> onStyleChange { it.copy(headerWeight = value) } },
        )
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

@Composable
internal fun OverflowPlacementControls(style: PlayerStyle, onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit) {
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
        onSelect = { position -> onStyleChange { it.copy(overflowPosition = position) } },
    )
}

@Composable
internal fun TitleControls(style: PlayerStyle, onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit) {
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
        onSelect = { size -> onStyleChange { it.copy(titleSize = size) } },
    )
    LookSwitch("Scroll long titles", "One line that glides instead of wrapping", style.marqueeTitle) { enabled ->
        onStyleChange { it.copy(marqueeTitle = enabled) }
    }
}

@Composable
internal fun ProgressExtrasControls(style: PlayerStyle, onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit) {
    LookSwitch("Show time remaining", "Counts down instead of showing the length", style.remainingTime) { enabled ->
        onStyleChange { it.copy(remainingTime = enabled) }
    }
    LookSwitch(
        "Seek bar micro-transitions",
        "Time digits roll, and the bar thickens while you drag it",
        style.microTransitions,
    ) { enabled ->
        onStyleChange { it.copy(microTransitions = enabled) }
    }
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
        onSelect = { badge -> onStyleChange { it.copy(qualityBadge = badge) } },
        supporting = when (style.qualityBadge) {
            QualityBadgeStyle.HIDDEN -> null
            QualityBadgeStyle.LOSSLESS -> "Only appears for lossless and hi-res sources"
            QualityBadgeStyle.DETAILED -> "Codec, bit depth and sample rate for every song"
        },
    )
    if (style.qualityBadge != QualityBadgeStyle.HIDDEN) {
        LookChoice(
            title = "Quality tag position",
            options = QualityBadgePosition.entries,
            selected = style.qualityBadgePosition,
            label = {
                when (it) {
                    QualityBadgePosition.UNDER_PROGRESS -> "Progress"
                    QualityBadgePosition.TRACK_INFO -> "Title"
                    QualityBadgePosition.BOTTOM -> "Bottom"
                }
            },
            onSelect = { position -> onStyleChange { it.copy(qualityBadgePosition = position) } },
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
            onSelect = { look -> onStyleChange { it.copy(qualityBadgeLook = look) } },
            supporting = when (style.qualityBadgeLook) {
                QualityBadgeLook.MATCH_BUTTONS -> "Follows the player layout"
                QualityBadgeLook.CHIP -> "A tonal tag"
                QualityBadgeLook.GLASS -> "A frosted glass pill"
                QualityBadgeLook.TEXT -> "Bare text with a headphone glyph"
            },
        )
    }
}

@Composable
internal fun OutputDeviceControls(style: PlayerStyle, onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit) {
    LookSwitch(
        "Only with other devices",
        "Show it only when another Inami device is nearby or playing here",
        style.outputDeviceOnlyWithDevices,
    ) { enabled -> onStyleChange { it.copy(outputDeviceOnlyWithDevices = enabled) } }
    LookChips(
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
        onSelect = { position -> onStyleChange { it.copy(outputDevicePosition = position) } },
    )
    LookChips(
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
        onSelect = { look -> onStyleChange { it.copy(outputDeviceLook = look) } },
        supporting = when (style.outputDeviceLook) {
            OutputDeviceLook.MATCH_BUTTONS -> "Follows the layout: a chip on Material, the device name on Poster, a button on Desktop"
            OutputDeviceLook.ICON -> "Just the button, no device name"
            OutputDeviceLook.CHIP -> "A coloured tag with the device name; opens your other devices too"
            OutputDeviceLook.GLASS -> "A frosted glass pill with the device name"
            OutputDeviceLook.TEXT -> "The device name with a small glyph"
        },
    )
}

@Composable
internal fun TransportStyleControls(style: PlayerStyle, onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit) {
    LookChoice(
        title = "Play button",
        options = PlayButtonStyle.entries,
        selected = style.playButtonStyle,
        label = {
            when (it) {
                PlayButtonStyle.SHAPE -> "Shape"
                PlayButtonStyle.PILL -> "Pill"
                PlayButtonStyle.CIRCLE -> "Circle"
                PlayButtonStyle.GLYPH -> "Icon"
            }
        },
        onSelect = { play -> onStyleChange { it.copy(playButtonStyle = play) } },
    )
    LookChoice(
        title = "Skip buttons",
        options = TransportIconStyle.entries,
        selected = style.transportIcons,
        label = { if (it == TransportIconStyle.SKIP) "Skip" else "Seek arrows" },
        onSelect = { icons -> onStyleChange { it.copy(transportIcons = icons) } },
    )
    LookSwitch("Volume slider", "Media volume under the controls", style.showVolumeSlider) { enabled ->
        onStyleChange { it.copy(showVolumeSlider = enabled) }
    }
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

private fun PlayerControlStyle.label(): String = when (this) {
    PlayerControlStyle.MATERIAL -> "Material"
    PlayerControlStyle.GLASS -> "Poster"
    PlayerControlStyle.PLAIN -> "Desktop"
}

private fun PlayerControlStyle.hint(glassCapable: Boolean): String = when (this) {
    PlayerControlStyle.MATERIAL -> "Card layout with tonal buttons that morph when pressed"
    PlayerControlStyle.GLASS ->
        if (glassCapable) {
            "Big poster cover with liquid-glass buttons"
        } else {
            "Big poster cover; liquid glass needs Android 12, so the buttons are tinted here"
        }
    PlayerControlStyle.PLAIN -> "Desktop-class layout with bare glyphs and a volume bar"
}
