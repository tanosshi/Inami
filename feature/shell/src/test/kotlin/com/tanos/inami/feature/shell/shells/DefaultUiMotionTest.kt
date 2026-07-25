package com.tanos.inami.feature.shell.shells

import com.tanos.inami.model.AnimationSpeed
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultUiMotionTest {
    @Test
    fun noneDisablesMotion() {
        assertEquals(0, animationDurationMillis(AnimationSpeed.NONE, fastDurationMillis = 90))
    }

    @Test
    fun fastPreservesDefaultDuration() {
        assertEquals(90, animationDurationMillis(AnimationSpeed.FAST, fastDurationMillis = 90))
    }

    @Test
    fun slowDoublesDefaultDuration() {
        assertEquals(180, animationDurationMillis(AnimationSpeed.SLOW, fastDurationMillis = 90))
    }
}
