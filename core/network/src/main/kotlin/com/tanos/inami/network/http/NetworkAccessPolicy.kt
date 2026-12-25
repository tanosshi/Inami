package com.tanos.inami.network.http

import java.io.IOException
import java.io.InterruptedIOException
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer

@Singleton
class NetworkAccessPolicy @Inject constructor() {
    private val offline = MutableStateFlow(false)

    // Weak, because a caller that never closes a response would otherwise keep its call here for good.
    private val running: MutableSet<Call> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val settingsRead = CountDownLatch(1)

    @Volatile
    private var waitsForSettings = false

    /** Offline mode, the switch: a phone without a connection is something else. */
    val offlineMode: StateFlow<Boolean> = offline.asStateFlow()

    val isOffline: Boolean
        get() = offline.value

    /** Turning it on ends what is loading right now too, not only what would start later. */
    fun setOffline(enabled: Boolean) {
        offline.value = enabled
        settingsRead.countDown()
        if (enabled) synchronized(running) { running.toList() }.forEach(Call::cancel)
    }

    /** Data saver holds back covers here: only pictures that are on the phone show. */
    @Volatile
    var coversWait: Boolean = false

    /** Asked for when the app starts: until the settings are read, nobody knows whether offline mode is on. */
    fun waitForSettings() {
        waitsForSettings = true
    }

    /** Never call this on the main thread. */
    fun requireOnline() {
        if (waitsForSettings && settingsRead.count > 0) awaitSettings()
        if (isOffline) throw IOException(OFFLINE_MESSAGE)
    }

    private fun awaitSettings() {
        try {
            settingsRead.await(SETTINGS_WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("interrupted").apply { initCause(interrupted) }
        }
    }

    internal fun begin(call: Call) {
        requireOnline()
        running += call
        // Offline mode may have come on between the check and the line above.
        if (isOffline) {
            end(call)
            throw IOException(OFFLINE_MESSAGE)
        }
    }

    internal fun end(call: Call) {
        running -= call
    }

    /** A call this policy ended says why, instead of failing as "Canceled". */
    internal fun explain(call: Call, error: IOException): IOException =
        if (isOffline && call.isCanceled()) IOException(OFFLINE_MESSAGE, error) else error

    companion object {
        const val OFFLINE_MESSAGE = "Inami is in offline mode"
        private const val SETTINGS_WAIT_MS = 3_000L
    }
}

@Singleton
class OfflineModeInterceptor @Inject constructor(
    private val policy: NetworkAccessPolicy,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val call = chain.call()
        policy.begin(call)
        val response = try {
            chain.proceed(chain.request())
        } catch (error: IOException) {
            policy.end(call)
            throw policy.explain(call, error)
        }
        val body = response.body
        // A web socket has taken the connection over, and its body can't be read.
        if (body == null || response.code == SWITCHING_PROTOCOLS) return response
        return response.newBuilder().body(EndableBody(body, call, policy)).build()
    }

    private companion object {
        const val SWITCHING_PROTOCOLS = 101
    }
}

/** Keeps the call known while its answer is being read, which is when a stream or a large file loads. */
private class EndableBody(
    private val body: ResponseBody,
    private val call: Call,
    private val policy: NetworkAccessPolicy,
) : ResponseBody() {
    private val source: BufferedSource = object : ForwardingSource(body.source()) {
        override fun read(sink: Buffer, byteCount: Long): Long = try {
            super.read(sink, byteCount)
        } catch (error: IOException) {
            throw policy.explain(call, error)
        }

        override fun close() {
            policy.end(call)
            super.close()
        }
    }.buffer()

    override fun contentLength(): Long = body.contentLength()

    override fun contentType(): MediaType? = body.contentType()

    override fun source(): BufferedSource = source
}
