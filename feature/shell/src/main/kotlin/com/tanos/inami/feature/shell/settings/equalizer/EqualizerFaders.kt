package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.formatFrequency
import com.tanos.inami.model.formatGain
import com.tanos.inami.model.supportsGainControl
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun EqualizerBandFaderBoard(
    state: EqualizerUiState,
    bands: List<EqualizerBand>,
    viewModel: EqualizerViewModel,
    onNumeric: (NumericTarget) -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val selectedIndex = bands.indexOfFirst { it.id == state.selectedBandId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    if (bands.isEmpty()) {
        InamiEmptyState(
            message = stringResource(R.string.settings_no_editable_bands_in_this_mode),
            icon = Icons.Outlined.Tune,
            compact = true,
            modifier = modifier.height(180.dp),
        )
        return
    }
    LazyRow(
        state = listState,
        modifier = modifier.heightIn(min = 280.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(bands, key = EqualizerBand::id) { band ->
            EqualizerBandFader(
                band = band,
                gainRangeDb = state.gainRangeDb,
                selected = band.id == state.selectedBandId,
                onSelect = { viewModel.selectBand(band.id) },
                onGainStart = viewModel::beginContinuousEdit,
                onGainChange = { gain -> viewModel.updateBand(band.id) { it.copy(gainDb = gain) } },
                onGainEnd = viewModel::endContinuousEdit,
                onFrequencyClick = { onNumeric(NumericTarget(band, NumericKind.FREQUENCY)) },
                onGainClick = { onNumeric(NumericTarget(band, NumericKind.GAIN)) },
            )
        }
    }
}

@Composable
private fun EqualizerBandFader(
    band: EqualizerBand,
    gainRangeDb: Float,
    selected: Boolean,
    onSelect: () -> Unit,
    onGainStart: () -> Unit,
    onGainChange: (Double) -> Unit,
    onGainEnd: () -> Unit,
    onFrequencyClick: () -> Unit,
    onGainClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var trackHeightPx by remember { mutableStateOf(1f) }
    var dragging by remember(band.id) { mutableStateOf(false) }
    var dragGain by remember(band.id) { mutableStateOf(band.gainDb) }
    var lastWholeDb by remember(band.id) { mutableIntStateOf(0) }
    LaunchedEffect(band.gainDb, dragging) {
        if (!dragging) dragGain = band.gainDb
    }
    val supportsGain = band.type.supportsGainControl()
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val fill by animateColorAsState(if (selected) colors.primary else colors.secondary, motion.fastEffects(), label = "faderFill")
    val thumbColor by animateColorAsState(if (selected) colors.onPrimary else colors.onSecondary, motion.fastEffects(), label = "faderThumb")
    val track = colors.surfaceContainerHighest
    val neutral = colors.outline
    val density = LocalDensity.current
    val thumbShape = MaterialShapes.Cookie9Sided.toShape()
    val thumbPath = remember(density, thumbShape) {
        val sizePx = with(density) { FaderThumbSize.toPx() }
        when (val outline = thumbShape.createOutline(Size(sizePx, sizePx), LayoutDirection.Ltr, density)) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        }
    }
    val valueRange = -gainRangeDb..gainRangeDb
    Column(
        Modifier.width(64.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = { haptic.quickClick(); onSelect(); if (supportsGain) onGainClick() },
            enabled = supportsGain,
            shape = partShape(CornerPart.BUTTON),
            color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 56.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(
                    if (supportsGain) formatGain(if (dragging) dragGain else band.gainDb) else band.type.shortName(),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .width(44.dp)
                .height(200.dp)
                .semantics {
                    stateDescription = "${formatFrequency(band.frequencyHz)}, ${formatGain(band.gainDb)}"
                    if (supportsGain) {
                        progressBarRangeInfo = ProgressBarRangeInfo(band.gainDb.toFloat(), valueRange)
                        setProgress { value -> onGainChange(value.toDouble()); true }
                        customActions = listOf(
                            CustomAccessibilityAction("Increase gain") { onGainChange((band.gainDb + 0.5).coerceAtMost(gainRangeDb.toDouble())); true },
                            CustomAccessibilityAction("Decrease gain") { onGainChange((band.gainDb - 0.5).coerceAtLeast(-gainRangeDb.toDouble())); true },
                            CustomAccessibilityAction("Edit frequency") { onFrequencyClick(); true },
                            CustomAccessibilityAction("Edit gain precisely") { onGainClick(); true },
                        )
                    }
                    onClick("Select band") { onSelect(); true }
                }
                .pointerInput(band.id, supportsGain, gainRangeDb) {
                    if (supportsGain) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragging = true
                                dragGain = band.gainDb
                                lastWholeDb = band.gainDb.roundToInt()
                                haptic.quickClick()
                                onSelect()
                                onGainStart()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val delta = -dragAmount / trackHeightPx * gainRangeDb * 2f
                                val raw = (dragGain + delta).coerceIn(-gainRangeDb.toDouble(), gainRangeDb.toDouble())
                                dragGain = when {
                                    abs(raw) < 0.08 -> 0.0
                                    abs(raw - raw.toInt()) < 0.04 -> raw.toInt().toDouble()
                                    else -> raw
                                }
                                val wholeDb = dragGain.roundToInt()
                                if (wholeDb != lastWholeDb) {
                                    if (wholeDb == 0) haptic.toggleSwitch() else haptic.microDialPrecision()
                                    lastWholeDb = wholeDb
                                }
                                onGainChange(dragGain)
                            },
                            onDragEnd = {
                                dragging = false
                                onGainEnd()
                            },
                            onDragCancel = {
                                dragging = false
                                onGainEnd()
                            },
                        )
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize().onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }) {
                val width = size.width
                val radius = CornerRadius(width / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val center = size.height / 2f
                drawLine(neutral.copy(alpha = 0.4f), Offset(width * 0.3f, center), Offset(width * 0.7f, center), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                if (!supportsGain) {
                    drawCircle(neutral, 7.dp.toPx(), Offset(width / 2f, center))
                    return@Canvas
                }
                val thumb = FaderThumbSize.toPx()
                val shownGain = if (dragging) dragGain else band.gainDb
                val normalized = ((shownGain.toFloat() + gainRangeDb) / (gainRangeDb * 2f)).coerceIn(0f, 1f)
                val travel = size.height - width
                val thumbY = width / 2f + travel * (1f - normalized)
                val top = minOf(center, thumbY) - width / 2f
                val bottom = maxOf(center, thumbY) + width / 2f
                drawRoundRect(fill, topLeft = Offset(0f, top), size = Size(width, bottom - top), cornerRadius = radius)
                translate(left = width / 2f - thumb / 2f, top = thumbY - thumb / 2f) {
                    rotate(degrees = (shownGain.toFloat() / gainRangeDb) * 180f, pivot = Offset(thumb / 2f, thumb / 2f)) {
                        drawPath(thumbPath, thumbColor)
                    }
                }
            }
        }
        TextButton(
            onClick = { haptic.quickClick(); onSelect(); onFrequencyClick() },
            modifier = Modifier.heightIn(min = 40.dp),
            shapes = ButtonDefaults.shapes(),
        ) {
            AnimatedContent(formatFrequency(band.frequencyHz), label = "frequency") {
                Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

private val FaderThumbSize = 26.dp
