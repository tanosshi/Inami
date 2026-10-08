package com.tanos.inami.feature.shell.nav

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.navEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * Nav3 draws a popped screen above the one being revealed until the pop animation ends, so taps
 * meant for the revealed screen land on the leaving one. Leaving screens keep drawing in place but
 * are laid out off-screen, which takes them out of hit testing and lets touches reach the screen
 * underneath immediately.
 */
@Composable
internal fun <T : Any> rememberExitTouchPassthroughDecorator(): NavEntryDecorator<T> = remember {
    navEntryDecorator { entry ->
        val transition = LocalNavAnimatedContentScope.current.transition
        // Stable lambda: a new one updates the node and remeasures the whole screen.
        val isExiting = remember(transition) { { transition.targetState == EnterExitState.PostExit } }
        Box(Modifier.passTouchesThroughWhile(isExiting)) {
            entry.Content()
        }
    }
}

@Composable
internal fun DetachBackHandlersWhile(exiting: Boolean, content: @Composable () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val inertOwner = remember(lifecycleOwner) {
        object : OnBackPressedDispatcherOwner {
            override val onBackPressedDispatcher = OnBackPressedDispatcher()
            override val lifecycle: Lifecycle get() = lifecycleOwner.lifecycle
        }
    }
    val activeOwner = LocalOnBackPressedDispatcherOwner.current
    if (activeOwner == null) {
        content()
        return
    }
    CompositionLocalProvider(
        LocalOnBackPressedDispatcherOwner provides if (exiting) inertOwner else activeOwner,
        content = content,
    )
}

internal fun Modifier.passTouchesThroughWhile(isExiting: () -> Boolean): Modifier =
    this then ExitTouchPassthroughElement(isExiting)

private class ExitTouchPassthroughElement(
    private val isExiting: () -> Boolean,
) : ModifierNodeElement<ExitTouchPassthroughNode>() {
    override fun create() = ExitTouchPassthroughNode(isExiting)

    override fun update(node: ExitTouchPassthroughNode) {
        node.isExiting = isExiting
    }

    override fun equals(other: Any?): Boolean =
        other is ExitTouchPassthroughElement && other.isExiting === isExiting

    override fun hashCode(): Int = isExiting.hashCode()
}

private class ExitTouchPassthroughNode(
    var isExiting: () -> Boolean,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode {
    private var parkOffset = 0

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        // Two full extents away: no on-screen pointer can map into the parked content.
        parkOffset = 2 * maxOf(placeable.width, placeable.height)
        return layout(placeable.width, placeable.height) {
            placeable.place(if (isExiting()) parkOffset else 0, 0)
        }
    }

    override fun ContentDrawScope.draw() {
        if (isExiting()) {
            translate(left = -parkOffset.toFloat()) { this@draw.drawContent() }
        } else {
            drawContent()
        }
    }
}
