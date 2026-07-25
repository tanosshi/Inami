package com.tanos.inami.feature.shell.shells

import com.tanos.inami.model.AnimationSpeed

internal fun animationDurationMillis(
    speed: AnimationSpeed,
    fastDurationMillis: Int,
): Int = when (speed) {
    AnimationSpeed.NONE -> 0
    AnimationSpeed.FAST -> fastDurationMillis
    AnimationSpeed.SLOW -> fastDurationMillis * 2
}
