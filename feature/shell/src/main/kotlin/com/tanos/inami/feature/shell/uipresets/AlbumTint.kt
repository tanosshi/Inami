package com.tanos.inami.feature.shell.uipresets

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Composable
fun rememberArtworkTint(artworkUri: String?, fallback: Color): Color {
    val context = LocalContext.current
    var tint by remember(artworkUri) { mutableStateOf(fallback) }
    LaunchedEffect(artworkUri) {
        if (artworkUri == null) {
            tint = fallback
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(artworkUri))?.use { stream ->
                    val options = BitmapFactory.Options().apply { inSampleSize = 16 }
                    BitmapFactory.decodeStream(stream, null, options)
                }?.let { bitmap ->
                    val color = saturationWeightedAverage(bitmap)
                    bitmap.recycle()
                    color
                }
            }.getOrNull()
        }
        tint = extracted ?: fallback
    }
    return tint
}

private fun saturationWeightedAverage(bitmap: Bitmap): Color? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    var weightSum = 0.0
    val stepX = max(1, width / 32)
    val stepY = max(1, height / 32)
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val pixel = bitmap.getPixel(x, y)
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val weight = (maxC - minC) + 8.0
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            weightSum += weight
            x += stepX
        }
        y += stepY
    }
    if (weightSum <= 0.0) return null
    return Color(
        red = (rSum / weightSum / 255.0).toFloat().coerceIn(0f, 1f),
        green = (gSum / weightSum / 255.0).toFloat().coerceIn(0f, 1f),
        blue = (bSum / weightSum / 255.0).toFloat().coerceIn(0f, 1f),
    )
}
