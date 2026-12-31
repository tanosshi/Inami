package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.library.home.homePageColour
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * The one colour under the bar and all pages. It follows the finger from the colour of Home to the plain one, so two
 * pages that are both in view never stand on different colours.
 */
@Stable
internal class PageGround(
    private val pagerState: PagerState,
    private val scope: CoroutineScope,
    private val strength: State<Float>,
) {
    var homeIndex by mutableIntStateOf(-1)
    var plain by mutableStateOf(Color.Unspecified)
    var home by mutableStateOf(Color.Unspecified)
    private var shareBeforeJump by mutableFloatStateOf(0f)
    private val catchUp = Animatable(1f)

    private fun homeShare(): Float {
        val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
        return lerp(shareBeforeJump, homeShareAt(position, homeIndex), catchUp.value.coerceIn(0f, 1f))
    }

    /** Changes on every frame of a swipe, so it is only read while drawing. */
    fun colour(): Color = lerp(plain, home, homeShare() * strength.value.coerceIn(0f, 1f))

    /** Call right before the pager leaves its place without a finger: a jump would change the colour in one frame. */
    fun easeJump(spec: FiniteAnimationSpec<Float>) {
        shareBeforeJump = homeShare()
        // Undispatched, so the old colour already holds when the pager jumps on the next line.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            catchUp.snapTo(0f)
            catchUp.animateTo(1f, spec)
        }
    }
}

/** How much of the screen Home fills, from 0 to 1, with the pager at [position]. */
internal fun homeShareAt(position: Float, homeIndex: Int): Float =
    if (homeIndex < 0) 0f else (1f - abs(position - homeIndex)).coerceIn(0f, 1f)

@Composable
internal fun rememberPageGround(pagerState: PagerState, homeIndex: Int, coloured: Boolean): PageGround {
    val scope = rememberCoroutineScope()
    val strength = animateFloatAsState(if (coloured) 1f else 0f, InamiMotion.current.effects(), label = "pageGround")
    val colors = MaterialTheme.colorScheme
    return remember(pagerState, scope, strength) { PageGround(pagerState, scope, strength) }.apply {
        this.homeIndex = homeIndex
        plain = colors.surface
        home = homePageColour(colors)
    }
}

internal fun Modifier.pageGround(ground: PageGround): Modifier = drawBehind { drawRect(ground.colour()) }
