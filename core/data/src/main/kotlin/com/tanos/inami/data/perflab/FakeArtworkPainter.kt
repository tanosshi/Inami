package com.tanos.inami.data.perflab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import kotlin.random.Random

/**
 * Paints varied, photo-sized covers (gradients, shapes, grain and a big glyph) so decode, palette and blur costs match
 * real artwork instead of flat colours. One painter per worker thread; the bitmap is reused for every image.
 */
internal class FakeArtworkPainter(private val sizePx: Int) {
    private val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    fun paint(seed: Long, label: String, round: Boolean, target: File) {
        val random = Random(seed)
        val size = sizePx.toFloat()
        val hue = random.nextFloat() * 360f
        val start = hsv(hue, 0.55f + random.nextFloat() * 0.4f, 0.35f + random.nextFloat() * 0.6f)
        val end = hsv((hue + 40f + random.nextFloat() * 160f) % 360f, 0.5f + random.nextFloat() * 0.5f, 0.2f + random.nextFloat() * 0.7f)

        paint.shader = if (round) {
            RadialGradient(size * 0.5f, size * 0.4f, size * 0.75f, start, end, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, size * random.nextFloat(), size, start, end, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, size, size, paint)
        paint.shader = null

        repeat(3 + random.nextInt(6)) {
            paint.color = hsv(random.nextFloat() * 360f, random.nextFloat(), 0.4f + random.nextFloat() * 0.6f)
            paint.alpha = 40 + random.nextInt(150)
            val x = random.nextFloat() * size
            val y = random.nextFloat() * size
            val extent = size * (0.08f + random.nextFloat() * 0.45f)
            when (random.nextInt(3)) {
                0 -> canvas.drawCircle(x, y, extent, paint)
                1 -> {
                    canvas.save()
                    canvas.rotate(random.nextFloat() * 90f, x, y)
                    canvas.drawRect(x - extent, y - extent / 3f, x + extent, y + extent / 3f, paint)
                    canvas.restore()
                }
                else -> {
                    paint.strokeWidth = size * (0.005f + random.nextFloat() * 0.03f)
                    canvas.drawLine(x, 0f, random.nextFloat() * size, size, paint)
                }
            }
        }

        // Grain keeps JPEG sizes close to real photos; flat images would compress to almost nothing.
        paint.alpha = 255
        val grain = (size * size / 90f).toInt()
        repeat(grain) {
            paint.color = if (random.nextBoolean()) 0x22FFFFFF else 0x22000000
            canvas.drawPoint(random.nextFloat() * size, random.nextFloat() * size, paint)
        }

        val glyph = label.trim().firstOrNull()?.uppercase() ?: "?"
        textPaint.color = if (random.nextBoolean()) Color.WHITE else Color.argb(220, 20, 20, 24)
        textPaint.textSize = size * (0.3f + random.nextFloat() * 0.25f)
        canvas.drawText(glyph, size * 0.5f, size * 0.5f - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)

        target.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }

    fun release() = bitmap.recycle()

    private fun hsv(hue: Float, saturation: Float, value: Float): Int =
        Color.HSVToColor(floatArrayOf(hue, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))

    private companion object {
        const val JPEG_QUALITY = 86
    }
}
