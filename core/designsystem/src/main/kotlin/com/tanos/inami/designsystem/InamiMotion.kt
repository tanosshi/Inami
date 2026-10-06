package com.tanos.inami.designsystem

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tanos.inami.model.AnimationSpeed

val LocalAnimationSpeed = staticCompositionLocalOf { AnimationSpeed.FAST }

/**
 * The app's motion vocabulary: Material's spring tokens, scaled by the user's animation speed.
 * FAST uses the scheme's own springs, SLOW drops one speed step, NONE snaps. Spatial specs move,
 * resize or re-corner things and may overshoot; effects specs carry colour and opacity and never do.
 *
 * Methods are plain functions so specs can be built inside non-composable lambdas such as
 * `AnimatedContent.transitionSpec`.
 */
@Immutable
class InamiMotion(private val scheme: MotionScheme, val speed: AnimationSpeed) {
    val enabled: Boolean get() = speed != AnimationSpeed.NONE

    fun <T> spatial(): FiniteAnimationSpec<T> = pick(scheme.defaultSpatialSpec(), scheme.slowSpatialSpec())

    fun <T> fastSpatial(): FiniteAnimationSpec<T> = pick(scheme.fastSpatialSpec(), scheme.defaultSpatialSpec())

    fun <T> slowSpatial(): FiniteAnimationSpec<T> = pick(scheme.slowSpatialSpec(), scheme.slowSpatialSpec())

    fun <T> effects(): FiniteAnimationSpec<T> = pick(scheme.defaultEffectsSpec(), scheme.slowEffectsSpec())

    fun <T> fastEffects(): FiniteAnimationSpec<T> = pick(scheme.fastEffectsSpec(), scheme.defaultEffectsSpec())

    fun <T> slowEffects(): FiniteAnimationSpec<T> = pick(scheme.slowEffectsSpec(), scheme.slowEffectsSpec())

    private fun <T> pick(fast: FiniteAnimationSpec<T>, slow: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        when (speed) {
            AnimationSpeed.NONE -> snap()
            AnimationSpeed.FAST -> fast
            AnimationSpeed.SLOW -> slow
        }

    companion object {
        val current: InamiMotion
            @Composable
            @ReadOnlyComposable
            get() = InamiMotion(MaterialTheme.motionScheme, LocalAnimationSpeed.current)
    }
}
