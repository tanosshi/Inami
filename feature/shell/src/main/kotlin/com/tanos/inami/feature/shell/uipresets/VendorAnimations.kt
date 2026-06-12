package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import com.tanos.inami.model.AnimationSpeed

fun AnimationSpeed.crossfadeSpec(): FiniteAnimationSpec<Float> = when (this) {
    AnimationSpeed.NONE -> snap()
    AnimationSpeed.FAST -> tween(durationMillis = 240, easing = FastOutSlowInEasing)
    AnimationSpeed.SLOW -> tween(durationMillis = 480)
}
