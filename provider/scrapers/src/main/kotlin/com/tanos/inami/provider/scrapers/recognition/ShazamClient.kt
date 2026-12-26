package com.tanos.inami.provider.scrapers.recognition

import com.tanos.inami.data.recognition.HeardClip
import com.tanos.inami.data.recognition.RecognizedSong
import com.tanos.inami.network.http.BoundedRetryInterceptor
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject

internal class ShazamMatch(
    val key: String,
    val song: RecognizedSong,
    /** Its pitch fits the recording. A wrong song on a noisy clip is usually off, but so is a DJ's sped-up one. */
    val fits: Boolean,
    /** How many recordings of the song matched. */
    val recordings: Int,
)

internal class ShazamException(val status: Int) : IOException("Shazam answered HTTP $status")

internal fun interface FingerprintLookup {
    /** Null when nothing matches. */
    suspend fun lookUp(clip: HeardClip): ShazamMatch?
}

/**
 * The lookup Shazam's Android app uses; there is no public one. Sends the fingerprint, its length and the time.
 * Language and country are fixed, so names come back the same everywhere and nothing about the person is sent.
 */
internal class ShazamClient(client: OkHttpClient) : FingerprintLookup {
    // Someone is waiting, and Shazam blocks quick repeats: asking again is up to them.
    private val http = client.newBuilder()
        .apply { interceptors().removeAll { it is BoundedRetryInterceptor } }
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    override suspend fun lookUp(clip: HeardClip): ShazamMatch? = runInterruptible(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val signature = JSONObject().put("samplems", clip.durationMs).put("timestamp", now).put("uri", clip.fingerprint)
        val body = JSONObject().put("signature", signature).put("timestamp", now).toString()
        val request = Request.Builder()
            .url("$ENDPOINT/${UUID.randomUUID().toString().uppercase()}/${UUID.randomUUID()}?$OPTIONS")
            .post(body.toRequestBody(JSON))
            .build()
        http.newCall(request).execute().use { response ->
            when {
                response.code == 404 || response.code == 204 -> null
                !response.isSuccessful -> throw ShazamException(response.code)
                else -> parseShazamMatch(response.body?.string().orEmpty())
            }
        }
    }

    private companion object {
        const val ENDPOINT = "https://amp.shazam.com/discovery/v5/en/US/android/-/tag"
        const val OPTIONS = "sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"
        const val CALL_TIMEOUT_SECONDS = 15L
        val JSON = "application/json".toMediaType()
    }
}

internal fun parseShazamMatch(json: String): ShazamMatch? {
    val root = try {
        JSONObject(json)
    } catch (error: JSONException) {
        throw IOException("Shazam's answer can't be read", error)
    }
    val track = root.optJSONObject("track") ?: return null
    val title = track.text("title") ?: return null
    val matches = root.optJSONArray("matches")
    val images = track.optJSONObject("images")
    return ShazamMatch(
        key = track.text("key") ?: title,
        song = RecognizedSong(
            title = title,
            artist = track.text("subtitle").orEmpty(),
            album = track.songDetail("Album"),
            artworkUrl = images?.text("coverarthq") ?: images?.text("coverart"),
            pageUrl = track.text("url")?.takeIf { it.startsWith("https://www.shazam.com/") },
        ),
        fits = matches?.optJSONObject(0)?.optDouble("frequencyskew", 1.0)?.let { abs(it) < MAX_PITCH_SKEW } == true,
        recordings = matches?.length() ?: 0,
    )
}

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).trim().ifEmpty { null }

private fun JSONObject.songDetail(name: String): String? {
    val sections = optJSONArray("sections") ?: return null
    for (index in 0 until sections.length()) {
        val details = sections.optJSONObject(index)?.takeIf { it.text("type") == "SONG" }?.optJSONArray("metadata") ?: continue
        for (position in 0 until details.length()) {
            val detail = details.optJSONObject(position) ?: continue
            if (detail.text("title") == name) return detail.text("text")
        }
    }
    return null
}

/** Measured on clear and noisy clips: right answers stayed under 0.0004, wrong ones were above 0.0015. */
private const val MAX_PITCH_SKEW = 0.001
