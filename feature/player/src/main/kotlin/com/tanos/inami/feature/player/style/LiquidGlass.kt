package com.tanos.inami.feature.player.style

// Liquid-glass recipe adapted from LastWave (GPL-3.0) on top of Kyant's Backdrop library (Apache-2.0).

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun isGlassCapable(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val view = LocalView.current
    if (view.isInEditMode || !view.isHardwareAccelerated) return false
    val context = LocalContext.current
    val lowRam = remember(context) {
        runCatching { context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice }.getOrNull()
    }
    return lowRam != true
}

@Composable
internal fun rememberPlayerBackdrop(): LayerBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()

internal fun Modifier.glassSource(backdrop: LayerBackdrop?): Modifier =
    if (backdrop == null) this else this.layerBackdrop(backdrop)

private class GlassPress(private val scope: CoroutineScope, damping: Float) {
    private val spec = spring(dampingRatio = damping, stiffness = 300f, visibilityThreshold = 0.001f)
    private val animation = Animatable(0f, 0.001f)
    val progress: Float get() = animation.value
    var touch by mutableStateOf(Offset.Zero)

    fun press(at: Offset) {
        touch = at
        scope.launch { animation.animateTo(1f, spec) }
    }

    fun release() {
        scope.launch { animation.animateTo(0f, spec) }
    }
}

@Composable
internal fun Modifier.liquidGlass(
    shape: Shape,
    fallback: Color = playerInk.copy(alpha = 0.14f),
    interactive: Boolean = true,
    pressedScale: Float = 1.08f,
): Modifier {
    val backdrop = LocalGlassBackdrop.current
    if (backdrop == null) return this.clip(shape).background(fallback, shape)
    val scope = rememberCoroutineScope()
    val damping = com.tanos.inami.designsystem.InamiMotion.current.damping(0.5f)
    val press = remember(scope, damping) { GlassPress(scope, damping) }
    val scrim = playerPaper
    // Own layer: drawBackdrop re-records and re-blurs whenever its parent layer redraws.
    return this
        .graphicsLayer {}
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            highlight = { Highlight.Default },
            effects = {
                vibrancy()
                colorControls(brightness = 0.05f, contrast = 1f, saturation = 1.5f)
                blur(8f.dp.toPx() + 2f.dp.toPx() * press.progress)
                lens(size.minDimension / 4f + 2f.dp.toPx() * press.progress, size.minDimension / 2f, false)
            },
            onDrawBackdrop = { drawBackdrop -> drawBackdrop() },
            onDrawSurface = {
                drawRect(scrim.copy(alpha = GlassScrim))
                val pressed = press.progress
                if (pressed > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.18f * pressed), Color.Transparent),
                            center = press.touch,
                            radius = size.minDimension * 1.2f,
                        ),
                        blendMode = BlendMode.Plus,
                    )
                }
            },
            layerBlock = if (interactive) {
                {
                    val scale = lerp(1f, pressedScale, press.progress)
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                null
            },
        )
        .then(
            if (interactive) {
                Modifier.pointerInput(press) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        press.press(down.position)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.firstOrNull { it.id == down.id }?.let { press.touch = it.position }
                        } while (event.changes.any { it.pressed })
                        press.release()
                    }
                }
            } else {
                Modifier
            },
        )
}

private const val GlassScrim = 0.12f
