package com.tanos.inami.feature.widget.studio

import com.tanos.inami.designsystem.InamiMotion
import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.WidgetArtwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WidgetPreview(
    style: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    size: DpSize,
    artwork: WidgetArtwork,
    modifier: Modifier = Modifier,
    panel: WidgetPanel = WidgetPanel.NONE,
) {
    val context = LocalContext.current
    var views by remember { mutableStateOf<RemoteViews?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = error != null
    LaunchedEffect(style, snapshot, size, panel) {
        delay(RENDER_DEBOUNCE_MS)
        try {
            views = withContext(Dispatchers.Default) { StylePreviewWidget(style, snapshot, artwork, panel).render(context, size) }
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.e(TAG, "Preview of ${style.layout} failed to compose", failure)
            error = failure.summary()
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val heightScale = if (constraints.hasBoundedHeight) maxHeight / size.height else 1f
        val scale = minOf(1f, maxWidth / size.width, heightScale)
        Box(Modifier.size(size.width * scale, size.height * scale).clipToBounds(), contentAlignment = Alignment.TopStart) {
            AndroidView(
                factory = ::PreviewHost,
                update = { host ->
                    views?.let { rendered ->
                        host.show(rendered) { failure ->
                            Log.e(TAG, "Preview of ${style.layout} failed to inflate", failure)
                            error = failure.summary()
                        }
                    }
                },
                // Pinned top-start: an oversized child is otherwise centred, shifting the scaled widget off its box.
                modifier = Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .requiredSize(size)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
            )
            AnimatedVisibility(visible = views == null && !failed, enter = fadeIn(InamiMotion.current.effects()), exit = fadeOut(InamiMotion.current.effects())) {
                LoadingIndicator()
            }
            error?.let { message ->
                Text(
                    "Preview failed: $message",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@SuppressLint("ViewConstructor")
private class PreviewHost(context: Context) : FrameLayout(context) {
    private var shown: RemoteViews? = null

    fun show(views: RemoteViews, onError: (Throwable) -> Unit) {
        if (views === shown) return
        shown = views
        val inflated = try {
            views.apply(context, this)
        } catch (failure: Exception) {
            onError(failure)
            return
        }
        removeAllViews()
        addView(inflated)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = false
}

private const val RENDER_DEBOUNCE_MS = 70L
private const val TAG = "InamiWidgets"

private fun Throwable.summary(): String {
    val root = generateSequence(this) { it.cause }.last()
    return "${root::class.simpleName}: ${root.message.orEmpty().take(160)}"
}
