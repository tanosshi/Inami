package com.tanos.inami.feature.shell.nav

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion

internal val SharedAxisShift = 30.dp

private const val FadeThroughInitialScale = 0.92f
private const val PredictiveBackExitScale = 0.9f

/**
 * NavDisplay only starts a transition from an effect after the back stack changes, so the
 * tab-switch flag must outlive the composition that observed the change. It is flipped in a
 * SideEffect and read lazily by the transition lambdas.
 */
internal class NavMotionTracker(private var tab: NavKey, private var top: NavKey?) {
    var tabSwitch = false
        private set

    fun observe(tab: NavKey, top: NavKey?) {
        if (tab != this.tab) {
            tabSwitch = true
        } else if (top != this.top) {
            tabSwitch = false
        }
        this.tab = tab
        this.top = top
    }
}

@Composable
internal fun rememberNavMotionTracker(backStack: TopLevelBackStack): NavMotionTracker {
    val tracker = remember { NavMotionTracker(backStack.topLevelRoute, backStack.currentTop) }
    val tab = backStack.topLevelRoute
    val top = backStack.currentTop
    SideEffect { tracker.observe(tab, top) }
    return tracker
}

internal fun sharedAxisX(motion: InamiMotion, shiftPx: Int, forward: Boolean): ContentTransform {
    val direction = if (forward) 1 else -1
    return (slideInHorizontally(motion.spatial()) { shiftPx * direction } + fadeIn(motion.effects())) togetherWith
        (slideOutHorizontally(motion.spatial()) { -shiftPx * direction } + fadeOut(motion.fastEffects()))
}

internal fun fadeThrough(motion: InamiMotion): ContentTransform =
    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = FadeThroughInitialScale)) togetherWith
        fadeOut(motion.fastEffects())

/** Follows the back gesture: the leaving screen shrinks and drifts toward the edge being swiped from. */
internal fun predictiveBack(motion: InamiMotion, shiftPx: Int): ContentTransform =
    (slideInHorizontally(motion.spatial()) { -shiftPx } + fadeIn(motion.effects())) togetherWith
        (
            scaleOut(motion.spatial(), targetScale = PredictiveBackExitScale) +
                slideOutHorizontally(motion.spatial()) { shiftPx } +
                fadeOut(motion.effects())
            )
