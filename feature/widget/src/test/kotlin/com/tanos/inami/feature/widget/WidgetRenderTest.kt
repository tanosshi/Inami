package com.tanos.inami.feature.widget

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import coil3.ImageLoader
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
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
    fun everyPresetInflatesWithRealCoverInDarkMode() {
        RuntimeEnvironment.setQualifiers("+night")
        assertAllRender { context ->
            val cover = File(context.cacheDir, "cover.png")
            val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366AA.toInt()) }
            cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            SampleSnapshot.copy(artworkUri = Uri.fromFile(cover).toString(), artSeed = 0xFF3366AA, isBuffering = true)
        }
    }

    private fun assertAllRender(snapshotFor: (Context) -> NowPlayingSnapshot) = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val artwork = WidgetArtwork(context, ImageLoader(context), Dispatchers.IO)
        val density = context.resources.displayMetrics.density
        val failures = mutableListOf<String>()
        val snapshot = snapshotFor(context)
        val rendered = WidgetPresets.all.map { style ->
            async(Dispatchers.Default) {
                runCatching { StylePreviewWidget(style, snapshot, artwork).render(context, style.layout.family.typicalSize()) }
            }
        }.awaitAll()
        WidgetPresets.all.zip(rendered).forEach { (style, result) ->
            val size = style.layout.family.typicalSize()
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
                    failures += "${style.id}: text '${it.text}' collapsed to ${it.width}px"
                }
            } catch (error: Throwable) {
                failures += "${style.id}: ${error::class.simpleName}: ${error.message}\n    " +
                    error.stackTrace.take(6).joinToString("\n    ")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun View.texts(): List<TextView> = when (this) {
        is TextView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        else -> emptyList()
    }
}
