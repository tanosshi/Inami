package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade

@Composable
fun ArtworkImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    contentScale: ContentScale = ContentScale.Crop,
    crossfade: Boolean = true,
    requestSizePx: Int? = null,
    fallbackIcon: @Composable () -> Unit = { DefaultArtworkFallback() },
    fallbackModel: Any? = null,
) {
    var primaryFailed by remember(model) { mutableStateOf(false) }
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
    Box(modifier = modifier.clip(artworkShape), contentAlignment = Alignment.Center) {
        val model = usable
        if (model == null || (remoteUri && !allowArtwork)) {
            fallbackIcon()
        } else {
            val context = LocalPlatformContext.current
            val request = remember(model, context, crossfade, requestSizePx) {
                val data = if (model is String && model.startsWith("//")) "https:$model" else model
                ImageRequest.Builder(context)
                    .data(data)
                    .crossfade(crossfade)
                    // Few size buckets, so near-identical rows share one cached bitmap.
                    .size(artworkSizeBucket(requestSizePx))
                    .build()
            }
            var loaded by remember(model) { mutableStateOf(false) }
            if (!loaded) fallbackIcon()
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onState = { state ->
                    loaded = state is AsyncImagePainter.State.Success
                    if (state is AsyncImagePainter.State.Error) {
                        ArtworkDecodeFailures.record(model, state.result.throwable)
                        if (fallbackModel != null && model !== fallbackModel) primaryFailed = true
                    }
                },
                // The image owns its rounded shape too: while a decode or crossfade draws the picture on its own
                // layer, the parent clip alone can be skipped for a frame and the corner shows up square.
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    this.shape = artworkShape
                    clip = true
                },
            )
        }
    }
}

internal fun artworkSizeBucket(requestSizePx: Int?): Int = when (requestSizePx ?: DEFAULT_ARTWORK_SIZE_PX) {
    in Int.MIN_VALUE..96 -> 96
    in 97..192 -> 192
    in 193..384 -> 384
    in 385..768 -> 512
    else -> 1024
}

private const val DEFAULT_ARTWORK_SIZE_PX = 192

const val HERO_ARTWORK_REQUEST_PX = 1024

@Composable
fun DefaultArtworkFallback(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
