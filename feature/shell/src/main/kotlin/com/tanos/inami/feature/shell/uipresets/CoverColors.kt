package com.tanos.inami.feature.shell.uipresets

import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

/** [tint] is the cover's average colour; the glows are its two main hues, bright enough for dark text on top. */
@Immutable
data class CoverColors(val tint: Color, val startGlow: Color, val endGlow: Color)

private const val SamplePx = 64
private const val HueBins = 24
private const val MinChroma = 0.12f
private const val MinHueGapBins = 3
private const val SecondHueShare = 0.15f
private const val MinGlowLuminance = 0.5f
internal val NeutralGlow = Color(0xFFD5D6DC)

private val cache = LruCache<String, CoverColors>(32)

/** Keeps the previous cover's colours until the new ones are read, so a skip never flashes a plain backdrop. */
@Composable
internal fun rememberCoverColors(artworkUri: String?): CoverColors? {
    val context = LocalContext.current
    var colors by remember { mutableStateOf(artworkUri?.let(cache::get)) }
    LaunchedEffect(artworkUri) {
        colors = artworkUri?.let { uri -> cache[uri] ?: readCoverColors(context, uri)?.also { cache.put(uri, it) } }
    }
    return colors
}

private suspend fun readCoverColors(context: Context, uri: String): CoverColors? {
    val request = ImageRequest.Builder(context).data(uri).size(SamplePx).allowHardware(false).build()
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return null
    return withContext(Dispatchers.Default) {
        val bitmap = image.toBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        coverColorsOf(pixels)
    }
}

internal fun coverColorsOf(pixels: IntArray): CoverColors? {
    if (pixels.isEmpty()) return null
    val average = ColorSum()
    val hues = Array(HueBins) { ColorSum() }
    for (pixel in pixels) {
        val r = ((pixel shr 16) and 0xFF) / 255f
        val g = ((pixel shr 8) and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val chroma = maxOf(r, g, b) - minOf(r, g, b)
        average.add(r, g, b, chroma + 8f / 255f)
        if (chroma >= MinChroma) {
            val bin = (hueOf(r, g, b) / 360f * HueBins).toInt().coerceIn(0, HueBins - 1)
            hues[bin].add(r, g, b, chroma)
        }
    }
    // A hue on the edge of two bins counts for both, so it is not outvoted by a weaker one.
    val scores = FloatArray(HueBins) { bin ->
        hues[bin].weight + (hues[(bin + 1) % HueBins].weight + hues[(bin + HueBins - 1) % HueBins].weight) / 2f
    }
    val filled = hues.indices.filter { hues[it].weight > 0f }
    val main = filled.maxByOrNull { scores[it] }
        ?: return CoverColors(average.color(), NeutralGlow, NeutralGlow)
    val second = filled
        .filter { binDistance(it, main) >= MinHueGapBins && scores[it] >= scores[main] * SecondHueShare }
        .maxByOrNull { scores[it] }
    val startGlow = hues[main].color().asGlow()
    return CoverColors(
        tint = average.color(),
        startGlow = startGlow,
        endGlow = second?.let { hues[it].color().asGlow() } ?: lerp(startGlow, Color.White, 0.35f),
    )
}

private class ColorSum {
    private var r = 0f
    private var g = 0f
    private var b = 0f
    var weight = 0f
        private set

    fun add(red: Float, green: Float, blue: Float, by: Float) {
        r += red * by
        g += green * by
        b += blue * by
        weight += by
    }

    fun color() = Color((r / weight).coerceIn(0f, 1f), (g / weight).coerceIn(0f, 1f), (b / weight).coerceIn(0f, 1f))
}

private fun binDistance(a: Int, b: Int): Int = abs(a - b).let { min(it, HueBins - it) }

private fun hueOf(r: Float, g: Float, b: Float): Float {
    val max = maxOf(r, g, b)
    val delta = max - minOf(r, g, b)
    if (delta == 0f) return 0f
    val hue = when (max) {
        r -> 60f * ((g - b) / delta)
        g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }
    return (hue + 360f) % 360f
}

private fun Color.asGlow(): Color {
    val max = maxOf(red, green, blue)
    val saturation = if (max == 0f) 0f else (max - minOf(red, green, blue)) / max
    val vivid = Color.hsv(hueOf(red, green, blue), saturation.coerceIn(0.35f, 0.78f), 1f)
    var glow = vivid
    var step = 0
    while (glow.luminance() < MinGlowLuminance && step < 20) {
        step++
        glow = lerp(vivid, Color.White, step / 20f)
    }
    return glow
}
