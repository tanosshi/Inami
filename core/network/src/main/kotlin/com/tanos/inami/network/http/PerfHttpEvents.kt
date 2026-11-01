package com.tanos.inami.network.http

import com.tanos.inami.common.diagnostics.PerfDiagnostics
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Response
import java.io.IOException

/** One `http` line per call (host and path only; queries can carry keys) with timing split into connect and body. */
internal class PerfHttpEvents private constructor() : EventListener() {
    private var startNs = 0L
    private var connectNs = 0L
    private var connectStartNs = 0L
    private var firstByteNs = 0L
    private var code = 0
    private var bytes = 0L

    override fun callStart(call: Call) {
        startNs = System.nanoTime()
    }

    override fun connectStart(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy) {
        connectStartNs = System.nanoTime()
    }

    override fun connectEnd(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy, protocol: okhttp3.Protocol?) {
        if (connectStartNs != 0L) connectNs += System.nanoTime() - connectStartNs
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        if (firstByteNs == 0L) firstByteNs = System.nanoTime()
        code = response.code
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        bytes += byteCount
    }

    override fun callEnd(call: Call) = log(call, null)

    override fun callFailed(call: Call, ioe: IOException) = log(call, ioe)

    private fun log(call: Call, error: IOException?) {
        val now = System.nanoTime()
        val url = call.request().url
        PerfDiagnostics.event("http") {
            "ms=${PerfDiagnostics.ms(now - startNs)} ttfbMs=${if (firstByteNs == 0L) "-" else PerfDiagnostics.ms(firstByteNs - startNs)} " +
                "connectMs=${PerfDiagnostics.ms(connectNs)} code=$code bytes=$bytes method=${call.request().method} " +
                "host=${url.host} path=${PerfDiagnostics.quote(url.encodedPath.take(80))} " +
                "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)}" +
                if (error != null) " error=${PerfDiagnostics.quote(error.javaClass.simpleName + ": " + error.message.orEmpty().take(120))}" else ""
        }
    }

    companion object {
        val FACTORY = EventListener.Factory { PerfHttpEvents() }
    }
}
