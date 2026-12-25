package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.delayedBy

@Composable
fun <S> fadeThroughSpec(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val motion = InamiMotion.current
    return { fadeThroughTransition(motion) }
}

internal fun InamiMotion.fadeThroughEnter(): FiniteAnimationSpec<Float> = effects<Float>().delayedBy(FADE_THROUGH_DELAY_MS)

fun fadeThroughTransition(motion: InamiMotion): ContentTransform =
    (fadeIn(motion.fadeThroughEnter()) + slideInVertically(motion.spatial()) { it / 10 }) togetherWith
        (fadeOut(motion.effects()) +
            slideOutVertically(motion.spatial()) { -it / 12 })

private const val FADE_THROUGH_DELAY_MS = 60

@Composable
internal fun FallbackRowVisibility(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        content()
    }
}
