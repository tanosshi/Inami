package com.tanos.inami.feature.player.style

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import com.tanos.inami.designsystem.delayedBy
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.delay

@Composable
internal fun MorphingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    var settled by remember { mutableStateOf(text) }
    var morphing by remember { mutableStateOf<String?>(null) }
    var slots by remember { mutableIntStateOf(text.length) }
    LaunchedEffect(text) {
        if (morphing == null) {
            if (text == settled) return@LaunchedEffect
            // Two frames: awaiters resume before the frame recomposes, and the old text must compose first.
            morphing = settled
            repeat(2) { withFrameNanos { } }
        }
        slots = maxOf(slots, text.length)
        morphing = text
        delay(MorphSettleMs + StaggerMs.toLong() * slots)
        slots = text.length
        settled = text
        morphing = null
    }
    Row(modifier.clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) {
        val current = morphing
        if (current == null) {
            settled.forEach { char ->
                Text(char.toString(), style = style, color = color, maxLines = 1, softWrap = false)
            }
            return@Row
        }
        for (index in 0 until maxOf(slots, current.length)) {
            key(index) {
                AnimatedContent(
                    targetState = current.getOrNull(index),
                    transitionSpec = {
                        val delay = index * StaggerMs
                        val enter = slideInVertically(motion.fastSpatial<IntOffset>().delayedBy(delay)) { it / 2 } +
                            fadeIn(motion.fastEffects<Float>().delayedBy(delay))
                        val exit = slideOutVertically(motion.fastSpatial<IntOffset>().delayedBy(delay)) { -it / 2 } +
                            fadeOut(motion.fastEffects<Float>().delayedBy(delay))
                        (enter togetherWith exit).using(SizeTransform(clip = false) { _, _ -> motion.fastSpatial<IntSize>().delayedBy(delay) })
                    },
                    label = "morphingChar",
                ) { char ->
                    Text(char?.toString().orEmpty(), style = style, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// Upper bound for one character's fast spatial spring to settle before the plain text takes over.
private const val MorphSettleMs = 420L
private const val StaggerMs = 22
