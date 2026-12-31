package com.tanos.inami.feature.widget.studio

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.R as DesignR
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.widget.model.ArtShape
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.WidgetFont
import com.tanos.inami.feature.widget.render.materialPolygon
import kotlin.math.roundToInt
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun StudioHeader(text: String, modifier: Modifier = Modifier) {
    SegmentedListHeader(text, modifier.padding(horizontal = 16.dp))
}

@Composable
internal fun StudioGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        content()
    }
}

@Composable
internal fun StudioSwitchRow(index: Int, count: Int, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val haptic = LocalHapticController.current
    SegmentedListItem(index = index, count = count, enabled = enabled, onClick = { haptic.toggleSwitch(); onChange(!checked) }) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InamiSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun StudioSliderRow(
    index: Int,
    count: Int,
    title: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    onChange: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticController.current
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(value.toFloat()) }
    val shown = if (dragging) local.roundToInt() else value
    SegmentedListItem(index = index, count = count, enabled = enabled) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(format(shown), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = if (dragging) local else value.toFloat(),
                onValueChange = { next ->
                    if (!dragging) dragging = true
                    if (next.roundToInt() != local.roundToInt()) {
                        haptic.microDialPrecision()
                        onChange(next.roundToInt())
                    }
                    local = next
                },
                onValueChangeFinished = { dragging = false },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                enabled = enabled,
            )
        }
    }
}

@Composable
internal fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, fontFor: ((T) -> FontFamily?)? = null) {
    val haptic = LocalHapticController.current
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { if (option != selected) { haptic.pillTabSwitch(); onSelect(option) } },
                label = { Text(label(option), fontFamily = fontFor?.invoke(option), maxLines = 1) },
                leadingIcon = if (option == selected) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                shape = cardShapes.medium,
            )
        }
    }
}

@Composable
internal fun ChoiceLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun artShapeOf(shape: ArtShape): Shape = when (shape) {
    ArtShape.SQUARE -> RectangleShape
    ArtShape.ROUNDED -> RoundedCornerShape(28)
    ArtShape.CIRCLE, ArtShape.PILL -> CircleShape
    else -> materialPolygon(shape.name).toShape()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun buttonShapeOf(shape: ButtonShape): Shape = when (shape) {
    ButtonShape.CIRCLE -> CircleShape
    ButtonShape.SQUIRCLE -> RoundedCornerShape(32)
    ButtonShape.ROUNDED -> RoundedCornerShape(24)
    ButtonShape.SQUARE -> RoundedCornerShape(10)
    else -> materialPolygon(shape.name).toShape()
}

@Composable
internal fun <T> ShapeGrid(options: List<T>, selected: T, shapeOf: @Composable (T) -> Shape, label: (T) -> String, onSelect: (T) -> Unit) {
    val haptic = LocalHapticController.current
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .size(52.dp)
                    .clip(cardShapes.large)
                    .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(role = Role.RadioButton) { if (!isSelected) { haptic.quickClick(); onSelect(option) } }
                    .semantics { contentDescription = label(option) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(shapeOf(option))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                )
            }
        }
    }
}

internal fun WidgetFont.composeFamily(): FontFamily? = when (this) {
    WidgetFont.SYSTEM -> null
    WidgetFont.SANS -> FontFamily.SansSerif
    WidgetFont.SERIF -> FontFamily.Serif
    WidgetFont.MONO -> FontFamily.Monospace
    WidgetFont.CONDENSED -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
    WidgetFont.GOOGLE_SANS_FLEX -> FontFamily(Font(DesignR.font.google_sans_flex_regular), Font(DesignR.font.google_sans_flex_bold, FontWeight.Bold))
    WidgetFont.FIGTREE -> FontFamily(Font(DesignR.font.figtree_regular), Font(DesignR.font.figtree_bold, FontWeight.Bold))
    WidgetFont.NUNITO_SANS -> FontFamily(Font(DesignR.font.nunito_sans_regular), Font(DesignR.font.nunito_sans_bold, FontWeight.Bold))
    WidgetFont.INTER -> FontFamily(Font(DesignR.font.inter_regular), Font(DesignR.font.inter_bold, FontWeight.Bold))
}

private val Swatches = listOf(
    0xFFD32F2F, 0xFFE91E63, 0xFFB026FF, 0xFF7E57C2, 0xFF3F51B5, 0xFF1E88E5, 0xFF00ACC1, 0xFF2EC4B6,
    0xFF43A047, 0xFF8FD18A, 0xFFC0CA33, 0xFFF4D58D, 0xFFFFB300, 0xFFF2A07B, 0xFF8D6E63, 0xFF607D8B,
    0xFF000000, 0xFF424242, 0xFFBDBDBD, 0xFFFFFFFF,
)

@Composable
internal fun StudioColorRow(index: Int, count: Int, title: String, color: Long?, onPick: (Long?) -> Unit, allowAuto: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    SegmentedListItem(index = index, count = count, onClick = { open = true }) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            if (color == null) "Auto" else "#%06X".format(color.toInt() and 0xFFFFFF),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(color?.let { Color(it.toInt()) } ?: MaterialTheme.colorScheme.surfaceVariant)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape),
        )
    }
    if (open) {
        ColorPickerDialog(
            title = title,
            initial = color,
            allowAuto = allowAuto,
            onDismiss = { open = false },
            onPick = { picked -> open = false; onPick(picked) },
        )
    }
}

@Composable
private fun ColorPickerDialog(title: String, initial: Long?, allowAuto: Boolean, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    val haptic = LocalHapticController.current
    val start = remember { FloatArray(3).also { ColorUtils.colorToHSL((initial ?: 0xFF7E57C2).toInt(), it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var lightness by remember { mutableFloatStateOf(start[2]) }
    val current = Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
    var hex by remember(current) { mutableStateOf("%06X".format(current.toArgb() and 0xFFFFFF)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(cardShapes.largeIncreased).background(current))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Swatches.forEach { swatch ->
                        val color = Color(swatch.toInt())
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = "Use this colour") {
                                    haptic.quickClick()
                                    val hsl = FloatArray(3)
                                    ColorUtils.colorToHSL(swatch.toInt(), hsl)
                                    hue = hsl[0]; saturation = hsl[1]; lightness = hsl[2]
                                }
                                .semantics { contentDescription = "Colour %06X".format(swatch and 0xFFFFFF) }
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape),
                        )
                    }
                }
                HslSlider("Hue", hue, 0f..360f) { hue = it }
                HslSlider("Saturation", saturation, 0f..1f) { saturation = it }
                HslSlider("Lightness", lightness, 0f..1f) { lightness = it }
                OutlinedTextField(
                    value = hex,
                    onValueChange = { input ->
                        val cleaned = input.removePrefix("#").take(6).uppercase()
                        hex = cleaned
                        cleaned.toLongOrNull(16)?.takeIf { cleaned.length == 6 }?.let { rgb ->
                            val hsl = FloatArray(3)
                            ColorUtils.colorToHSL((0xFF000000 or rgb).toInt(), hsl)
                            hue = hsl[0]; saturation = hsl[1]; lightness = hsl[2]
                        }
                    },
                    prefix = { Text("#") },
                    label = { Text("Hex") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
            }
        },
        confirmButton = {
            Button(onClick = { haptic.quickClick(); onPick(current.toArgb().toLong() and 0xFFFFFFFFL) }, shapes = ButtonDefaults.shapes()) { Text("Use colour") }
        },
        dismissButton = {
            Row {
                if (allowAuto) TextButton(onClick = { haptic.quickClick(); onPick(null) }, shapes = ButtonDefaults.shapes()) { Text("Auto") }
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun HslSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
internal fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text("Name") })
        },
        confirmButton = { Button(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
internal fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(cardShapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
