package com.tanos.inami.network.http

import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.network.health.ProviderCircuitOpenException
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

class HttpOriginTag(val label: String, val module: String = label.substringBefore(':').ifBlank { "app" })

internal data class HttpOrigin(val label: String, val module: String)

internal fun resolveHttpOrigin(frames: Array<StackTraceElement>, tag: HttpOriginTag?): HttpOrigin {
    if (tag != null && tag.label.isNotBlank()) {
        return HttpOrigin(tag.label.take(80), tag.module.take(40))
    }
    var fallback: StackTraceElement? = null
    var framework: String? = null
    var newpipeLibrary = false
    for (frame in frames) {
        val className = frame.className
        if (className.startsWith("coil3.")) {
            if (framework == null) framework = "coil.image"
            continue
        }
        if (className.startsWith("androidx.media3.") || className.startsWith("com.google.android.exoplayer2.")) {
            if (framework == null) framework = "media3.stream"
            continue
        }
        if (className.startsWith("org.schabi.newpipe.")) {
            newpipeLibrary = true
            continue
        }
        if (!className.startsWith("com.tanos.inami.")) continue
        if (isTransportHelper(className)) continue
        if (fallback == null) fallback = frame
        if (frame.methodName.contains('$')) continue
        return HttpOrigin(labelOf(frame), moduleOf(className))
    }
    framework?.let { return HttpOrigin(it, it.substringBefore('.')) }
    if (newpipeLibrary) return HttpOrigin("newpipe.extractor", "provider.newpipe")
    fallback?.let { return HttpOrigin(labelOf(it), moduleOf(it.className)) }
    return HttpOrigin("unknown", "unknown")
}

private fun isTransportHelper(className: String): Boolean =
    className.startsWith("com.tanos.inami.network.http.") ||
        className.startsWith("com.tanos.inami.network.health.") ||
        className.startsWith("com.tanos.inami.diagnostics.") ||
        className.startsWith("com.tanos.inami.common.diagnostics.") ||
        className.startsWith("com.tanos.inami.data.metadata.fetchers.MetadataHttp") ||
        className.startsWith("com.tanos.inami.data.metadata.fetchers.CustomProviderHttp") ||
        className.startsWith("com.tanos.inami.provider.newpipe.OkHttpDownloader")

private fun labelOf(frame: StackTraceElement): String {
    val simple = frame.className.substringAfterLast('.').take(40)
    val method = frame.methodName.take(40)
    return "$simple.$method:${frame.lineNumber}".take(80)
}

private fun moduleOf(className: String): String {
    val parts = className.removePrefix("com.tanos.inami.").split('.')
    val first = parts.firstOrNull().orEmpty()
    if (first.isEmpty() || !first[0].isLowerCase()) return "app"
    val second = parts.getOrNull(1).orEmpty()
    val module = if (second.isNotEmpty() && second[0].isLowerCase()) "$first.$second" else first
    return module.take(40)
}

internal fun httpErrorLabel(error: Throwable): String {
    // R8 class merging can replace this exception's runtime class with an unrelated one,
    // so name it explicitly to keep failure reports stable across builds.
    val name = if (error is ProviderCircuitOpenException) {
        "ProviderCircuitOpenException"
    } else {
        error.javaClass.simpleName
    }
    return name + ": " + error.message.orEmpty().take(120)
}

internal class PerfHttpEvents(
    private val emit: (String, () -> String) -> Unit = { kind, fields -> PerfDiagnostics.event(kind) { fields() } },
    private val enabled: () -> Boolean = { PerfDiagnostics.enabled },
) : EventListener() {
    private var startNs = 0L
    private var connectNs = 0L
    private var connectStartNs = 0L
    private var dnsNs = 0L
    private var dnsStartNs = 0L
    private var tlsNs = 0L
    private var tlsStartNs = 0L
    private var requestNs = 0L
    private var exchangeStartNs = 0L
    private var firstByteNs = 0L
    private var code = 0
    private var bytes = 0L
    private var sentBytes = 0L
    private var exchanges = 0
    private var protocol = ""
    private var cache = false
    private var screenStart = "unknown"
    private var origin = HttpOrigin("unknown", "unknown")

    override fun callStart(call: Call) {
        startNs = System.nanoTime()
        screenStart = PerfDiagnostics.currentScreen
        val tagged = call.request().tag(HttpOriginTag::class.java)
        origin = if (tagged != null && tagged.label.isNotBlank()) {
            HttpOrigin(tagged.label.take(80), tagged.module.take(40))
        } else {
            resolveHttpOrigin(Thread.currentThread().stackTrace, null)
        }
    }

    override fun dnsStart(call: Call, domainName: String) {
        dnsStartNs = System.nanoTime()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
        if (dnsStartNs != 0L) dnsNs += System.nanoTime() - dnsStartNs
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        connectStartNs = System.nanoTime()
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
    ) {
        if (connectStartNs != 0L) connectNs += System.nanoTime() - connectStartNs
    }

    override fun secureConnectStart(call: Call) {
        tlsStartNs = System.nanoTime()
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        if (tlsStartNs != 0L) tlsNs += System.nanoTime() - tlsStartNs
    }

    override fun requestHeadersStart(call: Call) {
        exchanges++
        exchangeStartNs = System.nanoTime()
    }

    override fun requestHeadersEnd(call: Call, request: Request) {
        if (request.body == null) finishRequestWrite()
    }

    override fun requestBodyEnd(call: Call, byteCount: Long) {
        sentBytes += byteCount
        finishRequestWrite()
    }

    private fun finishRequestWrite() {
        if (exchangeStartNs == 0L) return
        requestNs += System.nanoTime() - exchangeStartNs
        exchangeStartNs = 0L
    }

    override fun responseHeadersStart(call: Call) {
        if (firstByteNs == 0L) firstByteNs = System.nanoTime()
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        if (firstByteNs == 0L) firstByteNs = System.nanoTime()
        code = response.code
        protocol = response.protocol.toString()
        cache = response.cacheResponse != null && response.networkResponse == null
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        bytes += byteCount
    }

    override fun callEnd(call: Call) = log(call, null)

    override fun callFailed(call: Call, ioe: IOException) = log(call, ioe)

    private fun log(call: Call, error: IOException?) {
        if (!enabled()) return
        val now = System.nanoTime()
        val url = call.request().url
        val screen = PerfDiagnostics.quote(screenStart)
        val originLabel = PerfDiagnostics.quote(origin.label)
        val module = PerfDiagnostics.quote(origin.module)
        val errorField = if (error != null) " error=${PerfDiagnostics.quote(httpErrorLabel(error))}" else ""
        emit("http") {
            "ms=${PerfDiagnostics.ms(now - startNs)} ttfbMs=${if (firstByteNs == 0L) "-" else PerfDiagnostics.ms(firstByteNs - startNs)} " +
                "connectMs=${PerfDiagnostics.ms(connectNs)} dnsMs=${PerfDiagnostics.ms(dnsNs)} " +
                "tlsMs=${PerfDiagnostics.ms(tlsNs)} requestMs=${PerfDiagnostics.ms(requestNs)} " +
                "code=$code bytes=$bytes sentBytes=$sentBytes exchanges=$exchanges " +
                "protocol=${PerfDiagnostics.quote(protocol)} cache=${if (cache) 1 else 0} " +
                "method=${call.request().method} host=${url.host} httpPath=${PerfDiagnostics.quote(sanitizeHttpPath(url.encodedPath, url.host))} " +
                "screen=$screen screenStart=$screen transport=okhttp origin=$originLabel module=$module" + errorField
        }
    }

    companion object {
        val FACTORY = EventListener.Factory { call ->
            if (PerfDiagnostics.enabled) PerfHttpEvents() else EventListener.NONE
        }
    }
}
