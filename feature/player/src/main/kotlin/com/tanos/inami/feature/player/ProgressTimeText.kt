package com.tanos.inami.feature.player

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion

/**
 * A progress bar time label. With [animate] the digits roll instead of swapping: a changed digit
 * blurs away upward while its replacement settles in from below, so each tick reads as motion.
 * Only the characters that actually changed move; the rest stay put.
 */
@Composable
fun ProgressTimeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    if (!animate) {
        Text(text, style = style, color = color, maxLines = 1, modifier = modifier)
        return
    }
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        text.forEachIndexed { index, char -> NumeralSlot(index, char, style, color) }
    }
}

@Composable
private fun NumeralSlot(index: Int, char: Char, style: TextStyle, color: Color) {
    val motion = InamiMotion.current
    var shown by remember(index) { mutableStateOf(char) }
    var outgoing by remember(index) { mutableStateOf<Char?>(null) }
    val roll = remember(index) { Animatable(1f) }

    LaunchedEffect(char) {
        if (char == shown) return@LaunchedEffect
        val previous = shown
        if (!motion.enabled) {
            shown = char
            outgoing = null
            roll.snapTo(1f)
            return@LaunchedEffect
        }
        outgoing = previous
        roll.snapTo(0f)
        shown = char
        roll.animateTo(1f, motion.fastSpatial())
        outgoing = null
    }

    Box(contentAlignment = Alignment.Center) {
        Text(char.toString(), style = style, color = Color.Transparent, maxLines = 1)
        outgoing?.let { old ->
            Text(
                old.toString(),
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer {
                        val progress = roll.value
                        alpha = 1f - progress
                        translationY = -size.height * NumeralRollDistance * progress
                        scaleX = 1f - NumeralRollScale * progress
                        scaleY = scaleX
                        renderEffect = rollBlur(progress)
                    },
            )
        }
        Text(
            shown.toString(),
            style = style,
            color = color,
            maxLines = 1,
            modifier = Modifier
                .graphicsLayer {
                    val progress = roll.value
                    alpha = progress
                    translationY = size.height * NumeralRollDistance * (1f - progress)
                    scaleX = 1f - NumeralRollScale * (1f - progress)
                    scaleY = scaleX
                    renderEffect = rollBlur(1f - progress)
                },
        )
    }
}

/** [graphicsLayer] scope: the soft edge the digit rolls through; ignored under Android 12. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.rollBlur(amount: Float): BlurEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val px = NumeralBlurRadius.toPx() * amount.coerceIn(0f, 1f)
    return if (px > 0.5f) BlurEffect(px, px, TileMode.Decal) else null
}

private val NumeralBlurRadius = 4.dp
private const val NumeralRollDistance = 0.34f
private const val NumeralRollScale = 0.18f
