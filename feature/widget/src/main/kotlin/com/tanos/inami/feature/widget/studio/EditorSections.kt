package com.tanos.inami.feature.widget.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.AlignHorizontalLeft
import androidx.compose.material.icons.rounded.AlignHorizontalRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.widget.model.ArtShape
import com.tanos.inami.feature.widget.model.ArtSide
import com.tanos.inami.feature.widget.model.ControlsAlignment
import com.tanos.inami.feature.widget.model.ControlsPosition
import com.tanos.inami.feature.widget.model.ButtonEmphasis
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.ColorSource
import com.tanos.inami.feature.widget.model.ContainerTone
import com.tanos.inami.feature.widget.model.PaletteMode
import com.tanos.inami.feature.widget.model.ProgressStyle
import com.tanos.inami.feature.widget.model.SpinSpeed
import com.tanos.inami.feature.widget.model.TapAction
import com.tanos.inami.feature.widget.model.ThemeChoice
import com.tanos.inami.feature.widget.model.WidgetBackground
import com.tanos.inami.feature.widget.model.WidgetElement
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetFont
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetStyle

internal enum class EditorTab(val label: String) {
    LAYOUT("Layout"),
    COLORS("Colors"),
    SHAPE("Shape"),
    TEXT("Text"),
    PARTS("Parts"),
    MOTION("Motion"),
    ACTIONS("Actions"),
}

internal typealias StyleEdit = ((WidgetStyle) -> WidgetStyle) -> Unit

@Composable
internal fun EditorTabContent(tab: EditorTab, style: WidgetStyle, onEdit: StyleEdit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        when (tab) {
            EditorTab.LAYOUT -> LayoutSection(style, onEdit)
            EditorTab.COLORS -> ColorsSection(style, onEdit)
            EditorTab.SHAPE -> ShapeSection(style, onEdit)
            EditorTab.TEXT -> TextSection(style, onEdit)
            EditorTab.PARTS -> PartsSection(style, onEdit)
            EditorTab.MOTION -> MotionSection(style, onEdit)
            EditorTab.ACTIONS -> ActionsSection(style, onEdit)
        }
    }
}

@Composable
private fun ArrangementSection(style: WidgetStyle, onEdit: StyleEdit) {
    val layout = style.layout
    val positions = layout.controlPositions
    val aligns = ControlsPosition.entries.any(layout::alignsControls)
    if (positions.isEmpty() && !aligns && !layout.flipsArt) return
    StudioHeader("Arrangement")
    if (positions.isNotEmpty()) {
        ChoiceLabel("Controls, next to the title")
        InamiConnectedChoiceGroup(
            options = positions,
            selected = style.controls(),
            onSelect = { position -> onEdit { it.copy(controlsPosition = position) } },
            label = { it.label },
            icon = { it.icon() },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (layout.family == WidgetFamily.WIDE && style.controls() != ControlsPosition.BESIDE) {
            Text(
                "A one-row widget keeps the controls beside the song until you make it taller.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
    }
    if (aligns) {
        ChoiceLabel("Control alignment")
        InamiConnectedChoiceGroup(
            options = ControlsAlignment.entries,
            selected = style.alignment(),
            onSelect = { alignment -> onEdit { it.copy(controlsAlignment = alignment) } },
            label = { it.label },
            icon = { it.icon() },
            modifier = Modifier.padding(horizontal = 16.dp),
            disabledReason = { if (layout.alignsControls(style.controls())) null else "Move the controls below or above the title first" },
        )
    }
    if (layout.flipsArt) {
        ChoiceLabel("Album art side")
        InamiConnectedChoiceGroup(
            options = ArtSide.entries,
            selected = style.art(),
            onSelect = { side -> onEdit { it.copy(artSide = side) } },
            label = { it.label },
            icon = { if (it == ArtSide.START) Icons.Rounded.AlignHorizontalLeft else Icons.Rounded.AlignHorizontalRight },
            modifier = Modifier.padding(horizontal = 16.dp),
            disabledReason = { if (style.shows(WidgetElement.ARTWORK)) null else "Album art is hidden in Parts" },
        )
    }
    Spacer(Modifier.height(8.dp))
}

private fun ControlsPosition.icon(): ImageVector = when (this) {
    ControlsPosition.BESIDE -> Icons.Rounded.ViewColumn
    ControlsPosition.BOTTOM -> Icons.Rounded.VerticalAlignBottom
    ControlsPosition.TOP -> Icons.Rounded.VerticalAlignTop
}

private fun ControlsAlignment.icon(): ImageVector = when (this) {
    ControlsAlignment.START -> Icons.AutoMirrored.Rounded.FormatAlignLeft
    ControlsAlignment.CENTER -> Icons.Rounded.FormatAlignCenter
    ControlsAlignment.END -> Icons.AutoMirrored.Rounded.FormatAlignRight
    ControlsAlignment.SPREAD -> Icons.Rounded.FormatAlignJustify
}

@Composable
private fun LayoutSection(style: WidgetStyle, onEdit: StyleEdit) {
    val haptic = LocalHapticController.current
    ArrangementSection(style, onEdit)
    WidgetFamily.entries.forEach { family ->
        val layouts = WidgetLayout.entries.filter { it.family == family }
        StudioHeader("${family.label} · ${family.cellsWide}×${family.cellsHigh}")
        StudioGroup {
            layouts.forEachIndexed { index, layout ->
                val selected = layout == style.layout
                SegmentedListItem(
                    index = index,
                    count = layouts.size,
                    onClick = { if (!selected) { haptic.quickClick(); onEdit { it.copy(layout = layout) } } },
                    containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(layout.title, style = MaterialTheme.typography.bodyLarge)
                        Text(layout.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ColorsSection(style: WidgetStyle, onEdit: StyleEdit) {
    val colors = style.colors
    ChoiceLabel("Color source")
    ChoiceChips(ColorSource.entries, colors.source, { it.label }, { source -> onEdit { it.copy(colors = it.colors.copy(source = source)) } })
    Text(
        colors.source.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
    if (colors.source == ColorSource.CUSTOM || colors.source == ColorSource.MONOCHROME) {
        StudioGroup {
            StudioColorRow(0, 1, "Seed color", colors.seed, { picked -> picked?.let { seed -> onEdit { it.copy(colors = it.colors.copy(seed = seed)) } } }, allowAuto = false)
        }
    }
    if (colors.source != ColorSource.SYSTEM && colors.source != ColorSource.MONOCHROME) {
        ChoiceLabel("Palette style")
        ChoiceChips(PaletteMode.entries, colors.palette, { it.label }, { mode -> onEdit { it.copy(colors = it.colors.copy(palette = mode)) } })
    }
    ChoiceLabel("Theme")
    InamiConnectedChoiceGroup(
        options = ThemeChoice.entries,
        selected = colors.theme,
        onSelect = { theme -> onEdit { it.copy(colors = it.colors.copy(theme = theme)) } },
        label = { it.label },
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    ChoiceLabel("Surface tone")
    ChoiceChips(ContainerTone.entries, colors.container, { it.label }, { tone -> onEdit { it.copy(colors = it.colors.copy(container = tone)) } })
    ChoiceLabel("Background")
    ChoiceChips(WidgetBackground.entries, style.background, { it.label }, { background -> onEdit { it.copy(background = background) } })
    Spacer(Modifier.height(12.dp))
    val artBackground = style.background in setOf(WidgetBackground.ARTWORK, WidgetBackground.ARTWORK_BLUR, WidgetBackground.TINTED_ARTWORK)
    StudioGroup {
        StudioSliderRow(0, if (artBackground) 2 else 1, "Opacity", style.backgroundOpacity, 0..100, { "$it%" }, { value -> onEdit { it.copy(backgroundOpacity = value) } },
            enabled = style.background != WidgetBackground.TRANSPARENT)
        if (artBackground) {
            StudioSliderRow(1, 2, "Art dimming", style.artworkDim, 0..95, { "$it%" }, { value -> onEdit { it.copy(artworkDim = value) } })
        }
    }
    StudioHeader("Fine-tune colors")
    StudioGroup {
        StudioColorRow(0, 4, "Background", colors.backgroundOverride, { picked -> onEdit { it.copy(colors = it.colors.copy(backgroundOverride = picked)) } })
        StudioColorRow(1, 4, "Text", colors.textOverride, { picked -> onEdit { it.copy(colors = it.colors.copy(textOverride = picked)) } })
        StudioColorRow(2, 4, "Accent", colors.accentOverride, { picked -> onEdit { it.copy(colors = it.colors.copy(accentOverride = picked)) } })
        StudioColorRow(3, 4, "Buttons", colors.buttonOverride, { picked -> onEdit { it.copy(colors = it.colors.copy(buttonOverride = picked)) } })
    }
}

private val ArtLayouts = setOf(
    WidgetLayout.EXPRESSIVE, WidgetLayout.NOW_PLAYING, WidgetLayout.GLASS, WidgetLayout.LYRICS, WidgetLayout.DISC, WidgetLayout.CARD,
    WidgetLayout.STRIP, WidgetLayout.COMPACT, WidgetLayout.BUBBLE, WidgetLayout.SPLIT, WidgetLayout.PILL, WidgetLayout.QUEUE,
)

@Composable
private fun ShapeSection(style: WidgetStyle, onEdit: StyleEdit) {
    StudioHeader("Container")
    StudioGroup {
        StudioSliderRow(0, 2, "Corner radius", style.cornerRadiusDp, 0..48, { "$it dp" }, { value -> onEdit { it.copy(cornerRadiusDp = value) } })
        StudioSliderRow(1, 2, "Padding", style.paddingDp, 4..28, { "$it dp" }, { value -> onEdit { it.copy(paddingDp = value) } })
    }
    if (style.layout in ArtLayouts) {
        StudioHeader("Album art")
        ShapeGrid(ArtShape.entries, style.artShape, { artShapeOf(it) }, { it.label }, { shape -> onEdit { it.copy(artShape = shape) } })
    }
    if (style.artShape == ArtShape.ROUNDED || style.layout == WidgetLayout.TILT) {
        Spacer(Modifier.height(10.dp))
        StudioGroup {
            StudioSliderRow(0, 1, "Art corners", style.artCornerDp, 0..48, { "$it dp" }, { value -> onEdit { it.copy(artCornerDp = value) } })
        }
    }
    StudioHeader("Buttons")
    ShapeGrid(ButtonShape.entries, style.buttonShape, { buttonShapeOf(it) }, { it.label }, { shape -> onEdit { it.copy(buttonShape = shape) } })
    ChoiceLabel("Emphasis")
    InamiConnectedChoiceGroup(
        options = ButtonEmphasis.entries,
        selected = style.buttonEmphasis,
        onSelect = { emphasis -> onEdit { it.copy(buttonEmphasis = emphasis) } },
        label = { it.label },
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun TextSection(style: WidgetStyle, onEdit: StyleEdit) {
    ChoiceLabel("Font")
    ChoiceChips(WidgetFont.entries, style.font, { it.label }, { font -> onEdit { it.copy(font = font) } }, fontFor = { it.composeFamily() })
    StudioHeader("Size")
    StudioGroup {
        StudioSliderRow(0, 3, "Title", style.titleSizeSp, 10..40, { "$it sp" }, { value -> onEdit { it.copy(titleSizeSp = value) } })
        StudioSliderRow(1, 3, "Details", style.bodySizeSp, 9..24, { "$it sp" }, { value -> onEdit { it.copy(bodySizeSp = value) } })
        StudioSliderRow(2, 3, "Title lines", style.titleMaxLines, 1..4, { "$it" }, { value -> onEdit { it.copy(titleMaxLines = value) } })
    }
    StudioHeader("Style")
    StudioGroup {
        StudioSwitchRow(0, 2, "Bold title", null, style.boldTitle, { value -> onEdit { it.copy(boldTitle = value) } })
        StudioSwitchRow(1, 2, "Center text", "Where the layout allows it", style.centerText, { value -> onEdit { it.copy(centerText = value) } })
    }
    if (WidgetElement.LABEL in style.layout.elements) {
        StudioHeader("Label")
        OutlinedTextField(
            value = style.label,
            onValueChange = { value -> onEdit { it.copy(label = value.take(24)) } },
            singleLine = true,
            label = { Text("Shown above the title") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun PartsSection(style: WidgetStyle, onEdit: StyleEdit) {
    val elements = style.layout.elements.toList().sortedBy { it.ordinal }
    if (elements.isEmpty()) {
        EmptyNote("${style.layout.title} keeps a fixed set of parts. Pick another layout for more choices.", Modifier.padding(top = 16.dp))
    } else {
        StudioHeader("Show")
        StudioGroup {
            elements.forEachIndexed { index, element ->
                StudioSwitchRow(index, elements.size, element.label, null, element !in style.hidden, { visible ->
                    onEdit { it.copy(hidden = if (visible) it.hidden - element else it.hidden + element) }
                })
            }
        }
    }
    if (WidgetElement.PROGRESS in style.layout.elements) {
        ChoiceLabel("Progress style")
        ChoiceChips(ProgressStyle.entries, style.progressStyle, { it.label }, { progress -> onEdit { it.copy(progressStyle = progress) } })
    }
}

@Composable
private fun MotionSection(style: WidgetStyle, onEdit: StyleEdit) {
    if (!style.layout.motion) {
        EmptyNote(
            "${style.layout.title} has no cover big enough to spin. Art Disc, Vinyl, Expressive and Play Pill can.",
            Modifier.padding(top = 16.dp),
        )
        return
    }
    StudioHeader("Spinning cover")
    StudioGroup {
        StudioSwitchRow(
            0, 1, "Spin while playing",
            "Runs on the launcher itself, so it costs no battery from Inami. Stops when music pauses.",
            style.spin, { value -> onEdit { it.copy(spin = value) } },
        )
    }
    ChoiceLabel("Speed")
    InamiConnectedChoiceGroup(
        options = SpinSpeed.entries,
        selected = style.spinSpeed,
        onSelect = { speed -> onEdit { it.copy(spinSpeed = speed) } },
        label = { it.label },
        modifier = Modifier.padding(horizontal = 16.dp),
        disabledReason = { if (style.spin) null else "Turn on spinning first" },
    )
}

@Composable
private fun ActionsSection(style: WidgetStyle, onEdit: StyleEdit) {
    ChoiceLabel("Tapping the widget")
    ChoiceChips(TapAction.entries, style.tapAction, { it.label }, { action -> onEdit { it.copy(tapAction = action) } })
    ChoiceLabel("Tapping the cover")
    ChoiceChips(TapAction.entries, style.artTapAction, { it.label }, { action -> onEdit { it.copy(artTapAction = action) } })
    StudioHeader("Tricks")
    StudioGroup {
        StudioSwitchRow(
            0, 1, "Quick toggles",
            "Tap the app badge to switch between album and wallpaper colors, and the output icon to switch solid and ambient backgrounds.",
            style.quickToggles, { value -> onEdit { it.copy(quickToggles = value) } },
        )
    }
}
