package com.tanos.inami.data.taildrive

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.data.message
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.network.http.NetworkAccessPolicy
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.SAXParserFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

internal data class DavEntry(
    val path: TaildrivePath,
    val isFolder: Boolean,
    val sizeBytes: Long,
    val mimeType: String?,
    val modifiedAtMillis: Long?,
)

@Singleton
internal class TaildriveWebDav @Inject constructor(
    baseClient: OkHttpClient,
    private val networkAccess: NetworkAccessPolicy,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    // Shares the app's connection pool but none of its interceptors: no provider retries, user agents or DNS
    // overrides belong on a private tailnet address.
    private val client: OkHttpClient = baseClient.newBuilder()
        .apply {
            interceptors().clear()
            networkInterceptors().clear()
        }
        .dns(Dns.SYSTEM)
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    suspend fun list(path: TaildrivePath): List<DavEntry> {
        requireOnline()
        val request = Request.Builder()
            .url(TaildriveUris.urlOf(path, folder = true))
            .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML))
            .header("Depth", "1")
            .build()
        val call = client.newCall(request).apply { timeout().timeout(LIST_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        return call.awaitResponse().use { response ->
            if (response.code != HTTP_MULTI_STATUS) throw failureFor(response.code)
            val body = response.body ?: throw TaildriveException(TaildriveFailure.BAD_RESPONSE)
            withContext(ioDispatcher) {
                try {
                    parseMultiStatus(body.byteStream(), response.request.url)
                } catch (error: SAXException) {
                    throw TaildriveException(TaildriveFailure.BAD_RESPONSE, error)
                } catch (error: IOException) {
                    throw error.toTaildriveException()
                }
            }.filterNot { it.path == path }
        }
    }

    /**
     * Opens [path] for reading from [offset]. A 206 continues a partial file; a 200 means the server ignored the
     * range and the caller must start over. The caller closes the response.
     */
    suspend fun open(path: TaildrivePath, offset: Long): Response {
        requireOnline()
        val request = Request.Builder()
            .url(TaildriveUris.urlOf(path))
            // Transparent gzip would break byte ranges and the length check.
            .header("Accept-Encoding", "identity")
            .apply { if (offset > 0) header("Range", "bytes=$offset-") }
            .build()
        val response = client.newCall(request).awaitResponse()
        if (response.isSuccessful || response.code == HTTP_RANGE_NOT_SATISFIABLE) return response
        response.close()
        throw failureFor(response.code)
    }

    private fun requireOnline() {
        if (networkAccess.isOffline) throw TaildriveException(TaildriveFailure.OFFLINE_MODE)
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    continuation.resume(response) { _, value, _ -> value.close() }
                }

                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) continuation.resumeWithException(e.toTaildriveException())
                }
            },
        )
    }

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 8L
        private const val READ_TIMEOUT_SECONDS = 30L
        private const val LIST_TIMEOUT_SECONDS = 45L
        private const val HTTP_MULTI_STATUS = 207
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private val XML = "application/xml; charset=utf-8".toMediaType()
        private const val PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:resourcetype/><d:getcontentlength/><d:getcontenttype/><d:getlastmodified/>" +
                "</d:prop></d:propfind>"

        fun failureFor(code: Int): TaildriveException = when (code) {
            401, 403 -> TaildriveException(TaildriveFailure.ACCESS_DENIED)
            404, 410 -> TaildriveException(TaildriveFailure.NOT_FOUND)
            502, 503, 504 -> TaildriveException(TaildriveFailure.DEVICE_OFFLINE)
            else -> TaildriveException(
                TaildriveFailure.SERVER,
                detail = "${TaildriveFailure.SERVER.message.removeSuffix(".")} (HTTP $code).",
            )
        }
    }
}

internal fun IOException.toTaildriveException(): TaildriveException {
    val failure = when (this) {
        is SocketTimeoutException -> TaildriveFailure.TIMEOUT
        is ConnectException, is NoRouteToHostException, is UnknownHostException -> TaildriveFailure.UNREACHABLE
        is InterruptedIOException -> TaildriveFailure.TIMEOUT
        else -> TaildriveFailure.UNREACHABLE
    }
    return TaildriveException(failure, this)
}

internal fun parseMultiStatus(input: InputStream, base: HttpUrl): List<DavEntry> {
    val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
    listOf(
        "http://xml.org/sax/features/external-general-entities",
        "http://xml.org/sax/features/external-parameter-entities",
    ).forEach { feature -> runCatching { factory.setFeature(feature, false) } }
    val handler = MultiStatusHandler(base)
    factory.newSAXParser().xmlReader.apply {
        contentHandler = handler
        parse(InputSource(input))
    }
    return handler.entries
}

private class MultiStatusHandler(private val base: HttpUrl) : DefaultHandler() {
    val entries = mutableListOf<DavEntry>()
    private val text = StringBuilder()
    private var href: String? = null
    private var folder = false
    private var size = -1L
    private var mime: String? = null
    private var modified: Long? = null
    private var statusOk = true
    private var propFolder = false
    private var propSize = -1L
    private var propMime: String? = null
    private var propModified: Long? = null

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
        text.setLength(0)
        when (nameOf(localName, qName)) {
            "response" -> {
                href = null
                folder = false
                size = -1L
                mime = null
                modified = null
            }
            "propstat" -> {
                statusOk = true
                propFolder = false
                propSize = -1L
                propMime = null
                propModified = null
            }
            "collection" -> propFolder = true
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        text.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        val value = text.toString().trim()
        when (nameOf(localName, qName)) {
            "href" -> if (href == null) href = value
            "getcontentlength" -> propSize = value.toLongOrNull() ?: -1L
            "getcontenttype" -> propMime = value.substringBefore(';').trim().ifEmpty { null }
            "getlastmodified" -> propModified = parseHttpDate(value)
            "status" -> statusOk = value.split(' ').getOrNull(1) == "200"
            "propstat" -> if (statusOk) {
                folder = folder || propFolder
                if (propSize >= 0) size = propSize
                mime = propMime ?: mime
                modified = propModified ?: modified
            }
            "response" -> toEntry()?.let(entries::add)
        }
        text.setLength(0)
    }

    private fun toEntry(): DavEntry? {
        val raw = href?.takeIf(String::isNotEmpty) ?: return null
        val url = base.resolve(raw) ?: return null
        val segments = url.pathSegments.filter(String::isNotEmpty)
        return DavEntry(
            path = TaildrivePath(segments),
            isFolder = folder || raw.endsWith('/'),
            sizeBytes = size,
            mimeType = mime,
            modifiedAtMillis = modified,
        )
    }

    private fun nameOf(localName: String?, qName: String?): String =
        localName?.takeIf(String::isNotEmpty) ?: qName.orEmpty().substringAfter(':')

    private fun parseHttpDate(value: String): Long? = runCatching {
        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()
}

internal fun TaildrivePath.toHttpUrl(): HttpUrl = TaildriveUris.urlOf(this).toHttpUrl()
