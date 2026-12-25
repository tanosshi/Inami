package com.tanos.inami.feature.shell.shells

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.LocalMiniPlayerStretch
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.feature.shell.AlbumColorViewModel
import com.tanos.inami.model.CornerPart
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private val ChromeTopCorner = 16.dp
internal val ChromeShape: Shape
    @Composable @ReadOnlyComposable get() = partTopShape(CornerPart.MINI_PLAYER, ChromeTopCorner)
private const val CoverSizePx = 96
private const val CoverAlpha = 0.5f
private const val ScrimTopAlpha = 0.4f
private const val ScrimBottomAlpha = 0.85f

/**
 * A docked group recoloured from the playing song: the artwork colour scheme plus a heavily blurred
 * cover under a scrim. [content] receives whether the cover is showing so its surfaces can turn
 * transparent. With nothing playing it falls back to the app theme.
 */
@Composable
internal fun AlbumCoverChrome(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = ChromeShape,
    content: @Composable (onCover: Boolean) -> Unit,
) {
    AlbumCoverTheme(enabled) { cover ->
        AlbumCoverSurface(cover, modifier, shape) { content(cover != null) }
    }
}

/**
 * The playing song's cover and artwork colours for [content], which receives null when matching is
 * off or nothing is playing. Wrap separate surfaces in one call so they share a single colour scheme.
 */
@Composable
internal fun AlbumCoverTheme(
    enabled: Boolean,
    content: @Composable (cover: String?) -> Unit,
) {
    if (!enabled) {
        content(null)
        return
    }
    val albumColors: AlbumColorViewModel = hiltViewModel()
    val artwork by albumColors.artworkUri.collectAsStateWithLifecycle()
    val schemes by albumColors.playerSchemes.collectAsStateWithLifecycle()
    PlayerArtworkTheme(
        schemes = if (artwork != null) schemes else null,
        animationSpec = InamiMotion.current.effects(),
    ) {
        content(artwork)
    }
}

/**
 * The blurred cover of [cover] behind [content], rounded to [shape] and tinted towards [base];
 * surfaces drawn transparent show it through. A null cover leaves the plain theme in place. With
 * [followsPull] the cover grows while the mini player on it is pulled up.
 */
@Composable
internal fun AlbumCoverSurface(
    cover: String?,
    modifier: Modifier = Modifier,
    shape: Shape = ChromeShape,
    base: Color = MaterialTheme.colorScheme.surfaceContainer,
    blurRadius: Dp = 28.dp,
    followsPull: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    Box(modifier) {
        if (cover != null) {
            // Only the backdrop takes the rounded outline; content may draw past the chrome's top
            // edge, which the mini player does while its swipe-up stretch is held. The backdrop
            // grows with that pull, so the cover stays the surface the bar is drawn on.
            val stretch = LocalMiniPlayerStretch.current.takeIf { followsPull }
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val pullUp = stretch?.pullUpPx ?: 0f
                        if (pullUp > 0f && size.height > 0f) {
                            scaleY = (size.height + pullUp) / size.height
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                    }
                    .clip(shape),
            ) {
                BlurredCoverBackdrop(
                    artworkUri = cover,
                    base = base,
                    modifier = Modifier.matchParentSize(),
                    blurRadius = blurRadius,
                )
            }
        }
        content()
    }
}


/** The cover on screen and the one it is fading out of; [progress] is how far the new one has faded in. */
@Stable
private class CoverFade {
    var current by mutableStateOf<ImageBitmap?>(null)
    var previous by mutableStateOf<ImageBitmap?>(null)
    val progress = Animatable(1f)
}

/**
 * The old cover stays fully drawn until the new one is decoded, then the new one fades in over it,
 * so a song change never flashes to the plain surface. Fades read in the draw phase only.
 */
@Composable
internal fun BlurredCoverBackdrop(
    artworkUri: String,
    base: Color,
    modifier: Modifier = Modifier,
    coverAlpha: Float = CoverAlpha,
    scrimTopAlpha: Float = ScrimTopAlpha,
    scrimBottomAlpha: Float = ScrimBottomAlpha,
    blurRadius: Dp = 28.dp,
    coverSizePx: Int = CoverSizePx,
) {
    val context = LocalContext.current
    val artworkAllowed = LocalBackendUiPolicy.current.artworkAllowed
    val motion = InamiMotion.current
    val fade = remember { CoverFade() }
    LaunchedEffect(artworkUri, artworkAllowed) {
        val blocked = !artworkAllowed && artworkUri.startsWith("inami-remote:", ignoreCase = true)
        val next = if (blocked) null else loadCover(context, artworkUri, coverSizePx)
        // Skipping mid-fade keeps whichever cover was showing more, so rapid skips never jump.
        if (fade.previous == null || fade.progress.value >= 0.5f) fade.previous = fade.current
        fade.current = next
        fade.progress.snapTo(0f)
        fade.progress.animateTo(1f, motion.effects())
        fade.previous = null
    }
    val blur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(blurRadius, BlurredEdgeTreatment.Rectangle)
    } else {
        Modifier
    }
    Box(modifier.drawBehind { drawRect(base) }) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = coverAlpha }
                .then(blur),
        ) {
            val progress = fade.progress.value
            val current = fade.current
            fade.previous?.let { drawCover(it, if (current == null) 1f - progress else 1f) }
            current?.let { drawCover(it, progress) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to base.copy(alpha = scrimTopAlpha),
                            1f to base.copy(alpha = scrimBottomAlpha),
                        ),
                    )
                },
        )
    }
}

private fun DrawScope.drawCover(image: ImageBitmap, alpha: Float) {
    if (alpha <= 0f || size.width <= 0f || size.height <= 0f) return
    val scale = max(size.width / image.width, size.height / image.height)
    val srcWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val srcHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcWidth) / 2, (image.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha.coerceIn(0f, 1f),
        filterQuality = FilterQuality.Low,
    )
}

private suspend fun loadCover(context: Context, uri: String, sizePx: Int): ImageBitmap? =
    try {
        val data = if (uri.startsWith("//")) "https:$uri" else uri
        val request = ImageRequest.Builder(context).data(data).size(sizePx).build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
