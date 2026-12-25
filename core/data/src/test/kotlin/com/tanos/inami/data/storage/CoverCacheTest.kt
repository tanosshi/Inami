package com.tanos.inami.data.storage

import android.app.Application
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.tanos.inami.data.metadata.ArtworkDiskCache
import com.tanos.inami.data.metadata.DataSaverImageInterceptor
import com.tanos.inami.data.metadata.evenWhenSavingData
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.network.http.NetworkAccessPolicy
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class CoverCacheTest {
    private val context = RuntimeEnvironment.getApplication()
    private val policy = NetworkAccessPolicy()
    private val cache = ArtworkDiskCache(context)
    private var downloads = 0

    private val picture = ByteArrayOutputStream().also {
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private val client = OkHttpClient.Builder().addNetworkInterceptor { error("no real network in tests") }
        .addInterceptor { chain ->
            // Answers like OkHttp does: a request that may only use a cache never reaches the network.
            if (chain.request().cacheControl.onlyIfCached) return@addInterceptor chain.proceed(chain.request())
            downloads++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(picture.toResponseBody("image/png".toMediaType())).build()
        }
        .build()

    private val loader = ImageLoader.Builder(context)
        .components {
            add(DataSaverImageInterceptor(policy))
            add(OkHttpNetworkFetcherFactory(callFactory = { client }))
        }
        .diskCache(cache)
        .memoryCache(null)
        .build()

    private fun load(url: String, needed: Boolean = false) = runBlocking {
        loader.execute(ImageRequest.Builder(context).data(url).apply { if (needed) evenWhenSavingData() }.build())
    }

    @Test
    fun `while data is saved a seen cover shows and a new one waits`() {
        assertNull((load(SEEN) as? ErrorResult)?.throwable)
        policy.isSavingData = true

        assertTrue("already on the phone", load(SEEN) is SuccessResult)
        assertTrue("not fetched", load(NEW) is ErrorResult)
        assertEquals(1, downloads)

        assertTrue("part of what was asked for", load(NEW, needed = true) is SuccessResult)
        assertEquals(2, downloads)
    }

    @Test
    fun `a smaller limit drops the oldest covers and survives a restart`() {
        val mb = 1024 * 1024
        repeat(4) { index -> cache.put("cover$index", ByteArray(mb)) }
        cache.openSnapshot("cover0")!!.close()

        cache.resize(2L * mb + 1_024)

        assertNotNull("used last", cache.openSnapshot("cover0")?.also { it.close() })
        assertNull("used longest ago", cache.openSnapshot("cover1"))
        assertTrue(cache.size <= 2L * mb + 1_024)
        cache.shutdown()
        assertEquals(2L * mb + 1_024, ArtworkDiskCache(context).maxSize)
    }

    @Test
    fun `starts with the default limit`() {
        assertEquals(CacheLimits().coverBytes, cache.maxSize)
    }

    private fun ArtworkDiskCache.put(key: String, bytes: ByteArray) {
        val editor = openEditor(key)!!
        fileSystem.write(editor.metadata) { writeUtf8("") }
        fileSystem.write(editor.data) { write(bytes) }
        editor.commit()
    }

    private companion object {
        const val SEEN = "https://covers.example/seen.png"
        const val NEW = "https://covers.example/new.png"
    }
}
