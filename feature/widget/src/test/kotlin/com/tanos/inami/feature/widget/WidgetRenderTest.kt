package com.tanos.inami.feature.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.model.ArtSide
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.feature.widget.studio.StylePreviewWidget
import com.tanos.inami.feature.widget.studio.typicalSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderTest {

    @Test
    fun everyPresetInflatesWithSampleSong() = assertAllRender { SampleSnapshot }

    @Test
    fun everyLayoutAndArrangementFitsThinPhones() {
        val cases = WidgetLayout.entries.flatMap { layout ->
            val positions = layout.controlPositions.ifEmpty { listOf(null) }
            val sides = if (layout.flipsArt) ArtSide.entries else listOf(null)
            positions.flatMap { position ->
                sides.flatMap { side ->
                    thinSizes.getValue(layout.family).map { size ->
                        WidgetPresets.defaultFor(layout).copy(controlsPosition = position, artSide = side) to size
                    }
                }
            }
        }
        assertAllRender(cases) { SampleSnapshot }
    }

    @Test
    fun everyPresetInflatesWithRealCoverInDarkMode() {
        RuntimeEnvironment.setQualifiers("+night")
        assertAllRender { context ->
            val cover = File(context.cacheDir, "cover.png")
            val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366AA.toInt()) }
            cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            SampleSnapshot.copy(artworkUri = Uri.fromFile(cover).toString(), artSeed = 0xFF3366AA, isBuffering = true)
        }
    }

    @Test
    fun dumpsEveryPresetAsPng() = runBlocking {
        RuntimeEnvironment.setQualifiers("+xhdpi")
        val context: Context = RuntimeEnvironment.getApplication()
        val artwork = WidgetArtwork(context, ImageLoader(context), Dispatchers.IO)
        val density = context.resources.displayMetrics.density
        val outDir = File(System.getProperty("inami.widget.screens") ?: "build/widget-screenshots").apply { mkdirs() }
        val snapshot = SampleSnapshot
        val rendered = WidgetPresets.all.map { style ->
            async(Dispatchers.Default) {
                style to runCatching { StylePreviewWidget(style, snapshot, artwork).render(context, style.layout.family.typicalSize()) }
            }
        }.awaitAll()
        val shots = rendered.map { (style, result) -> draw(context, style, result.getOrThrow(), density) }
        shots.forEachIndexed { index, shot ->
            val slot = "%02d_%s_%s".format(index + 1, shot.style.id.substringAfter("builtin:"), shot.style.layout.name.lowercase())
            val framed = Bitmap.createBitmap(shot.bitmap.width, shot.bitmap.height, Bitmap.Config.ARGB_8888)
            Canvas(framed).apply {
                drawBitmap(checker(shot.bitmap.width, shot.bitmap.height), 0f, 0f, null)
                drawBitmap(shot.bitmap, 0f, 0f, null)
            }
            framed.toFile(File(outDir, "$slot.png"))
        }
        contactSheet(shots, density).toFile(File(outDir, "contact-sheet.png"))
        println("Widget screenshots: ${shots.size} presets + contact-sheet.png in ${outDir.absolutePath}")
    }

    private fun draw(context: Context, style: WidgetStyle, views: android.widget.RemoteViews, density: Float): Shot {
        val size = style.layout.family.typicalSize()
        val width = (size.width.value * density).roundToInt()
        val height = (size.height.value * density).roundToInt()
        val parent = FrameLayout(context)
        parent.addView(views.apply(context, parent))
        parent.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        parent.draw(Canvas(bitmap))
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val visible = pixels.count { (it ushr 24) > 8 }
        assertTrue("${style.displayName()} rendered nothing", visible > pixels.size * 0.02f)
        return Shot(style, bitmap, size)
    }

    private fun contactSheet(shots: List<Shot>, density: Float): Bitmap {
        val pad = 18
        val labelHeight = 30
        val columns = 3
        val cellWidth = shots.maxOf { it.bitmap.width } + pad * 2
        val cellHeight = shots.maxOf { it.bitmap.height } + labelHeight + pad * 2
        val rows = (shots.size + columns - 1) / columns
        val sheet = Bitmap.createBitmap(cellWidth * columns, cellHeight * rows, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF111114.toInt())
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8E6F0.toInt()
            textSize = 17f * density
            typeface = Typeface.DEFAULT_BOLD
        }
        shots.forEachIndexed { index, shot ->
            val left = (index % columns) * cellWidth + pad
            val top = (index / columns) * cellHeight + pad
            canvas.save()
            canvas.translate(left.toFloat(), top.toFloat())
            canvas.drawBitmap(checker(shot.bitmap.width, shot.bitmap.height), 0f, 0f, null)
            canvas.drawBitmap(shot.bitmap, 0f, 0f, null)
            canvas.restore()
            val label = "${shot.style.displayName()}  ${shot.style.layout.name}  " +
                "${shot.size.width.value.roundToInt()}x${shot.size.height.value.roundToInt()}dp"
            canvas.drawText(label, left.toFloat(), top + shot.bitmap.height + 22f * density, text)
        }
        return sheet
    }

    private fun checker(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        val square = 16
        for (y in 0 until height step square) {
            for (x in 0 until width step square) {
                paint.color = if ((x / square + y / square) % 2 == 0) 0xFF2A2A30.toInt() else 0xFF3A3A42.toInt()
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + square).toFloat(), (y + square).toFloat(), paint)
            }
        }
        return bitmap
    }

    private fun Bitmap.toFile(file: File) {
        file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private data class Shot(val style: WidgetStyle, val bitmap: Bitmap, val size: DpSize)

    private fun assertAllRender(snapshotFor: (Context) -> NowPlayingSnapshot) =
        assertAllRender(WidgetPresets.all.map { it to it.layout.family.typicalSize() }, snapshotFor)

    private fun assertAllRender(cases: List<Pair<WidgetStyle, DpSize>>, snapshotFor: (Context) -> NowPlayingSnapshot) = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val artwork = WidgetArtwork(context, ImageLoader(context), Dispatchers.IO)
        val density = context.resources.displayMetrics.density
        val failures = mutableListOf<String>()
        val snapshot = snapshotFor(context)
        val rendered = cases.map { (style, size) ->
            async(Dispatchers.Default) {
                runCatching { StylePreviewWidget(style, snapshot, artwork).render(context, size) }
            }
        }.awaitAll()
        cases.zip(rendered).forEach { (case, result) ->
            val (style, size) = case
            val label = "${style.id.take(8)} ${style.layout} ${style.controls()} ${style.art()} ${size.width.value.roundToInt()}x${size.height.value.roundToInt()}"
            try {
                val views = result.getOrThrow()
                val parent = FrameLayout(context)
                val inflated = views.apply(context, parent)
                parent.addView(inflated)
                val width = (size.width.value * density).roundToInt()
                val height = (size.height.value * density).roundToInt()
                parent.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                parent.layout(0, 0, width, height)
                parent.texts().filter { it.text.isNotEmpty() && it.visibility == View.VISIBLE && it.width < 8 * density }.forEach {
                    failures += "$label: text '${it.text}' collapsed to ${it.width}px"
                }
                parent.views().filter { it.contentDescription?.toString() in CONTROL_LABELS && it.visibility == View.VISIBLE }.forEach { control ->
                    val bounds = Rect().also { control.getGlobalVisibleRect(it) }
                    if (control.width < 12 * density || control.height < 12 * density || bounds.width() < control.width / 2) {
                        failures += "$label: control '${control.contentDescription}' squeezed to ${control.width}x${control.height}px"
                    }
                }
            } catch (error: Throwable) {
                failures += "$label: ${error::class.simpleName}: ${error.message}\n    " +
                    error.stackTrace.take(6).joinToString("\n    ")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun View.views(): List<View> = if (this is ViewGroup) listOf(this) + (0 until childCount).flatMap { getChildAt(it).views() } else listOf(this)

    private fun View.texts(): List<TextView> = when (this) {
        is TextView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> emptyList()
    }

    private companion object {
        val CONTROL_LABELS = setOf("Previous", "Next", "Play", "Pause")

        /** Narrow launcher grids (about 320-360 dp wide screens) and the smallest resize steps. */
        val thinSizes = mapOf(
            WidgetFamily.SQUARE to listOf(DpSize(110.dp, 110.dp), DpSize(140.dp, 150.dp)),
            WidgetFamily.WIDE to listOf(DpSize(250.dp, 64.dp), DpSize(300.dp, 140.dp)),
            WidgetFamily.LARGE to listOf(DpSize(250.dp, 120.dp), DpSize(310.dp, 225.dp)),
            WidgetFamily.TALL to listOf(DpSize(250.dp, 200.dp)),
        )
    }
}
