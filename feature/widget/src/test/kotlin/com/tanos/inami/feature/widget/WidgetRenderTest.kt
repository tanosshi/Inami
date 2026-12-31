package com.tanos.inami.feature.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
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
import com.tanos.inami.feature.widget.render.WidgetFitAudit
import com.tanos.inami.feature.widget.render.WidgetSizeMatrix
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
import com.tanos.inami.feature.widget.glance.DirectWidgetRenderer
import org.junit.After
import org.junit.Before

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderTest {
    private val renderTimeoutMs = DirectWidgetRenderer.renderTimeoutMs

    @Before
    fun allowABusyComputer() {
        DirectWidgetRenderer.renderTimeoutMs = 60_000L
    }

    @After
    fun restoreTimeout() {
        DirectWidgetRenderer.renderTimeoutMs = renderTimeoutMs
    }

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
    fun everyPresetFitsEverySizeLight() = assertFitsMatrix()

    @Test
    fun everyPresetFitsEverySizeDarkLargeFont() {
        RuntimeEnvironment.setQualifiers("+night")
        RuntimeEnvironment.setFontScale(1.3f)
        assertFitsMatrix()
    }

    private fun assertFitsMatrix() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val artwork = WidgetArtwork(context, ImageLoader(context), Dispatchers.IO)
        val density = context.resources.displayMetrics.density
        val cases = listOf("sample" to SampleSnapshot, "long" to LongSnapshot).flatMap { snapshot ->
            WidgetPresets.all.flatMap { style -> WidgetSizeMatrix.sizesFor(style.layout.family).map { Triple(snapshot, style, it) } }
        }
        val rendered = cases.map { (snapshot, style, case) ->
            async(Dispatchers.Default) { runCatching { StylePreviewWidget(style, snapshot.second, artwork).render(context, case.size) } }
        }.awaitAll()
        val failures = cases.zip(rendered).flatMap { (case, result) ->
            val (snapshot, style, size) = case
            val label = "${style.displayName()} @${size.label} ${snapshot.first}"
            result.fold(
                onSuccess = { views -> WidgetFitAudit.audit(layoutAt(context, views, size.size, density), density).filter { it.failure }.map { "$label: $it" } },
                onFailure = { listOf("$label: ${it::class.simpleName}: ${it.message}") },
            )
        }
        assertTrue("${failures.size} fit failures\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun layoutAt(context: Context, views: android.widget.RemoteViews, size: DpSize, density: Float): FrameLayout {
        val width = (size.width.value * density).roundToInt()
        val height = (size.height.value * density).roundToInt()
        val parent = FrameLayout(context)
        parent.addView(views.apply(context, parent))
        parent.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, width, height)
        return parent
    }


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

        val LongSnapshot = SampleSnapshot.copy(
            title = "Factory Must Grow (Extended Version) Remastered 2024",
            artist = "The Very Long Named Orchestra and Friends",
            album = "Collected Works, Volume Twelve",
            positionMs = 3_725_000L,
            durationMs = 4_312_000L,
        )

        /** Narrow launcher grids (about 320-360 dp wide screens) and the smallest resize steps. */
        val thinSizes = mapOf(
            WidgetFamily.SQUARE to listOf(DpSize(110.dp, 110.dp), DpSize(140.dp, 150.dp)),
            WidgetFamily.WIDE to listOf(DpSize(250.dp, 64.dp), DpSize(300.dp, 140.dp)),
            WidgetFamily.LARGE to listOf(DpSize(250.dp, 120.dp), DpSize(310.dp, 225.dp)),
            WidgetFamily.TALL to listOf(DpSize(250.dp, 200.dp)),
        )
    }
}
