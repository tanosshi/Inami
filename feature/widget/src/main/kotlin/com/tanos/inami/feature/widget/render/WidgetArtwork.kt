package com.tanos.inami.feature.widget.render

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.LruCache
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.onMemoryPressure
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Singleton
class WidgetArtwork @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val bases = LruCache<String, Bitmap>(BASE_CACHE_ENTRIES)
    /** When a cover that failed may be tried again; an online one can come back with the connection. */
    private val retryAt = LruCache<String, Long>(BASE_CACHE_ENTRIES * 4)
    private val derived = object : LruCache<String, Bitmap>(DERIVED_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    init {
        // Widgets still draw while the app is hidden, so their bitmaps are only dropped once the process is cached.
        context.onMemoryPressure(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            derived.evictAll()
            bases.evictAll()
        }
    }

    val sample: Bitmap by lazy { drawSample() }

    fun peek(uri: String?): Bitmap? = if (uri.isNullOrBlank()) null else bases[uri]

    fun isMissing(uri: String?): Boolean = uri.isNullOrBlank() || failedLately(uri)

    private fun failedLately(uri: String): Boolean = retryAt[uri]?.let { SystemClock.elapsedRealtime() < it } == true

    private fun markFailed(uri: String) {
        val online = uri.startsWith("http", ignoreCase = true) || com.tanos.inami.common.MusicServerUris.isServer(uri)
        retryAt.put(uri, if (online) SystemClock.elapsedRealtime() + ONLINE_RETRY_MS else Long.MAX_VALUE)
    }

    suspend fun load(uri: String?): Bitmap? {
        if (uri.isNullOrBlank()) return null
        bases[uri]?.let { return it }
        if (failedLately(uri)) return null
        return withContext(ioDispatcher) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(uri)
                    .size(Size(BASE_PX, BASE_PX))
                    .allowHardware(false)
                    .build()
                val bitmap = (imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
                    ?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
                if (bitmap == null) markFailed(uri) else bases.put(uri, bitmap)
                bitmap
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                markFailed(uri)
                null
            }
        }
    }

    internal fun shaped(source: Bitmap, sourceKey: String, shape: ShapeSpec, width: Int, height: Int): Bitmap =
        cached("shape|$sourceKey|$shape|$width|$height") {
            val output = createBitmap(width.atLeast1(), height.atLeast1())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = centerCropShader(source, width.toFloat(), height.toFloat())
            }
            Canvas(output).drawPath(shape.path(width.toFloat(), height.toFloat()), paint)
            output
        }

    /** A tiny pre-blurred copy; the launcher scales it up, which finishes the blur for free. */
    fun blurred(source: Bitmap, sourceKey: String, aspect: Float): Bitmap = cached("blur|$sourceKey|${(aspect * 100).roundToInt()}") {
        val width = if (aspect >= 1f) BLUR_PX else (BLUR_PX * aspect).roundToInt().coerceAtLeast(8)
        val height = if (aspect >= 1f) (BLUR_PX / aspect).roundToInt().coerceAtLeast(8) else BLUR_PX
        val small = createBitmap(width, height)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = centerCropShader(source, width.toFloat(), height.toFloat()) }
        Canvas(small).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        boxBlur(small, radius = 3, passes = 3)
        small
    }

    internal fun mask(shape: ShapeSpec, width: Int, height: Int, color: Int = Color.WHITE): Bitmap = cached("mask|$shape|$width|$height|$color") {
        val output = createBitmap(width.atLeast1(), height.atLeast1())
        Canvas(output).drawPath(shape.path(width.toFloat(), height.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color })
        output
    }

    fun vinyl(source: Bitmap, sourceKey: String, size: Int): Bitmap = cached("vinyl|$sourceKey|$size") {
        val output = createBitmap(size.atLeast1(), size.atLeast1())
        val canvas = Canvas(output)
        val center = size / 2f
        val radius = center
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFF111114.toInt()
        canvas.drawCircle(center, center, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, size / 260f)
        var groove = radius * 0.94f
        var alternate = false
        while (groove > radius * 0.46f) {
            paint.color = if (alternate) 0x22FFFFFF else 0x14FFFFFF
            canvas.drawCircle(center, center, groove, paint)
            groove -= size / 70f
            alternate = !alternate
        }
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(center * 0.6f, center * 0.5f, radius, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(center, center, radius, paint)
        paint.shader = null
        val labelSize = (size * 0.42f).roundToInt()
        val label = shaped(source, sourceKey, ShapeSpec.Oval, labelSize, labelSize)
        canvas.drawBitmap(label, center - labelSize / 2f, center - labelSize / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        paint.color = 0xFF111114.toInt()
        canvas.drawCircle(center, center, size * 0.025f, paint)
        output
    }

    fun tilted(source: Bitmap, sourceKey: String, size: Int, cornerPx: Float): Bitmap = cached("tilt|$sourceKey|$size|$cornerPx") {
        val output = createBitmap(size.atLeast1(), size.atLeast1())
        val side = size / sqrt(2f)
        val offset = (size - side) / 2f
        val canvas = Canvas(output)
        canvas.rotate(45f, size / 2f, size / 2f)
        canvas.translate(offset, offset)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = centerCropShader(source, side, side) }
        canvas.drawRoundRect(0f, 0f, side, side, cornerPx, cornerPx, paint)
        output
    }

    fun cornerTriangle(size: Int, topLeft: Boolean): Bitmap = cached("tri|$size|$topLeft") {
        val output = createBitmap(size.atLeast1(), size.atLeast1())
        val s = size.toFloat()
        val path = Path().apply {
            if (topLeft) {
                moveTo(0f, 0f); lineTo(s, 0f); lineTo(0f, s)
            } else {
                moveTo(s, s); lineTo(0f, s); lineTo(s, 0f)
            }
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            pathEffect = CornerPathEffect(s * 0.22f)
        }
        Canvas(output).drawPath(path, paint)
        output
    }

    fun wave(width: Int, height: Int, progress: Float): Pair<Bitmap, Bitmap> {
        val step = (progress.coerceIn(0f, 1f) * WAVE_STEPS).roundToInt()
        val played = cached("wave|$width|$height|$step") { drawWave(width, height, step / WAVE_STEPS.toFloat(), played = true) }
        val remaining = cached("track|$width|$height|$step") { drawWave(width, height, step / WAVE_STEPS.toFloat(), played = false) }
        return played to remaining
    }

    private fun drawWave(width: Int, height: Int, progress: Float, played: Boolean): Bitmap {
        val output = createBitmap(width.atLeast1(), height.atLeast1())
        val h = height.toFloat()
        val stroke = h * 0.17f
        val thumb = h * 0.32f
        val mid = h / 2f
        val end = (thumb + (width - 2 * thumb) * progress.coerceIn(0f, 1f))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val amplitude = h * 0.16f
        val wavelength = h * 1.4f
        val wave = Path().apply {
            moveTo(stroke, mid)
            var x = stroke
            while (x <= end) {
                lineTo(x, mid + amplitude * sin((x / wavelength) * 2 * PI).toFloat())
                x += 2f
            }
        }
        val canvas = Canvas(output)
        if (played) {
            canvas.drawPath(wave, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(end, mid, thumb, paint)
        } else if (end + thumb * 1.6f < width - stroke) {
            canvas.drawLine(end + thumb * 1.6f, mid, width - stroke, mid, paint)
        }
        return output
    }

    fun gradient(top: Int, bottom: Int): Bitmap = cached("grad|$top|$bottom") {
        val output = createBitmap(4, GRADIENT_PX)
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 0f, GRADIENT_PX.toFloat(), top, bottom, Shader.TileMode.CLAMP) }
        Canvas(output).drawRect(0f, 0f, 4f, GRADIENT_PX.toFloat(), paint)
        output
    }

    fun fade(color: Int): Bitmap = gradient(color and 0x00FFFFFF, color)

    private inline fun cached(key: String, create: () -> Bitmap): Bitmap {
        derived[key]?.let { return it }
        return create().also { derived.put(key, it) }
    }

    private fun centerCropShader(source: Bitmap, width: Float, height: Float): BitmapShader {
        val scale = max(width / source.width, height / source.height)
        val dx = (width - source.width * scale) / 2f
        val dy = (height - source.height * scale) / 2f
        return BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(dx, dy) })
        }
    }

    private fun drawSample(): Bitmap {
        val size = SAMPLE_PX
        val output = createBitmap(size, size)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), 0xFFFF8A65.toInt(), 0xFF7E57C2.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = RadialGradient(size * 0.72f, size * 0.28f, size * 0.42f, 0xCCFFE082.toInt(), 0x00FFE082, Shader.TileMode.CLAMP)
        canvas.drawCircle(size * 0.72f, size * 0.28f, size * 0.42f, paint)
        paint.shader = null
        paint.color = 0x33FFFFFF
        canvas.drawCircle(size * 0.3f, size * 0.74f, size * 0.22f, paint)
        paint.color = 0x22000000
        canvas.drawCircle(size * 0.82f, size * 0.86f, size * 0.3f, paint)
        return output
    }

    private fun boxBlur(bitmap: Bitmap, radius: Int, passes: Int) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        val buffer = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(passes) {
            blurLine(pixels, buffer, width, height, radius, horizontal = true)
            blurLine(buffer, pixels, width, height, radius, horizontal = false)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun blurLine(input: IntArray, output: IntArray, width: Int, height: Int, radius: Int, horizontal: Boolean) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (i in -radius..radius) {
                val color = input[indexOf(line, i.coerceIn(0, length - 1), width, horizontal)]
                a += color ushr 24; r += (color shr 16) and 0xFF; g += (color shr 8) and 0xFF; b += color and 0xFF
            }
            for (i in 0 until length) {
                output[indexOf(line, i, width, horizontal)] = ((a / window) shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                val outColor = input[indexOf(line, (i - radius).coerceIn(0, length - 1), width, horizontal)]
                val inColor = input[indexOf(line, (i + radius + 1).coerceIn(0, length - 1), width, horizontal)]
                a += (inColor ushr 24) - (outColor ushr 24)
                r += ((inColor shr 16) and 0xFF) - ((outColor shr 16) and 0xFF)
                g += ((inColor shr 8) and 0xFF) - ((outColor shr 8) and 0xFF)
                b += (inColor and 0xFF) - (outColor and 0xFF)
            }
        }
    }

    private fun indexOf(line: Int, position: Int, width: Int, horizontal: Boolean): Int =
        if (horizontal) line * width + position else position * width + line

    private fun Int.atLeast1(): Int = max(1, this)

    companion object {
        private const val BASE_PX = 512
        private const val BLUR_PX = 40
        private const val SAMPLE_PX = 256
        private const val ONLINE_RETRY_MS = 10 * 60_000L
        private const val GRADIENT_PX = 64
        private const val WAVE_STEPS = 300
        private const val BASE_CACHE_ENTRIES = 6
        private const val DERIVED_CACHE_BYTES = 16 * 1024 * 1024

        fun cappedPx(dp: Float, density: Float, capPx: Int = 480): Int =
            min((dp * density).roundToInt(), capPx).coerceAtLeast(1)
    }
}

