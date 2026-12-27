package com.tanos.inami.data.discord

import android.util.Log
import com.tanos.inami.common.InamiConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Asks public image classifiers whether a cover is NSFW. None needs a key, and any of them can be down or out of free
 * checks, so they are asked in turn and the first answer counts.
 */
internal class NsfwCoverFilter(private val client: OkHttpClient, private val verdicts: CoverVerdicts) {

    private val services: List<Pair<String, suspend (String) -> Double?>> = listOf(
        "nsfw-categorize" to { url -> NsfwAnswers.categorize(get(CATEGORIZE.newBuilder().addQueryParameter("url", url).build().toString())) },
        "freepik" to { url -> NsfwAnswers.freepik(askSpace(FREEPIK_SPACE, url, "medium")) },
        "marqo" to { url -> NsfwAnswers.marqo(askSpace(MARQO_SPACE, url)) },
    )

    /** Null when no service could answer; that is never remembered, so the next play asks again. */
    suspend fun isNsfw(url: String): Boolean? {
        verdicts[url]?.let { return it }
        for ((name, ask) in services) {
            val score = try {
                withTimeoutOrNull(SERVICE_TIMEOUT_MS) { ask(url) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.d(TAG, "$name failed", error)
                null
            } ?: continue
            return (score > NSFW_ABOVE).also { verdicts[url] = it }
        }
        return null
    }

    /** Gradio answers in two steps: the question returns an event, and the event streams the result. */
    private suspend fun askSpace(space: String, url: String, vararg options: String): String {
        val question = buildJsonObject {
            putJsonArray("data") {
                addJsonObject {
                    put("path", url)
                    put("url", url)
                    putJsonObject("meta") { put("_type", "gradio.FileData") }
                }
                options.forEach { add(JsonPrimitive(it)) }
            }
        }.toString()
        val endpoint = "$space/gradio_api/call/predict"
        val event = NsfwAnswers.event(send(request(endpoint).post(question.toRequestBody(JSON_MEDIA)).build()))
            ?: throw IOException("No event from $space")
        return get("$endpoint/$event")
    }

    private suspend fun get(url: String): String = send(request(url).build())

    private fun request(url: String): Request.Builder =
        Request.Builder().url(url).header("User-Agent", InamiConstants.USER_AGENT)

    private suspend fun send(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val outcome = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        it.body?.string().orEmpty()
                    }
                }
                if (continuation.isActive) outcome.fold(continuation::resume, continuation::resumeWithException)
            }
        })
    }

    companion object {
        /** Discord loads pictures from the web only, so the stand-in for a filtered cover needs an address too. */
        const val WHITE_COVER = "https://placehold.co/512x512/ffffff/ffffff.png"

        const val NSFW_ABOVE = 0.76

        private const val TAG = "NsfwCoverFilter"
        private const val SERVICE_TIMEOUT_MS = 10_000L
        private const val FREEPIK_SPACE = "https://ccabrerafreepik-nsfw-image-detector.hf.space"
        private const val MARQO_SPACE = "https://owenelliott-marqo-nsfw-image-classifier.hf.space"
        private val CATEGORIZE = "https://nsfw-categorize.it/api/upload".toHttpUrl()
        private val JSON_MEDIA = "application/json".toMediaType()
    }
}

/** Reads each service's answer as the chance, from 0 to 1, that the picture is NSFW; null when it holds no verdict. */
internal object NsfwAnswers {
    private val json = Json { ignoreUnknownKeys = true }
    private val FREEPIK_MEDIUM = Regex("Medium:\\s*([0-9.]+)")

    /**
     * Several models vote and each reports how sure it is of its own label. The first can be unsure of a picture the
     * second is certain about, so the surest vote for the verdict counts.
     */
    fun categorize(body: String): Double? {
        val answer = parse(body) as? JsonObject ?: return null
        val data = answer["data"] as? JsonObject
        if (answer.text("status") != "OK" || data == null) return null
        val nsfw = data.flag("nsfw") ?: return null
        if (!nsfw && data.flag("porn") != true) return 0.0
        return (listOf(data) + data.values.filterIsInstance<JsonObject>())
            .filter { it.text("classification") != "neutral" }
            .mapNotNull { it.number("confidence") }
            .maxOrNull()
            ?.div(100)
    }

    fun freepik(stream: String): Double? {
        val scores = (result(stream)?.firstOrNull() as? JsonPrimitive)?.contentOrNull ?: return null
        return FREEPIK_MEDIUM.find(scores)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    fun marqo(stream: String): Double? {
        val label = result(stream)?.firstOrNull() as? JsonObject
        return (label?.get("confidences") as? JsonArray)
            ?.filterIsInstance<JsonObject>()
            ?.firstOrNull { it.text("label") == "NSFW" }
            ?.number("confidence")
    }

    fun event(body: String): String? = (parse(body) as? JsonObject)?.text("event_id")

    private fun result(stream: String): JsonArray? {
        val lines = stream.lines()
        val complete = lines.indexOf("event: complete")
        if (complete < 0) return null
        return lines.getOrNull(complete + 1)?.removePrefix("data:")?.let(::parse) as? JsonArray
    }

    private fun parse(text: String): JsonElement? = runCatching { json.parseToJsonElement(text.trim()) }.getOrNull()
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}

/** Verdicts by hashed cover address, so the file says nothing about what was played. The oldest make room. */
internal class CoverVerdicts(private val file: File, private val limit: Int = 500) {

    private val known: LinkedHashMap<String, Boolean> by lazy {
        LinkedHashMap<String, Boolean>().apply {
            runCatching { if (file.exists()) file.readLines() else emptyList() }.getOrDefault(emptyList()).forEach { line ->
                val (key, verdict) = line.split(' ').takeIf { it.size == 2 } ?: return@forEach
                verdict.toBooleanStrictOrNull()?.let { put(key, it) }
            }
        }
    }

    @Synchronized
    operator fun get(url: String): Boolean? = known[keyOf(url)]

    @Synchronized
    operator fun set(url: String, nsfw: Boolean) {
        known[keyOf(url)] = nsfw
        while (known.size > limit) known.remove(known.keys.first())
        runCatching { file.writeText(known.entries.joinToString("\n") { "${it.key} ${it.value}" }) }
    }

    private fun keyOf(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(KEY_BYTES).joinToString("") { "%02x".format(it) }

    private companion object {
        const val KEY_BYTES = 12
    }
}
