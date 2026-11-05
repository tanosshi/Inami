package com.tanos.inami.designsystem

import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.AnimatedContentTransitionScope
import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.ReduceMotion

val LocalAnimationSpeed = staticCompositionLocalOf { AnimationSpeed.FAST }

/** True when motion should be calm: the theme swaps to the standard motion scheme and looping decoration stops. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * The app's motion vocabulary: Material's spring tokens, scaled by the user's animation speed.
 * FAST uses the scheme's own springs, SLOW drops one speed step, NONE snaps. Spatial specs move,
 * resize or re-corner things and may overshoot; effects specs carry colour and opacity and never do.
 * With [calm] the scheme is Material's standard one, so spatial specs settle without overshoot.
 *
 * Methods are plain functions so specs can be built inside non-composable lambdas such as
 * `AnimatedContent.transitionSpec`.
 */
@Immutable
class InamiMotion(
    private val scheme: MotionScheme,
    val speed: AnimationSpeed,
    val calm: Boolean = false,
) {
    val enabled: Boolean get() = speed != AnimationSpeed.NONE

    /** Looping or ambient motion that only decorates: pulses, drifting backdrops, spinning shapes. */
    val decorative: Boolean get() = enabled && !calm

    /** A hand-tuned spring's damping: kept when expressive, settled to no overshoot when calm. */
    fun damping(expressive: Float): Float = if (calm) Spring.DampingRatioNoBouncy else expressive

    fun <T> spatial(): FiniteAnimationSpec<T> = pick(scheme.defaultSpatialSpec(), scheme.slowSpatialSpec())

    fun <T> fastSpatial(): FiniteAnimationSpec<T> = pick(scheme.fastSpatialSpec(), scheme.defaultSpatialSpec())

    fun <T> slowSpatial(): FiniteAnimationSpec<T> = pick(scheme.slowSpatialSpec(), scheme.slowSpatialSpec())

    fun <T> effects(): FiniteAnimationSpec<T> = pick(scheme.defaultEffectsSpec(), scheme.slowEffectsSpec())

    fun <T> fastEffects(): FiniteAnimationSpec<T> = pick(scheme.fastEffectsSpec(), scheme.defaultEffectsSpec())

    fun <T> slowEffects(): FiniteAnimationSpec<T> = pick(scheme.slowEffectsSpec(), scheme.slowEffectsSpec())

    /**
     * A hand-tuned spring for one spot that the scheme tokens do not cover. It keeps its feel when
     * expressive, settles without overshoot when calm, slows with SLOW and snaps with NONE.
     */
    fun <T> tuned(
        dampingRatio: Float = Spring.DampingRatioNoBouncy,
        stiffness: Float = Spring.StiffnessMedium,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = when (speed) {
        AnimationSpeed.NONE -> snap()
        AnimationSpeed.FAST -> spring(damping(dampingRatio), stiffness, visibilityThreshold)
        AnimationSpeed.SLOW -> spring(damping(dampingRatio), stiffness / SLOW_STIFFNESS_DIVISOR, visibilityThreshold)
    }

    /** `AnimatedContent` cross-fade on the effects spring. */
    fun <S> crossfade(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
        val spec = effects<Float>()
        return { fadeIn(spec) togetherWith fadeOut(spec) }
    }

    private fun <T> pick(fast: FiniteAnimationSpec<T>, slow: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        when (speed) {
            AnimationSpeed.NONE -> snap()
            AnimationSpeed.FAST -> fast
            AnimationSpeed.SLOW -> slow
        }

    companion object {
        const val SLOW_STIFFNESS_DIVISOR = 2.5f

        val current: InamiMotion
            @Composable
            @ReadOnlyComposable
            get() = InamiMotion(MaterialTheme.motionScheme, LocalAnimationSpeed.current, LocalReducedMotion.current)
    }
}

/** Resolves the user's choice, following Android's "Remove animations" while it is set to [ReduceMotion.SYSTEM]. */
@Composable
fun rememberReducedMotion(mode: ReduceMotion): Boolean {
    val system = rememberSystemReducedMotion(enabled = mode == ReduceMotion.SYSTEM)
    return when (mode) {
        ReduceMotion.SYSTEM -> system
        ReduceMotion.ON -> true
        ReduceMotion.OFF -> false
    }
}

@Composable
private fun rememberSystemReducedMotion(enabled: Boolean): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduced by remember(resolver) { mutableStateOf(resolver.animationsRemoved()) }
    DisposableEffect(resolver, enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = resolver.animationsRemoved()
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        reduced = resolver.animationsRemoved()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

private fun ContentResolver.animationsRemoved(): Boolean =
    runCatching { Settings.Global.getFloat(this, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

/**
 * Starts this spec [millis] later. Springs have no delay of their own; this lets staggered entrances keep
 * spring physics (and velocity on interruption) instead of falling back to a timed curve.
 */
fun <T> FiniteAnimationSpec<T>.delayedBy(millis: Int): FiniteAnimationSpec<T> =
    if (millis <= 0 || this is SnapSpec<*>) this else DelayedSpec(this, millis * 1_000_000L)

private class DelayedSpec<T>(
    private val inner: FiniteAnimationSpec<T>,
    private val delayNanos: Long,
) : FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<T, V>): VectorizedFiniteAnimationSpec<V> =
        DelayedVectorizedSpec(inner.vectorize(converter), delayNanos)
}

private class DelayedVectorizedSpec<V : AnimationVector>(
    private val inner: VectorizedFiniteAnimationSpec<V>,
    private val delayNanos: Long,
) : VectorizedFiniteAnimationSpec<V> {
    override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        if (playTimeNanos < delayNanos) initialValue
        else inner.getValueFromNanos(playTimeNanos - delayNanos, initialValue, targetValue, initialVelocity)

    override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        if (playTimeNanos < delayNanos) initialVelocity
        else inner.getVelocityFromNanos(playTimeNanos - delayNanos, initialValue, targetValue, initialVelocity)

    override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
        delayNanos + inner.getDurationNanos(initialValue, targetValue, initialVelocity)
}
