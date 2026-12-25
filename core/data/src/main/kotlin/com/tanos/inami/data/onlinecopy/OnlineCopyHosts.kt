package com.tanos.inami.data.onlinecopy

import android.util.Log
import com.tanos.inami.data.OnlineCopyException
import com.tanos.inami.data.OnlineCopyLifetime
import com.tanos.inami.data.OnlineCopyProblem
import com.tanos.inami.network.http.askedByPerson
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal class UploadedCopy(val link: String, val hours: Int)

/** Litterbox first, tmpfiles.org when it does not answer. Both take files without an account and delete them by themselves. */
internal class OnlineCopyHosts @Inject constructor(okHttpClient: OkHttpClient) {
    private val client = okHttpClient.newBuilder().callTimeout(CALL_TIMEOUT_MIN, TimeUnit.MINUTES).build()

    suspend fun upload(bytes: ByteArray, lifetime: OnlineCopyLifetime): UploadedCopy = try {
        uploadToLitterbox(bytes, lifetime)
    } catch (error: IOException) {
        Log.w(TAG, "Litterbox didn't take the copy", error)
        uploadToTmpfiles(bytes, lifetime)
    }

    /** @throws OnlineCopyException when the link is no longer there or leads to something too big */
    suspend fun download(link: String): ByteArray {
        if (!link.startsWith(TMPFILES)) return fetch(link)
        // tmpfiles.org links open a page; the file has a signed address that is only written there.
        val page = fetch(link).decodeToString()
        return fetch(TMPFILES_FILE.find(page)?.value ?: throw OnlineCopyException(OnlineCopyProblem.GONE))
    }

    private suspend fun uploadToLitterbox(bytes: ByteArray, lifetime: OnlineCopyLifetime): UploadedCopy {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("reqtype", "fileupload")
            .addFormDataPart("time", "${lifetime.hours}h")
            .addFormDataPart("fileToUpload", FILE_NAME, bytes.toRequestBody(BINARY))
            .build()
        return UploadedCopy(linkFrom(post(LITTERBOX_API, body)), lifetime.hours)
    }

    private suspend fun uploadToTmpfiles(bytes: ByteArray, lifetime: OnlineCopyLifetime): UploadedCopy {
        val hours = minOf(lifetime.hours, TMPFILES_MAX_HOURS)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("expire", TimeUnit.HOURS.toSeconds(hours.toLong()).toString())
            .addFormDataPart("file", FILE_NAME, bytes.toRequestBody(BINARY))
            .build()
        val answer = post(TMPFILES_API, body)
        val url = runCatching {
            Json.parseToJsonElement(answer).jsonObject.getValue("data").jsonObject.getValue("url").jsonPrimitive.content
        }.getOrElse { throw IOException("Unexpected answer", it) }
        return UploadedCopy(linkFrom(url), hours)
    }

    private suspend fun post(url: String, body: MultipartBody): String {
        val request = Request.Builder().url(url).askedByPerson().post(body).build()
        return client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.peekBody(MAX_ANSWER_BYTES).string()
        }
    }

    private suspend fun fetch(url: String): ByteArray {
        val request = Request.Builder().url(url).askedByPerson().build()
        return client.newCall(request).await().use { response ->
            if (response.code == 404 || response.code == 410) throw OnlineCopyException(OnlineCopyProblem.GONE)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Empty answer")
            if (source.request(MAX_COPY_BYTES + 1L)) throw OnlineCopyException(OnlineCopyProblem.TOO_BIG)
            source.readByteArray()
        }
    }

    private fun linkFrom(answer: String): String = findLink(answer) ?: throw IOException("No link in the answer")

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) =
                    continuation.resume(response) { _, value, _ -> value.close() }

                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) continuation.resumeWithException(e)
                }
            },
        )
    }

    companion object {
        const val MAX_COPY_BYTES = 50 * 1024 * 1024

        private const val TAG = "InamiOnlineCopy"
        private const val LITTERBOX_API = "https://litterbox.catbox.moe/resources/internals/api.php"
        private const val TMPFILES = "https://tmpfiles.org/"
        private const val TMPFILES_API = "https://tmpfiles.org/api/v1/upload"
        private const val TMPFILES_MAX_HOURS = 48
        private const val FILE_NAME = "copy.bin"
        private const val MAX_ANSWER_BYTES = 64L * 1024
        private const val CALL_TIMEOUT_MIN = 3L
        private val BINARY = "application/octet-stream".toMediaType()
        private val TMPFILES_FILE = Regex("""https://tmpfiles\.org/dl/[\w./-]+""")
        private val LINK = Regex("""https://(?:litter\.catbox\.moe/\w+\.\w+|tmpfiles\.org/\w+/[\w-]+\.\w+)""")

        /** The first link in [text] that leads to one of the two hosts. Nothing else is ever opened. */
        fun findLink(text: String): String? = LINK.find(text)?.value
    }
}
