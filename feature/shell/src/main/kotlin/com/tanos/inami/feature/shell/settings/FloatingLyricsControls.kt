package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalCustomFont
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.FLOATING_LYRICS_MIDDLE
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSide
import kotlin.math.roundToInt

private enum class DockRow(val label: String, val permille: Int) {
    TOP("Top", FloatingLyricsLayout().verticalPermille),
    MIDDLE("Middle", FLOATING_LYRICS_MIDDLE),
    BOTTOM("Bottom", 1000 - FloatingLyricsLayout().verticalPermille),
}

/** Nine exact resting places, so centring never depends on a steady finger. */
@Composable
internal fun DockGrid(layout: FloatingLyricsLayout, onSelect: (FloatingLyricsSide, Int) -> Unit) {
    val haptic = LocalHapticController.current
    LookItem {
        Text(stringResource(R.string.settings_snap_to), style = MaterialTheme.typography.titleSmall)
        Text(
            layout.placeLabel(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DockRow.entries.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FloatingLyricsSide.entries.forEach { side ->
                        DockCell(
                            label = "${row.label} ${side.label().lowercase()}",
                            selected = layout.side == side && layout.verticalPermille == row.permille,
                            alignment = cellAlignment(row, side),
                            onClick = {
                                haptic.quickClick()
                                onSelect(side, row.permille)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockCell(
    label: String,
    selected: Boolean,
    alignment: Alignment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val corner by animateDpAsState(if (selected) 24.dp else 8.dp, motion.fastSpatial(), label = "dockCellCorner")
    val fill by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "dockCellFill",
    )
    val bar by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "dockCellBar",
    )
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(corner))
            .background(fill)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = alignment,
    ) {
        Box(Modifier.size(width = 28.dp, height = 6.dp).clip(CircleShape).background(bar))
    }
}

private fun cellAlignment(row: DockRow, side: FloatingLyricsSide): Alignment = when (row) {
    DockRow.TOP -> when (side) {
        FloatingLyricsSide.LEFT -> Alignment.TopStart
        FloatingLyricsSide.CENTER -> Alignment.TopCenter
        FloatingLyricsSide.RIGHT -> Alignment.TopEnd
    }
    DockRow.MIDDLE -> when (side) {
        FloatingLyricsSide.LEFT -> Alignment.CenterStart
        FloatingLyricsSide.CENTER -> Alignment.Center
        FloatingLyricsSide.RIGHT -> Alignment.CenterEnd
    }
    DockRow.BOTTOM -> when (side) {
        FloatingLyricsSide.LEFT -> Alignment.BottomStart
        FloatingLyricsSide.CENTER -> Alignment.BottomCenter
        FloatingLyricsSide.RIGHT -> Alignment.BottomEnd
    }
}

internal fun FloatingLyricsSide.label(): String = when (this) {
    FloatingLyricsSide.LEFT -> "Left"
    FloatingLyricsSide.CENTER -> "Center"
    FloatingLyricsSide.RIGHT -> "Right"
}

internal fun heightLabel(permille: Int): String = when {
    permille == FLOATING_LYRICS_MIDDLE -> "Middle"
    permille < FLOATING_LYRICS_MIDDLE -> "${(permille / 10f).roundToInt()}% from top"
    else -> "${((1000 - permille) / 10f).roundToInt()}% from bottom"
}

internal fun FloatingLyricsLayout.placeLabel(): String = "${side.label()}, ${heightLabel(verticalPermille).lowercase()}"

@Composable
internal fun LookFontRow(selected: AppFont, onSelect: (AppFont) -> Unit) {
    val haptic = LocalHapticController.current
    var expanded by remember { mutableStateOf(false) }
    val customAvailable = LocalCustomFont.current != null
    val options = remember(customAvailable) {
        AppFont.entries.filterNot { it == AppFont.DEFAULT_SANS || it == AppFont.CUSTOM && !customAvailable }
    }
    LookItem(
        interaction = Modifier.clickable(role = Role.DropdownList) {
            haptic.quickClick()
            expanded = true
        },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_font), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        // The menu explains what Automatic means; the closed row only names the typeface in use.
                        appFontDisplayName(if (selected == AppFont.AUTO) AppFont.GOOGLE_SANS_FLEX else selected),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = appFontFamily(selected)),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                InamiDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { font ->
                        InamiDropdownMenuItem(
                            text = {
                                Text(
                                    appFontDisplayName(font),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = appFontFamily(font)),
                                )
                            },
                            selected = font == selected,
                            onClick = {
                                haptic.quickClick()
                                expanded = false
                                if (font != selected) onSelect(font)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Automatic, ready-made colours, and any other colour through three sliders. The swatches show exactly what is drawn. */
@Composable
internal fun ColumnScope.LookColorChoice(
    title: String,
    automaticHint: String,
    selected: Long?,
    onDraft: (Long) -> Unit,
    onCommit: (Long?) -> Unit,
    disabledReason: String? = null,
    disabledFix: LookFix? = null,
) {
    var mixing by rememberSaveable(title) { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val enabled = disabledReason == null
    LookItem {
        RowTitle(title, modified = false, onReset = null, enabled = enabled)
        Text(
            disabledReason ?: if (selected == null) automaticHint else hexLabel(selected),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!enabled) {
            if (disabledFix != null) {
                FilledTonalButton(onClick = disabledFix.onClick, modifier = Modifier.padding(top = 8.dp)) {
                    Text(disabledFix.label)
                }
            }
            return@LookItem
        }
        FlowRow(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ColorSwatch(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                selected = selected == null,
                label = stringResource(R.string.shell_automatic),
                icon = Icons.Filled.AutoAwesome,
                onClick = { onCommit(null) },
            )
            LyricsSwatches.forEach { swatch ->
                ColorSwatch(
                    color = Color(swatch),
                    selected = swatch == selected,
                    label = hexLabel(swatch),
                    onClick = { onCommit(swatch) },
                )
            }
            val mixed = selected?.takeIf { it !in LyricsSwatches }
            ColorSwatch(
                color = mixed?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                selected = mixed != null,
                label = stringResource(R.string.settings_mix_your_own_colour),
                icon = Icons.Filled.Tune,
                selectable = false,
                onClick = {
                    haptic.quickClick()
                    mixing = !mixing
                },
            )
        }
    }
    LookReveal(enabled && mixing) { ColorMixer(selected, onDraft, onCommit) }
}

@Composable
private fun ColorMixer(selected: Long?, onDraft: (Long) -> Unit, onCommit: (Long?) -> Unit) {
    var mix by remember { mutableStateOf(hsvOf(selected ?: DEFAULT_MIX)) }
    // Grey has no hue and black no saturation; only a colour chosen elsewhere may replace the sliders' own values.
    LaunchedEffect(selected) { if (selected != null && selected != mix.toArgbLong()) mix = hsvOf(selected) }

    fun draft(next: Hsv) {
        mix = next
        onDraft(next.toArgbLong())
    }

    fun commit(next: Hsv) {
        mix = next
        onCommit(next.toArgbLong())
    }
    LookSlider(stringResource(R.string.settings_hue), mix.hue, 0..359, { "$it°" }, { draft(mix.copy(hue = it)) }, { commit(mix.copy(hue = it)) })
    LookPercentSlider(stringResource(R.string.settings_saturation), mix.saturation, 0..100, { draft(mix.copy(saturation = it)) }, { commit(mix.copy(saturation = it)) })
    LookPercentSlider(stringResource(R.string.settings_brightness), mix.brightness, 0..100, { draft(mix.copy(brightness = it)) }, { commit(mix.copy(brightness = it)) })
}

private data class Hsv(val hue: Int, val saturation: Int, val brightness: Int) {
    fun toArgbLong(): Long =
        Color.hsv(hue.toFloat(), saturation / 100f, brightness / 100f).toArgb().toLong() and 0xFFFFFFFFL
}

private fun hsvOf(argb: Long): Hsv {
    val parts = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), parts)
    return Hsv(
        hue = parts[0].roundToInt().coerceIn(0, 359),
        saturation = (parts[1] * 100).roundToInt(),
        brightness = (parts[2] * 100).roundToInt(),
    )
}

private fun hexLabel(argb: Long): String = "#%06X".format(argb and 0xFFFFFFL)

private const val DEFAULT_MIX = 0xFF8AB4F8L
