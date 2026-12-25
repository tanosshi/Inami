package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LyricsLook
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> LookChips(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    supporting: String? = null,
) {
    val haptic = LocalHapticController.current
    LookItem {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    shape = cardShapes.extraLargeIncreased,
                    selected = option == selected,
                    onClick = {
                        if (option != selected) {
                            haptic.quickClick()
                            onSelect(option)
                        }
                    },
                    label = { Text(label(option), maxLines = 1) },
                    leadingIcon = if (option == selected) {
                        {
                            androidx.compose.material3.Icon(
                                androidx.compose.material.icons.Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(androidx.compose.material3.FilterChipDefaults.IconSize),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
internal fun LookStepSlider(
    title: String,
    value: Int,
    range: IntRange,
    valueLabel: (Int) -> String,
    onDraft: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    supporting: String? = null,
) {
    val haptic = LocalHapticController.current
    // The draft outlives the drag until the stored value catches up, so the thumb never jumps back.
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(value) { dragging = null }
    val shown = dragging ?: value
    LookItem {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(shown), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = {
                val step = it.roundToInt().coerceIn(range)
                if (step != shown) {
                    haptic.infiniteScrollTick()
                    dragging = step
                    onDraft(step)
                }
            },
            onValueChangeFinished = { dragging?.let(onCommit) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueLabel(shown)
            },
        )
    }
}

internal val LyricsSwatches: List<Long> = listOf(
    0xFFFFFFFF,
    0xFFFFF4D6,
    0xFFFFD166,
    0xFFFF8FA3,
    0xFFFF6B6B,
    0xFFC3A6FF,
    0xFF8AB4F8,
    0xFF7DE2D1,
    0xFFA8E6A1,
    0xFF202124,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsSwatchPicker(selected: Long?, onSelect: (Long) -> Unit) {
    Text(stringResource(R.string.settings_custom_colour), style = MaterialTheme.typography.titleSmall)
    FlowRow(
        modifier = Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LyricsSwatches.forEach { swatch ->
            ColorSwatch(
                color = Color(swatch),
                selected = swatch == selected,
                label = "#%06X".format(swatch and 0xFFFFFFL),
                onClick = { onSelect(swatch) },
            )
        }
    }
}

/** With [selectable] false it stays pressable while selected, for a swatch that opens something. */
@Composable
internal fun ColorSwatch(
    color: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    selectable: Boolean = true,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val ring by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        motion.fastEffects(),
        label = "swatchRing",
    )
    val ink = if (color.luminance() > 0.179f) Color.Black else Color.White
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color)
            .then(
                if (selectable) {
                    Modifier.selectable(selected = selected, role = Role.RadioButton) {
                        if (!selected) {
                            haptic.quickClick()
                            onClick()
                        }
                    }
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        } else {
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = scaleIn(motion.spatial()) + fadeIn(motion.effects()),
                exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun LyricsPresetPicker(
    selected: LyricsLook,
    canUndo: Boolean,
    canReset: Boolean,
    onSelect: (LyricsLook) -> Unit,
    onUndo: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val listState = rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, motion.fastSpatial(), label = "presetsArrow")
    LaunchedEffect(Unit) { listState.scrollToItem(selected.ordinal) }
    RevealColumn(modifier.fillMaxWidth(), spacing = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_presets), style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = selected.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            InamiTooltip(stringResource(R.string.settings_reset_lyrics_style)) {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        onReset()
                    },
                    enabled = canReset,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.settings_reset_lyrics_style))
                }
            }
            InamiTooltip(stringResource(R.string.settings_undo_last_change)) {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        onUndo()
                    },
                    enabled = canUndo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.settings_undo_last_change))
                }
            }
            val toggleLabel = if (expanded) stringResource(R.string.settings_hide_lyrics_looks) else stringResource(R.string.settings_show_lyrics_looks)
            InamiTooltip(toggleLabel) {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        expanded = !expanded
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = toggleLabel,
                        modifier = Modifier.graphicsLayer { rotationZ = arrow },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motion.fastSpatial(), expandFrom = Alignment.Top) + fadeIn(motion.fastEffects()),
            exit = shrinkVertically(motion.fastSpatial(), shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffects()),
        ) {
            LazyRow(
                state = listState,
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(LyricsLook.entries, key = { it.name }) { look ->
                    LyricsPresetCard(
                        look = look,
                        selected = look == selected,
                        onClick = {
                            if (look != selected) {
                                haptic.successPulse()
                                onSelect(look)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsPresetCard(look: LyricsLook, selected: Boolean, onClick: () -> Unit) {
    val motion = InamiMotion.current
    val corner by animateDpAsState(if (selected) 28.dp else 18.dp, motion.fastSpatial(), label = "lyricsPresetCorner")
    val scale by animateFloatAsState(if (selected) 1f else 0.94f, motion.spatial(), label = "lyricsPresetScale")
    val ring by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f),
        animationSpec = motion.fastEffects(),
        label = "lyricsPresetRing",
    )
    Column(
        modifier = Modifier
            .width(ThumbWidth)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "${look.label} lyrics preset. ${look.description}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .border(2.dp, ring, cardShape(corner))
                .padding(3.dp),
        ) {
            Box(
                Modifier
                    .width(ThumbWidth - 6.dp)
                    .height(ThumbHeight)
                    .clip(cardShape(corner - 3.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                LyricsPresetSchematic(look)
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                enter = scaleIn(motion.spatial()) + fadeIn(motion.effects()),
                exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                Box(
                    Modifier.size(22.dp).clip(badgeShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            text = look.label,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun LyricsPresetSchematic(look: LyricsLook) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val card = MaterialTheme.colorScheme.surfaceContainer
    val centered = look == LyricsLook.FADED || look == LyricsLook.KARAOKE || look == LyricsLook.STATIC
    val alignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    Box(
        Modifier
            .fillMaxSize()
            .padding(8.dp)
            .then(
                if (look == LyricsLook.DEFAULT || look == LyricsLook.CIRCLE || look == LyricsLook.KARAOKE) {
                    Modifier.clip(cardShapes.medium).background(card)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        when (look) {
            LyricsLook.STATIC -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            ) {
                SchematicBar(0.9f, 9.dp, ink)
                SchematicBar(0.65f, 9.dp, ink)
                SchematicBar(0.55f, 5.dp, ink.copy(alpha = 0.35f), Modifier.padding(top = 6.dp))
            }

            else -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = alignment,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                val widths = listOf(0.6f, 0.8f, 0.9f, 0.7f, 0.55f)
                widths.forEachIndexed { index, width ->
                    val distance = index - 2
                    val active = distance == 0
                    val faded = when (look) {
                        LyricsLook.FADED -> 1f - kotlin.math.abs(distance) * 0.38f
                        LyricsLook.SCROLLING -> if (active) 1f else 0.55f
                        else -> if (active) 1f else 0.4f
                    }
                    val barModifier = if (look == LyricsLook.CIRCLE) {
                        Modifier.graphicsLayer { rotationX = distance * 22f }
                    } else {
                        Modifier
                    }
                    when {
                        look == LyricsLook.KARAOKE && active -> Row(
                            Modifier.fillMaxWidth(width).height(8.dp).clip(CircleShape),
                        ) {
                            Box(Modifier.weight(0.55f).fillMaxSize().background(accent))
                            Box(Modifier.weight(0.45f).fillMaxSize().background(ink))
                        }
                        else -> SchematicBar(
                            width = width,
                            height = if (active || look == LyricsLook.SCROLLING) 8.dp else 6.dp,
                            color = ink.copy(alpha = faded.coerceIn(0.1f, 1f)),
                            modifier = barModifier,
                        )
                    }
                }
            }
        }
        if (look == LyricsLook.SCROLLING) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to MaterialTheme.colorScheme.surfaceContainerHighest,
                            0.25f to Color.Transparent,
                            0.75f to Color.Transparent,
                            1f to MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun SchematicBar(width: Float, height: Dp, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth(width)
            .height(height)
            .clip(CircleShape)
            .background(color),
    )
}

private val ThumbWidth = 96.dp
private val ThumbHeight = 120.dp
