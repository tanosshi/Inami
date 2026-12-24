package com.tanos.inami.data.metadata.fetchers

import okhttp3.Call
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal data class CustomProviderHttpResponse(
    val body: String,
    val finalHost: String,
)

internal class CustomProviderHttp(
    baseClient: OkHttpClient,
    private val policy: CustomProviderNetworkPolicy = CustomProviderNetworkPolicy(),
) {
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    private val client = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(
            object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    baseClient.dns.lookup(hostname).also {
                        policy.requireSafeAddresses(hostname, it)
                    }
            },
        )
        .build()

    fun get(url: String, headers: Map<String, String>): CustomProviderHttpResponse? =
        execute(url, headers, null)

    fun postJson(
        url: String,
        body: String,
        headers: Map<String, String>,
    ): CustomProviderHttpResponse? =
        execute(
            url = url,
            headers = headers,
            initialBody = body.toRequestBody(JSON_MEDIA_TYPE),
        )

    fun cancelActiveRequests() {
        activeCalls.toList().forEach(Call::cancel)
    }

    private fun execute(
        url: String,
        headers: Map<String, String>,
        initialBody: RequestBody?,
    ): CustomProviderHttpResponse? {
        policy.requireSafeHeaders(headers)
        var currentUrl = policy.requireSafeUrl(url)
        var currentHeaders = headers
        var requestBody = initialBody
        var redirectCount = 0
        val group = CURRENT_GROUP.get()

        while (true) {
            val request = Request.Builder()
                .url(currentUrl)
                .apply {
                    currentHeaders.forEach { (name, value) -> header(name, value) }
                    if (requestBody == null) get() else post(requestBody)
                }
                .build()
            val call = client.newCall(request)
            call.timeout().timeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            activeCalls += call
            group?.join(call)
            val response = try {
                call.execute()
            } catch (error: Throwable) {
                group?.leave(call)
                activeCalls -= call
                throw error
            }

            try {
                response.use {
                if (it.isRedirect) {
                    if (redirectCount >= MAX_REDIRECTS) {
                        throw CustomProviderNetworkException("Provider redirected too many times")
                    }
                    val location = it.header("Location")
                        ?: throw CustomProviderNetworkException("Provider returned an invalid redirect")
                    val redirectedUrl = currentUrl.resolve(location)
                        ?: throw CustomProviderNetworkException("Provider returned an invalid redirect")
                    policy.requireSafeUrl(redirectedUrl)
                    if (currentUrl.host != redirectedUrl.host) {
                        currentHeaders = policy.withoutSensitiveHeaders(currentHeaders)
                    }
                    if (requestBody != null && it.code in REDIRECTS_THAT_SWITCH_TO_GET) {
                        requestBody = null
                    }
                    currentUrl = redirectedUrl
                    redirectCount += 1
                    return@use
                }
                if (!it.isSuccessful) return null
                val responseBody = it.body
                    ?: throw CustomProviderNetworkException("Provider returned no response body")
                return CustomProviderHttpResponse(
                    body = responseBody.readLimitedText(MAX_RESPONSE_BYTES),
                    finalHost = currentUrl.host,
                )
                }
            } finally {
                group?.leave(call)
                activeCalls -= call
            }
        }
    }

    private fun okhttp3.ResponseBody.readLimitedText(maxBytes: Int): String {
        if (contentLength() > maxBytes) {
            throw CustomProviderNetworkException("Provider response exceeded the 1 MiB limit")
        }
        val output = ByteArrayOutputStream(minOf(maxBytes, 8 * 1024))
        byteStream().use { input ->
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw CustomProviderNetworkException("Provider response exceeded the 1 MiB limit")
                }
                output.write(buffer, 0, read)
            }
        }
        val charset = contentType()?.charset(StandardCharsets.UTF_8) ?: StandardCharsets.UTF_8
        return output.toByteArray().toString(charset)
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 10_000L
        const val MAX_REDIRECTS = 3
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val REDIRECTS_THAT_SWITCH_TO_GET = setOf(301, 302, 303)
    }
}

internal class CustomProviderNetworkPolicy(
    private val allowPrivateNetworks: Boolean = false,
) {
    fun requireSafeUrl(rawUrl: String): HttpUrl =
        rawUrl.toHttpUrlOrNull()?.let(::requireSafeUrl)
            ?: throw CustomProviderNetworkException("Provider URL is invalid")

    fun requireSafeUrl(url: HttpUrl): HttpUrl {
        if (url.scheme != "https") {
            throw CustomProviderNetworkException("Only HTTPS provider URLs are allowed")
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            throw CustomProviderNetworkException("Provider URLs cannot contain credentials")
        }
        val host = url.host.lowercase()
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            throw CustomProviderNetworkException("Local network provider hosts are blocked")
        }
        parseIpLiteral(host)?.let { requireSafeAddresses(host, listOf(it)) }
        return url
    }

    fun requireSafeAddresses(hostname: String, addresses: List<InetAddress>) {
        if (addresses.isEmpty()) {
            throw CustomProviderNetworkException("Provider host could not be resolved")
        }
        addresses.forEach { address ->
            if (
                address.isAnyLocalAddress ||
                address.isLoopbackAddress ||
                address.isLinkLocalAddress ||
                address.isMulticastAddress
            ) {
                throw CustomProviderNetworkException("Unsafe provider destination is blocked")
            }
            if (!allowPrivateNetworks && (address.isSiteLocalAddress || address.isNonPublicRange())) {
                throw CustomProviderNetworkException("Private provider destinations require developer mode")
            }
        }
    }

    fun requireSafeHeaders(headers: Map<String, String>) {
        headers.keys.forEach { name ->
            val normalized = name.trim().lowercase()
            if (
                normalized in BLOCKED_HEADERS ||
                normalized.startsWith("proxy-") ||
                normalized.startsWith("sec-")
            ) {
                throw CustomProviderNetworkException("Custom header '$name' is not allowed")
            }
        }
    }

    fun withoutSensitiveHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { name -> !isSensitiveHeader(name) }

    private fun InetAddress.isNonPublicRange(): Boolean = when (this) {
        is Inet4Address -> {
            val bytes = address.map(Byte::toInt).map { it and 0xff }
            (bytes[0] == 100 && bytes[1] in 64..127) ||
                bytes[0] == 0 ||
                bytes[0] >= 240
        }
        is Inet6Address -> (address[0].toInt() and 0xfe) == 0xfc
        else -> true
    }

    private fun parseIpLiteral(host: String): InetAddress? {
        val isIpv4 = host.matches(IPV4_LITERAL)
        val isIpv6 = ':' in host
        return if (isIpv4 || isIpv6) runCatching { InetAddress.getByName(host) }.getOrNull() else null
    }

    private fun isSensitiveHeader(name: String): Boolean {
        val normalized = name.trim().lowercase()
        return normalized in SENSITIVE_HEADERS ||
            normalized.contains("token") ||
            normalized.contains("secret") ||
            normalized.contains("api-key")
    }

    private companion object {
        val IPV4_LITERAL = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")
        val BLOCKED_HEADERS = setOf(
            "connection",
            "content-length",
            "host",
            "keep-alive",
            "te",
            "trailer",
            "transfer-encoding",
            "upgrade",
        )
        val SENSITIVE_HEADERS = setOf(
            "authorization",
            "cookie",
            "set-cookie",
            "x-api-key",
            "x-auth-token",
        )
    }
}

internal class CustomProviderNetworkException(message: String) : IllegalArgumentException(message)
