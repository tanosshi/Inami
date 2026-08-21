package com.tanos.inami.platform

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class JvmArtworkColorExtractor : ArtworkColorExtractor {
    private val colors = object : LinkedHashMap<String, Long?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long?>): Boolean =
            size > CACHE_SIZE
    }

    override suspend fun colorFor(artworkUri: String?): Long? {
        val key = artworkUri?.trim()?.takeIf(String::isNotEmpty) ?: return null
        synchronized(colors) {
            if (colors.containsKey(key)) return colors[key]
        }
        val extracted = withContext(Dispatchers.IO) {
            try {
                coroutineContext.ensureActive()
                readImage(key)?.dominantColor()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                null
            }
        }
        synchronized(colors) { colors[key] = extracted }
        return extracted
    }

    private fun readImage(value: String): BufferedImage? {
        val uri = runCatching { URI(value) }.getOrNull()
        return when (uri?.scheme?.lowercase()) {
            "file" -> ImageIO.read(File(uri))
            "http", "https" -> ImageIO.read(uri.toURL())
            null -> ImageIO.read(File(value))
            else -> null
        }
    }

    private fun BufferedImage.dominantColor(): Long? {
        val xStep = (width / SAMPLE_EDGE).coerceAtLeast(1)
        val yStep = (height / SAMPLE_EDGE).coerceAtLeast(1)
        val buckets = HashMap<Int, ColorBucket>()
        for (y in 0 until height step yStep) {
            for (x in 0 until width step xStep) {
                val argb = getRGB(x, y)
                if ((argb ushr 24) < 0x80) continue
                val red = argb ushr 16 and 0xFF
                val green = argb ushr 8 and 0xFF
                val blue = argb and 0xFF
                val hsb = Color.RGBtoHSB(red, green, blue, null)
                val saturation = hsb[1]
                val brightness = hsb[2]
                if (brightness < 0.10f || brightness > 0.94f) continue
                val key = (red shr 3 shl 10) or (green shr 3 shl 5) or (blue shr 3)
                val weight = 1.0 + saturation * 4.0 + (1.0 - kotlin.math.abs(brightness - 0.55f)) * 2.0
                buckets.getOrPut(key, ::ColorBucket).add(red, green, blue, weight)
            }
        }
        val winner = buckets.values.maxByOrNull(ColorBucket::score) ?: return null
        return 0xFF000000L or
            (winner.red.toLong() shl 16) or
            (winner.green.toLong() shl 8) or
            winner.blue.toLong()
    }

    private class ColorBucket {
        private var weightedRed = 0.0
        private var weightedGreen = 0.0
        private var weightedBlue = 0.0
        private var totalWeight = 0.0
        var score = 0.0
            private set

        val red: Int get() = (weightedRed / totalWeight).toInt().coerceIn(0, 255)
        val green: Int get() = (weightedGreen / totalWeight).toInt().coerceIn(0, 255)
        val blue: Int get() = (weightedBlue / totalWeight).toInt().coerceIn(0, 255)

        fun add(red: Int, green: Int, blue: Int, weight: Double) {
            weightedRed += red * weight
            weightedGreen += green * weight
            weightedBlue += blue * weight
            totalWeight += weight
            score += weight
        }
    }

    private companion object {
        const val CACHE_SIZE = 96
        const val SAMPLE_EDGE = 64
    }
}
