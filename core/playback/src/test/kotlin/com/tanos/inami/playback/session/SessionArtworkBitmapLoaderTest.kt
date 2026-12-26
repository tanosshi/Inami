package com.tanos.inami.playback.session

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionArtworkBitmapLoaderTest {
    private val loader = SessionArtworkBitmapLoader(ApplicationProvider.getApplicationContext())

    @After
    fun tearDown() = loader.release()

    @Test
    fun largeCoverIsScaledToExactLimitKeepingAspect() {
        val bitmap = loader.decodeBitmap(png(1200, 800)).get(5, TimeUnit.SECONDS)
        assertEquals(512, bitmap.width)
        assertEquals(341, bitmap.height)
    }

    @Test
    fun smallCoverKeepsItsSize() {
        val bitmap = loader.decodeBitmap(png(300, 300)).get(5, TimeUnit.SECONDS)
        assertEquals(300, bitmap.width)
        assertEquals(300, bitmap.height)
    }

    @Test
    fun repeatedDataReusesTheLoad() {
        val data = png(640, 640)
        assertSame(loader.decodeBitmap(data), loader.decodeBitmap(data.copyOf()))
    }

    @Test
    fun prefetchedUriIsServedFromCache() {
        val file = File.createTempFile("cover", ".png").apply {
            writeBytes(png(2048, 2048))
            deleteOnExit()
        }
        val uri = Uri.fromFile(file)
        loader.prefetch(MediaMetadata.Builder().setArtworkUri(uri).build())
        val first = loader.loadBitmap(uri)
        assertSame(first, loader.loadBitmapFromMetadata(MediaMetadata.Builder().setArtworkUri(uri).build()))
        assertEquals(512, first.get(5, TimeUnit.SECONDS).width)
    }

    @Test
    fun sessionAddressResolvesToTheCachedCover() {
        val file = File.createTempFile("cover", ".png").apply {
            writeBytes(png(64, 64))
            deleteOnExit()
        }
        val uri = Uri.fromFile(file)
        val first = loader.loadBitmap(uri)
        val wrapped = SessionArtworkUri.wrap(uri)
        assertEquals(uri, SessionArtworkUri.unwrap(wrapped))
        assertSame(first, loader.loadBitmap(wrapped))
    }

    @Test
    fun aCoverFromTheAppsImageCacheIsLeftUsable() {
        val shownInTheApp = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
        SessionArtworkSchemes.register("test-cover") { shownInTheApp }
        val scaled = loader.loadBitmap(Uri.parse("test-cover://1")).get(5, TimeUnit.SECONDS)
        assertEquals(512, scaled.width)
        assertFalse(shownInTheApp.isRecycled)
    }

    @Test
    fun failedLoadIsRetried() {
        val uri = Uri.fromFile(File("/missing/cover.png"))
        val failed = loader.loadBitmap(uri)
        val error = runCatching { failed.get(5, TimeUnit.SECONDS) }.exceptionOrNull()
        assertTrue(error is ExecutionException)
        assertNotSame(failed, loader.loadBitmap(uri))
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }
}
