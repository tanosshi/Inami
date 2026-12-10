package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.StreamUrlCacheDao
import com.tanos.inami.database.StreamUrlCacheEntity
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.http.DefaultNetworkTracker
import com.tanos.inami.network.streamClientIpOf
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
internal class StreamUrlCache @Inject constructor(
    private val dao: StreamUrlCacheDao,
    private val networkTracker: DefaultNetworkTracker,
    @ApplicationScope applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private class Entry(val stream: StreamResult, val storedAtMillis: Long)

    private val memory = object : LinkedHashMap<String, Entry>(MEMORY_CAP, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean = size > MEMORY_CAP
    }

    @Volatile private var learnedAddress: LearnedStreamAddress? = null
    private val housekept = AtomicBoolean(false)

    // One writer keeps disk writes in call order, so a refresh never lands before the delete it replaces.
    private val diskWrites = Channel<suspend () -> Unit>(Channel.UNLIMITED).also { writes ->
        applicationScope.launch(ioDispatcher) { for (write in writes) runCatching { write() } }
    }

    suspend fun get(sourceUrl: String, playForMs: Long): StreamResult? {
        val now = System.currentTimeMillis()
        val inMemory = synchronized(memory) { memory[sourceUrl] }
        val entry = inMemory ?: run {
            housekeepOnce(now)
            withContext(ioDispatcher) { runCatching { dao.get(sourceUrl) }.getOrNull() }?.toEntry()
        } ?: return null
        val usable = isUsable(entry, now, playForMs)
        when {
            !usable -> invalidate(sourceUrl)
            inMemory == null -> synchronized(memory) { memory[sourceUrl] = entry }
        }
        return entry.stream.takeIf { usable }
    }

    fun put(sourceUrl: String, stream: StreamResult) {
        val now = System.currentTimeMillis()
        streamClientIpOf(stream.url)?.let { learnedAddress = LearnedStreamAddress(it, networkTracker.generation) }
        synchronized(memory) { memory[sourceUrl] = Entry(stream, now) }
        // Without a known expiry a URL may die any time; it stays in memory only, for a short while.
        val expiresAt = stream.expiresAtMillis ?: return
        diskWrites.trySend { dao.upsert(stream.toEntity(sourceUrl, expiresAt, now)) }
    }

    fun invalidate(sourceUrl: String): StreamResult? = invalidateWithAge(sourceUrl)?.stream

    fun invalidateWithAge(sourceUrl: String): InvalidatedStream? {
        val removed = synchronized(memory) { memory.remove(sourceUrl) }
        diskWrites.trySend { dao.delete(sourceUrl) }
        return removed?.let { InvalidatedStream(it.stream, it.storedAtMillis) }
    }

    private fun isUsable(entry: Entry, now: Long, playForMs: Long): Boolean =
        isStreamUrlFresh(entry.stream.expiresAtMillis, entry.storedAtMillis, now, playForMs, entry.stream.backend) &&
            isStreamAddressCurrent(streamClientIpOf(entry.stream.url), learnedAddress, networkTracker.generation)

    private fun housekeepOnce(now: Long) {
        if (!housekept.compareAndSet(false, true)) return
        diskWrites.trySend {
            dao.deleteExpired(now)
            dao.trimTo(DISK_CAP)
        }
    }

    private fun StreamResult.toEntity(sourceUrl: String, expiresAt: Long, now: Long) = StreamUrlCacheEntity(
        sourceUrl = sourceUrl,
        url = url,
        backend = backend.name,
        mimeType = mimeType,
        deliveryMethod = deliveryMethod?.name,
        bitrateKbps = bitrateKbps,
        isLossless = isLossless,
        httpHeadersJson = json.encodeToString(httpHeaders),
        expiresAtMillis = expiresAt,
        artist = artist,
        title = title,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        resolvedSourceUrl = this.sourceUrl,
        storedAtMillis = now,
    )

    private fun StreamUrlCacheEntity.toEntry(): Entry? {
        val source = runCatching { StreamSource.valueOf(backend) }.getOrNull() ?: return null
        val headers = runCatching { json.decodeFromString<Map<String, String>>(httpHeadersJson) }.getOrNull() ?: return null
        val stream = StreamResult(
            url = url,
            mimeType = mimeType,
            deliveryMethod = deliveryMethod?.let { runCatching { StreamDeliveryMethod.valueOf(it) }.getOrNull() },
            bitrateKbps = bitrateKbps,
            isLossless = isLossless,
            httpHeaders = headers,
            expiresAtMillis = expiresAtMillis,
            backend = source,
            artist = artist,
            title = title,
            durationMs = durationMs,
            thumbnailUrl = thumbnailUrl,
            sourceUrl = resolvedSourceUrl,
        )
        return Entry(stream, storedAtMillis)
    }

    private companion object {
        const val MEMORY_CAP = 128
        const val DISK_CAP = 400
        val json = Json { ignoreUnknownKeys = true }
    }
}

internal data class InvalidatedStream(val stream: StreamResult, val storedAtMillis: Long)

internal data class LearnedStreamAddress(val ip: String, val networkGeneration: Long)

internal fun isStreamUrlFresh(
    expiresAtMillis: Long?,
    storedAtMillis: Long,
    nowMillis: Long,
    playForMs: Long,
    backend: StreamSource? = null,
): Boolean {
    if (nowMillis - storedAtMillis > maxCacheAgeMs(backend)) return false
    return if (expiresAtMillis != null) {
        expiresAtMillis >= nowMillis + STREAM_URL_EXPIRY_MARGIN_MS + playForMs.coerceAtLeast(0L)
    } else {
        nowMillis - storedAtMillis < unknownExpiryTtlMs(backend)
    }
}

/** SoundCloud's CDN signature lives about five minutes, so an older URL is never worth trusting. */
internal fun maxCacheAgeMs(backend: StreamSource?): Long =
    if (backend == StreamSource.SOUNDCLOUD) SOUNDCLOUD_MAX_AGE_MS else Long.MAX_VALUE

private fun unknownExpiryTtlMs(backend: StreamSource?): Long =
    if (backend == StreamSource.SOUNDCLOUD) SOUNDCLOUD_UNKNOWN_EXPIRY_TTL_MS else UNKNOWN_EXPIRY_TTL_MS

internal fun isStreamAddressCurrent(urlIp: String?, learned: LearnedStreamAddress?, generation: Long): Boolean = when {
    urlIp == null -> true
    learned != null && learned.networkGeneration == generation -> urlIp == learned.ip
    else -> generation == 0L
}

private const val STREAM_URL_EXPIRY_MARGIN_MS = 60_000L
private const val UNKNOWN_EXPIRY_TTL_MS = 20 * 60_000L
private const val SOUNDCLOUD_MAX_AGE_MS = 4 * 60_000L
private const val SOUNDCLOUD_UNKNOWN_EXPIRY_TTL_MS = 3 * 60_000L
