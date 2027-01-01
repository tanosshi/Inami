package com.tanos.inami.designsystem.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import coil3.size.SizeResolver
import coil3.size.pxOrElse
import coil3.toBitmap
import kotlinx.coroutines.delay

/** True while covers come from the phone only (Data saver on mobile data, or no connection). */
val LocalCoversWait = compositionLocalOf { false }

@Composable
fun ArtworkImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = InamiArtworkShapes.compact,
    contentScale: ContentScale = ContentScale.Crop,
    crossfade: Boolean = true,
    requestSizePx: Int? = null,
    fallbackIcon: (@Composable () -> Unit)? = null,
    fallbackModel: Any? = null,
    retainPreviousCover: Boolean = false,
    /** The song a kept cover belongs to. Another song shows it only for a moment, never as its own. */
    coverOwner: Any? = null,
    /** Applied to the picture inside its clipped frame, never to the placeholder. */
    pictureModifier: Modifier = Modifier,
) {
    val coversWait = LocalCoversWait.current
    // Set once a cover couldn't be fetched because covers wait; it is asked for again when they stop waiting.
    var heldBack by remember(model) { mutableStateOf(false) }
    var primaryFailed by remember(model, coversWait) { mutableStateOf(false) }
    val usable = remember(model, fallbackModel, primaryFailed) {
        when {
            model != null && !primaryFailed && !ArtworkDecodeFailures.isKnownFailure(model) -> model
            fallbackModel != null && !ArtworkDecodeFailures.isKnownFailure(fallbackModel) -> fallbackModel
            else -> null
        }
    }
    val remoteUri = (usable as? String)?.startsWith("inami-remote:", ignoreCase = true) == true
    val allowArtwork = com.tanos.inami.app.LocalBackendUiPolicy.current.artworkAllowed
    val artworkShape = shape
    // A now-playing slot keeps its last cover through a model change or a re-issued request: Coil
    // paints no image for a frame in between, which otherwise collapses the art to the default icon.
    val retained = remember { RetainedArtwork() }
    var overstayed by remember(coverOwner) { mutableStateOf(false) }
    if (retainPreviousCover) {
        LaunchedEffect(coverOwner) {
            delay(PREVIOUS_SONG_COVER_MS)
            overstayed = true
        }
    }
    Box(modifier = modifier.clip(artworkShape), contentAlignment = Alignment.Center) {
        val model = usable
        val placeholder = fallbackIcon ?: {
            if (model != null && (coversWait || heldBack) && model.isOnline()) WaitingCover(model) else DefaultArtworkFallback()
        }
        if (model == null || (remoteUri && !allowArtwork)) {
            placeholder()
        } else {
            val context = LocalPlatformContext.current
            val layoutSize = rememberConstraintsSizeResolver()
            val request = remember(model, context, crossfade, requestSizePx, layoutSize) {
                val data = if (model is String && model.startsWith("//")) "https:$model" else model
                ImageRequest.Builder(context)
                    .data(data)
                    .crossfade(crossfade)
                    .size(BucketedArtworkSize(layoutSize, requestSizePx))
                    .build()
            }
            val again = heldBack && !coversWait
            var loaded by remember(model, again) { mutableStateOf(false) }
            if (!loaded) {
                // A cover another slot already decoded for this exact model is the best frame to show.
                val cover = RecentArtwork.bitmapFor(model) ?: retained.bitmap.takeIf { retainPreviousCover && (retained.owner == coverOwner || !overstayed) }
                if (cover == null) {
                    placeholder()
                } else {
                    Image(
                        painter = remember(cover) { BitmapPainter(cover.asImageBitmap()) },
                        contentDescription = null,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            this.shape = artworkShape
                            clip = true
                        }.then(pictureModifier),
                    )
                }
            }
            key(again) {
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    onState = { state ->
                        loaded = state is AsyncImagePainter.State.Success
                        if (state is AsyncImagePainter.State.Success) {
                            val cover = state.result.image.toBitmap()
                            if (retainPreviousCover) {
                                retained.bitmap = cover
                                retained.owner = coverOwner
                            }
                            RecentArtwork.remember(model, cover)
                        }
                        if (state is AsyncImagePainter.State.Error) {
                            retained.bitmap = null
                            ArtworkDecodeFailures.record(model, state.result.throwable)
                            if (coversWait) heldBack = true
                            if (fallbackModel != null && model !== fallbackModel) primaryFailed = true
                        }
                    },
                    // The image owns its rounded shape too: while a decode or crossfade draws the picture on its own
                    // layer, the parent clip alone can be skipped for a frame and the corner shows up square.
                    modifier = Modifier.fillMaxSize().then(layoutSize).graphicsLayer {
                        this.shape = artworkShape
                        clip = true
                    }.then(pictureModifier),
                )
            }
        }
    }
}

private fun Any.isOnline(): Boolean = this is String &&
    (startsWith("http", ignoreCase = true) || startsWith("//") || startsWith("inami-server:"))

/** Stands in for a cover that waits: each song keeps its own of three colours, so a list stays easy to scan. */
@Composable
private fun WaitingCover(model: Any) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (Math.floorMod(model.hashCode(), 3)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(Modifier.fillMaxSize().background(container), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.fillMaxSize(0.4f), tint = content)
    }
}

private class RetainedArtwork(var bitmap: Bitmap? = null, var owner: Any? = null)

/** Long enough for a cover from the phone or a quick server, too short to pass for the new song's cover. */
private const val PREVIOUS_SONG_COVER_MS = 600L

/** The cover most recently drawn for a model, so a re-created slot paints it on its first frame. */
private object RecentArtwork {
    private var model: Any? = null
    private var bitmap: Bitmap? = null

    fun bitmapFor(model: Any?): Bitmap? = if (model != null && this.model == model) bitmap else null

    fun remember(model: Any?, bitmap: Bitmap) {
        this.model = model
        this.bitmap = bitmap
    }
}

private class BucketedArtworkSize(private val layout: SizeResolver, private val floorPx: Int?) : SizeResolver {
    override suspend fun size(): Size {
        val measured = layout.size()
        val edge = maxOf(measured.width.pxOrElse { 0 }, measured.height.pxOrElse { 0 }, floorPx ?: 0)
        val px = artworkSizeBucket(edge.takeIf { it > 0 })
        return Size(px, px)
    }
}

internal fun artworkSizeBucket(requestSizePx: Int?): Int = when (requestSizePx ?: DEFAULT_ARTWORK_SIZE_PX) {
    in Int.MIN_VALUE..96 -> 96
    in 97..192 -> 192
    in 193..384 -> 384
    in 385..512 -> 512
    in 513..768 -> 768
    else -> 1024
}

private const val DEFAULT_ARTWORK_SIZE_PX = 192

const val HERO_ARTWORK_REQUEST_PX = 1024

/** The tile a playlist without a cover gets, so its row lines up with the ones that have covers. */
@Composable
fun PlaylistArtworkFallback(iconSize: Dp = 24.dp) {
    DefaultArtworkFallback(icon = Icons.AutoMirrored.Rounded.QueueMusic, iconSize = iconSize)
}

@Composable
fun DefaultArtworkFallback(
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.MusicNote,
    iconSize: Dp = 32.dp,
) {
    Box(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
