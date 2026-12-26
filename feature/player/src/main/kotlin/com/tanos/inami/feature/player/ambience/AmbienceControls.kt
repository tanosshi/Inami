package com.tanos.inami.feature.player.ambience

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Water
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import com.tanos.inami.ambience.AmbienceHoldReason
import com.tanos.inami.ambience.AmbienceState
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.model.AmbienceSettings
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.CornerPart
import java.util.Date

fun AmbienceSound.icon(): ImageVector = when (this) {
    AmbienceSound.RAIN -> Icons.Rounded.WaterDrop
    AmbienceSound.OCEAN -> Icons.Rounded.Waves
    AmbienceSound.STREAM -> Icons.Rounded.Water
    AmbienceSound.WHITE_NOISE -> Icons.Rounded.GraphicEq
    AmbienceSound.PINK_NOISE -> Icons.Rounded.Equalizer
    AmbienceSound.BROWN_NOISE -> Icons.Rounded.Grain
}

/** Why a sound that was picked can't be heard; null while nothing stands in its way. */
internal fun AmbienceState.silenceReason(): String? = when {
    blockedByDirectOutput -> "Unavailable while USB DAC direct output is in use"
    holdReason == AmbienceHoldReason.CALL -> "Paused during a call"
    holdReason == AmbienceHoldReason.MEDIA -> "Paused while media plays"
    else -> null
}

@Composable
fun ambienceStatusText(state: AmbienceState, settings: AmbienceSettings): String {
    val context = LocalContext.current
    val base = state.silenceReason() ?: when {
        state.status == AmbienceStatus.PAUSED -> "Paused"
        state.status == AmbienceStatus.STOPPED -> "Off"
        state.withMedia -> "Playing under your music at ${settings.volumeWithMediaPercent}%"
        else -> "Playing"
    }
    val endsAt = state.timerEndsAtMs ?: return base
    return "$base · stops at ${DateFormat.getTimeFormat(context).format(Date(endsAt))}"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmbienceSoundGrid(
    selected: AmbienceSound?,
    playing: Boolean,
    enabled: Boolean,
    onSelect: (AmbienceSound) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AmbienceSound.entries.chunked(GRID_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { sound ->
                    AmbienceSoundTile(
                        sound = sound,
                        selected = sound == selected,
                        playing = playing && sound == selected,
                        enabled = enabled,
                        onClick = { onSelect(sound) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AmbienceSoundTile(
    sound: AmbienceSound,
    selected: Boolean,
    playing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        InamiMotion.current.effects(),
        label = "ambienceTileContainer",
    )
    val content by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        InamiMotion.current.effects(),
        label = "ambienceTileContent",
    )
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .semantics {
                this.selected = selected
                stateDescription = if (playing) "Playing" else if (selected) "Selected" else ""
            }
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.quickClick()
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MorphingBadge(
            from = restingTileShape(),
            to = MaterialShapes.Cookie9Sided,
            morphed = selected,
            spinning = playing,
            color = container,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        ) {
            Icon(sound.icon(), contentDescription = null, tint = content, modifier = Modifier.size(30.dp))
        }
        Text(
            sound.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmbiencePlayButton(on: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (on) colors.primary else colors.secondaryContainer,
        InamiMotion.current.effects(),
        label = "ambiencePlayContainer",
    )
    MorphingBadge(
        from = restingPlayShape(),
        to = MaterialShapes.Cookie9Sided,
        morphed = on,
        spinning = false,
        color = container,
        modifier = modifier
            .size(64.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .semantics { contentDescription = if (on) "Stop Ambience" else "Play Ambience" }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
            ) {
                haptic.raindropSplashClean()
                onClick()
            },
    ) {
        Icon(
            if (on) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (on) colors.onPrimary else colors.onSecondaryContainer,
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
fun AmbiencePercentSlider(
    title: String,
    percent: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(percent) { if (draft?.toInt() == percent) draft = null }
    val value = draft ?: percent.toFloat()
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                "${value.toInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = {
                draft = it
                onChange(it.toInt())
            },
            valueRange = 0f..100f,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

/** Material's square, with corners that follow the app's cards. */
@Composable
private fun restingTileShape(): RoundedPolygon {
    val scale = cardCorner(CornerPart.CARD.standard.dp) / CornerPart.CARD.standard.dp
    return rememberRoundedSquare(SQUARE_ROUNDING * scale)
}

/** A circle while buttons are pills, otherwise a square with the corners of a button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun restingPlayShape(): RoundedPolygon {
    val scale = partCorner(CornerPart.BUTTON) / CornerPart.BUTTON.largest.dp
    return if (scale >= 1f) MaterialShapes.Circle else rememberRoundedSquare(FULL_ROUNDING * scale)
}

/** [rounding] is the corner radius as a share of the side. */
@Composable
private fun rememberRoundedSquare(rounding: Float): RoundedPolygon = remember(rounding) {
    RoundedPolygon.rectangle(
        width = 1f,
        height = 1f,
        rounding = CornerRounding(rounding.coerceIn(0f, FULL_ROUNDING)),
        centerX = 0.5f,
        centerY = 0.5f,
    )
}

@Composable
private fun MorphingBadge(
    from: RoundedPolygon,
    to: RoundedPolygon,
    morphed: Boolean,
    spinning: Boolean,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    val morph = remember(from, to) { Morph(from, to) }
    val progress = remember { Animatable(if (morphed) 1f else 0f) }
    LaunchedEffect(morphed) { progress.animateTo(if (morphed) 1f else 0f, motion.spatial()) }
    val spin = if (spinning && motion.decorative) {
        rememberInfiniteTransition(label = "ambienceSpin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(SPIN_PERIOD_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "ambienceSpinAngle",
        )
    } else {
        null
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = spin?.value ?: 0f
                    shape = MorphShape(morph, progress.value.coerceIn(0f, 1f))
                    clip = true
                }
                .background(color),
        )
        Box(Modifier.padding(4.dp), contentAlignment = Alignment.Center) { content() }
    }
}

private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val cubics = morph.asCubics(progress)
        cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * size.width, it.anchor0Y * size.height) }
        cubics.forEach { cubic ->
            path.cubicTo(
                cubic.control0X * size.width,
                cubic.control0Y * size.height,
                cubic.control1X * size.width,
                cubic.control1Y * size.height,
                cubic.anchor1X * size.width,
                cubic.anchor1Y * size.height,
            )
        }
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is MorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * System.identityHashCode(morph) + progress.hashCode()
}

private const val GRID_COLUMNS = 3
private const val SQUARE_ROUNDING = 0.3f
private const val FULL_ROUNDING = 0.5f
private const val SPIN_PERIOD_MS = 14_000
