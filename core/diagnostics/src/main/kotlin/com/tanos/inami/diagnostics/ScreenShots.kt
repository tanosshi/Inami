package com.tanos.inami.diagnostics

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Small pictures of the app itself, never of another app. Sign-in pages and password fields are left out. */
internal class ScreenShots(private val directory: () -> File?) {
    private val thread = HandlerThread("InamiScreenShots", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val worker = Handler(thread.looper)
    private var lastAtMs = 0L

    private class Layer(val picture: Bitmap, val left: Float, val top: Float) {
        @Volatile var ready = false
    }

    /** Main thread. [done] gets the picture, or null when there is none, on a background thread. */
    fun take(activity: Activity, reason: String, always: Boolean = false, done: (File?) -> Unit = {}) {
        val now = SystemClock.elapsedRealtime()
        if (!always && now - lastAtMs < MIN_GAP_MS) return done(null)
        val windows = ScreenReader.windows(activity)
        val base = windows.first()
        if (base.width == 0 || base.height == 0) return done(null)
        if (windows.any(ScreenReader::isPrivate)) {
            PerfDiagnostics.event("screenshot") { "reason=${PerfDiagnostics.quote(reason)} skipped=private" }
            return done(null)
        }
        lastAtMs = now
        val scale = WIDTH.toFloat() / minOf(base.width, base.height)
        val origin = placeOf(base)
        val layers = windows.map { view ->
            val place = placeOf(view)
            Layer(
                Bitmap.createBitmap((view.width * scale).toInt().coerceAtLeast(1), (view.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888),
                (place[0] - origin[0]) * scale,
                (place[1] - origin[1]) * scale,
            )
        }
        val wall = System.currentTimeMillis()
        val waiting = AtomicInteger(layers.size)
        layers.forEachIndexed { index, layer ->
            val finish = { copied: Boolean ->
                layer.ready = copied
                if (waiting.decrementAndGet() == 0) worker.post { done(save(layers, wall, reason)) }
            }
            runCatching { copy(activity, windows[index], index == 0, layer.picture, finish) }.onFailure { finish(false) }
        }
    }

    private fun copy(activity: Activity, view: View, isBase: Boolean, into: Bitmap, finish: (Boolean) -> Unit) {
        if (!isBase && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val request = PixelCopy.Request.Builder.ofWindow(view).setDestinationBitmap(into).build()
            PixelCopy.request(request, worker::post) { finish(it.status == PixelCopy.SUCCESS) }
            return
        }
        val window = if (isBase) activity.window else ScreenReader.dialogWindow(view)
        if (window == null) finish(false) else PixelCopy.request(window, into, { finish(it == PixelCopy.SUCCESS) }, worker)
    }

    private fun save(layers: List<Layer>, wall: Long, reason: String): File? {
        val base = layers.first()
        return try {
            val directory = directory()
            if (!base.ready || directory == null) return null
            val canvas = Canvas(base.picture)
            layers.drop(1).filter { it.ready }.forEach { canvas.drawBitmap(it.picture, it.left, it.top, null) }
            directory.mkdirs()
            val file = File(directory, "$wall-${reason.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)}.webp")
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            file.outputStream().use { base.picture.compress(format, QUALITY, it) }
            PerfDiagnostics.event("screenshot") { "reason=${PerfDiagnostics.quote(reason)} image=${file.name}" }
            trimPictures(directory, BUDGET_BYTES)
            file
        } catch (_: Exception) {
            null
        } finally {
            layers.forEach { it.picture.recycle() }
        }
    }

    private fun placeOf(view: View): IntArray = IntArray(2).also(view::getLocationOnScreen)

    companion object {
        private const val WIDTH = 480
        private const val QUALITY = 60
        private const val MIN_GAP_MS = 700L
        private const val BUDGET_BYTES = 160L * 1024 * 1024
    }
}

internal fun trimPictures(directory: File, budgetBytes: Long) {
    val pictures = directory.listFiles().orEmpty().sortedBy { it.name }
    var total = pictures.sumOf(File::length)
    for (old in pictures) {
        if (total <= budgetBytes) return
        total -= old.length()
        old.delete()
    }
}
