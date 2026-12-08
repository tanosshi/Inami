package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Links the mini player's artwork to the full player's artwork so opening the player reads as one
 * surface growing instead of a sheet sliding over the screen.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Immutable
class PlayerSharedTransition(
    val scope: SharedTransitionScope,
    val expanded: Boolean,
)

// Not static: `expanded` flips on every open/close and only the two artwork slots read it.
val LocalPlayerSharedTransition = compositionLocalOf<PlayerSharedTransition?> { null }

/** The visibility scope of the expanded player; null whenever the player is not hosted in-window. */
val LocalExpandedPlayerVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

private const val PlayerArtworkKey = "player-artwork"

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun playerArtworkBoundsTransform(): BoundsTransform {
    val spec = InamiMotion.current.spatial<Rect>()
    return BoundsTransform { _, _ -> spec }
}

/** Applied to the expanded player's artwork. No-op outside the in-window player. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.expandedPlayerArtwork(): Modifier {
    val transition = LocalPlayerSharedTransition.current ?: return this
    if (!transition.expanded) return this
    val visibilityScope = LocalExpandedPlayerVisibilityScope.current ?: return this
    val boundsTransform = playerArtworkBoundsTransform()
    return with(transition.scope) {
        this@expandedPlayerArtwork.sharedElement(
            sharedContentState = rememberSharedContentState(PlayerArtworkKey),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = boundsTransform,
        )
    }
}

/** Keeps chips drawn over the full player above the artwork's flight, which renders in the shared overlay. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.abovePlayerArtwork(): Modifier {
    val transition = LocalPlayerSharedTransition.current ?: return this
    return with(transition.scope) {
        this@abovePlayerArtwork.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
    }
}

/**
 * Hosts the mini player's artwork. While the player is expanded the artwork hands over to the
 * expanded copy; the slot keeps its size so the mini player row never reflows. The bar's own copy
 * stays opaque through a close, so the cover is already in place when the sheet comes off and the
 * flying copy lands on an identical one instead of arriving in an empty slot.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MiniPlayerArtworkSlot(
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val transition = LocalPlayerSharedTransition.current
    if (transition == null) {
        Box(modifier) { content(Modifier) }
        return
    }
    val boundsTransform = playerArtworkBoundsTransform()
    val expanded = transition.expanded
    Box(modifier) {
        Box(Modifier.graphicsLayer { alpha = if (expanded) 0f else 1f }) {
            content(Modifier)
        }
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn(InamiMotion.current.fastEffects()),
            exit = fadeOut(InamiMotion.current.fastEffects()),
        ) {
            with(transition.scope) {
                content(
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(PlayerArtworkKey),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        boundsTransform = boundsTransform,
                    ),
                )
            }
        }
    }
}
