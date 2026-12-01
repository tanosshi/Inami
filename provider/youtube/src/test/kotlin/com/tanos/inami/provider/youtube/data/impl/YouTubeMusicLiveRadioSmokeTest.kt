package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.internal.youtubeVideoId
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.model.YouTubeRecommendationMode
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class YouTubeMusicLiveRadioSmokeTest {
    @Test
    fun `anonymous HALCALI radio smoke`() {
        assumeTrue(
            "Set INAMI_LIVE_RECOMMENDATION_TEST=1 to run the live provider smoke test.",
            System.getenv("INAMI_LIVE_RECOMMENDATION_TEST") == "1" ||
                System.getProperty("INAMI_LIVE_RECOMMENDATION_TEST") == "1",
        )
        val id = "j1DnOm0DdQU"
        assertEquals(id, youtubeVideoId("https://music.youtube.com/watch?v=$id"))
        assertEquals(id, youtubeVideoId("https://www.youtube.com/watch?v=$id"))

        val requests = AtomicInteger()
        val client = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                requests.incrementAndGet()
                chain.proceed(chain.request())
            }
            .build()
        val payload = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", webRemixVersion())
                    put("hl", "en")
                })
                put("user", buildJsonObject {})
            })
            buildRadioBody(id).forEach { (key, value) -> put(key, value) }
        }
        val request = Request.Builder()
            .url(
                "https://music.youtube.com/youtubei/v1/next?alt=json&key=" +
                    YOUTUBE_MUSIC_INNERTUBE_API_KEY,
            )
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .build()

        assertNull(request.header("Cookie"))
        assertNull(request.header("Authorization"))
        val responseText = client.newCall(request).execute().use { response ->
            assertTrue("YouTube Music HTTP ${response.code}", response.isSuccessful)
            response.body?.string().orEmpty()
        }
        val page = YouTubeMusicParser.parseRadioPage(
            root = Json { ignoreUnknownKeys = true }.parseToJsonElement(responseText),
            mode = YouTubeRecommendationMode.ANONYMOUS,
            requestedPlaylistId = radioPlaylistId(id),
            limit = 25,
        )
        val accepted = page.candidates
            .filter { it.remoteId != id && it.remoteId.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.remoteId }
        assertTrue("Expected at least 10 anonymous radio candidates", accepted.size >= 10)
        assertEquals(1, requests.get())
        assertEquals(5, accepted.take(5).size)

        val report = buildString {
            appendLine("seed=$id")
            appendLine("mode=anonymous")
            appendLine("requests=${requests.get()}")
            appendLine("fallback=false")
            accepted.take(15).forEachIndexed { index, candidate ->
                appendLine(
                    "${index + 1}\t${candidate.title}\t${candidate.artists.joinToString()}\t" +
                        "${candidate.remoteId}\tYouTube Music\tfalse",
                )
            }
        }
        File("build/reports/song-radio-live.txt").apply {
            parentFile?.mkdirs()
            writeText(report)
        }
    }
}
