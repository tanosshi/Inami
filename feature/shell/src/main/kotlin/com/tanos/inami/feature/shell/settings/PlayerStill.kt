package com.tanos.inami.feature.shell.settings

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LoadingIndicator
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.tanos.inami.designsystem.LocalAnimationSpeed
import com.tanos.inami.designsystem.LocalReducedMotion
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.ReduceMotion
import com.tanos.inami.model.UiPreset
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The Glass backdrop fades in over 800 ms once its cover is decoded. */
private const val SettleMillis = 1_200L
private const val QuickSettleMillis = 250L
private const val CoverWarmupPx = 640

/** Finished pictures of [PlayerStill]s, one per slot. Remember it above a lazy list so scrolling back is free. */
@Stable
internal class PlayerStills {
    private class Finished(val key: Any, val bitmap: ImageBitmap)

    private val finished = mutableStateMapOf<String, Finished>()
    private val turn = Mutex()

    /** The slot whose player is being built now. A grid of them at once would freeze the page it sits on. */
    var drawing by mutableStateOf<String?>(null)
        private set

    fun find(slot: String, key: Any): ImageBitmap? = finished[slot]?.takeIf { it.key == key }?.bitmap

    /** One capture per frame: each one holds the render thread while it draws the whole player. */
    suspend fun capture(slot: String, key: Any, layer: GraphicsLayer) {
        withFrameNanos {}
        layer.toImageBitmapOrNull()?.let { finished[slot] = Finished(key, it) }
    }

    /** Waits until no other still is being drawn, then draws this one. */
    suspend fun inTurn(slot: String, draw: suspend () -> Unit) = turn.withLock {
        drawing = slot
        try {
            draw()
        } finally {
            drawing = null
        }
    }
}

@Composable
internal fun rememberPlayerStills(): PlayerStills = remember { PlayerStills() }

/**
 * A player preview that is only looked at. [content] is composed until its cover is in and drawn, then replaced by a
 * picture of itself: left live, every blur in it runs again on each frame the page around it scrolls or animates.
 * If the picture cannot be taken the live content simply stays.
 *
 * [key] holds everything the preview depends on; a new value draws it again.
 */
@Composable
internal fun PlayerStill(
    stills: PlayerStills,
    slot: String,
    key: Any,
    artworkUri: String?,
    modifier: Modifier = Modifier,
    quick: Boolean = false,
    content: @Composable () -> Unit,
) {
    val picture = stills.find(slot, key)
    if (picture != null) {
        Image(picture, contentDescription = null, modifier = modifier, contentScale = ContentScale.FillBounds)
        return
    }
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    // A lazy row composes its next item ahead of time; there is nothing to capture until it is really drawn.
    // Its place in the queue has to wait for that too, or a tile nobody sees would hold up the ones on screen.
    val onScreen = remember(key) { CompletableDeferred<Unit>() }
    val firstDraw = remember(key) { CompletableDeferred<Unit>() }
    var failed by remember(key) { mutableStateOf(false) }
    val live = stills.drawing == slot || failed
    if (!live) Box(modifier.drawBehind { onScreen.complete(Unit) }, contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
    if (live) CompositionLocalProvider(LocalAnimationSpeed provides AnimationSpeed.NONE, LocalReducedMotion provides true) {
        Box(
            modifier = modifier
                .clearAndSetSemantics {}
                .drawWithContent {
                    layer.compositingStrategy = CompositingStrategy.Offscreen
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                    firstDraw.complete(Unit)
                },
            contentAlignment = Alignment.Center,
        ) {
            content()
            // Covers the player's own buttons and sliders, so taps and swipes reach the card and the list.
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
        }
    }
    LaunchedEffect(stills, slot, key) {
        onScreen.await()
        stills.inTurn(slot) {
            firstDraw.await()
            if (artworkUri != null) warmCover(context, artworkUri)
            delay(if (quick) QuickSettleMillis else SettleMillis)
            stills.capture(slot, key, layer)
            failed = stills.find(slot, key) == null
        }
    }
}

/** Vendor players bring their own theme, which would switch motion back on inside a [PlayerStill]. */
internal fun AppSettings.forStill(look: PlayerLookSnapshot): AppSettings =
    if (look.uiPreset == UiPreset.DEFAULT) this else copy(animationSpeed = AnimationSpeed.NONE, reduceMotion = ReduceMotion.ON)

internal suspend fun GraphicsLayer.toImageBitmapOrNull(): ImageBitmap? = try {
    toImageBitmap()
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    null
}

private suspend fun warmCover(context: Context, uri: String) {
    SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(uri).size(CoverWarmupPx).build())
}
