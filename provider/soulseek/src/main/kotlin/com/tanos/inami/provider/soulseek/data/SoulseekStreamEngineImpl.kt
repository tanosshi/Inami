package com.tanos.inami.provider.soulseek.data

import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SoulseekPeerStreamHandle
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekStreamEngine
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekPeerStream
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Singleton
internal class SoulseekStreamEngineImpl @Inject constructor(
    private val soulseek: Lazy<SoulseekRepository>,
    private val streamServer: SoulseekStreamServer,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val telemetry: TelemetryRepository,
    private val gate: SoulseekGate,
) : SoulseekStreamEngine {

    private class Slot(
        val songKey: String,
        val streamKey: String,
        val stream: SoulseekStreamHandle,
        val job: Job?,
        val cacheDir: File?,
        val handle: SoulseekPeerStreamHandle,
        var ahead: Boolean,
    ) {
        val alive: Boolean get() = stream.completion.value?.status != SoulseekStreamStatus.FAILED
    }

    private class Opening(val deferred: Deferred<SoulseekPeerStreamHandle?>, var ahead: Boolean)

    private val lock = Any()
    private val slots = HashMap<String, Slot>()
    private val openings = HashMap<String, Opening>()
    private val releases = HashMap<String, Job>()
    private val skipUntil = HashMap<String, Long>()
    private var retained: Set<String> = emptySet()
    private var latestPlayKey: String? = null
    private val staleFilesCleared = AtomicBoolean(false)

    override suspend fun open(track: RemoteTrack, ahead: Boolean): SoulseekPeerStreamHandle? {
        val key = track.sourceUrl.ifBlank { return null }
        val opening = synchronized(lock) {
            if (isSkipped(key)) return null
            slots[key]?.takeIf { it.alive }?.let { slot ->
                if (!ahead) slot.ahead = false
                cancelRelease(key)
                return slot.handle
            }
            if (ahead) dropOtherAhead(keep = key) else replacePlayOpening(key)
            openings[key]?.also { if (!ahead) it.ahead = false }
                ?: Opening(appScope.async(ioDispatcher) { establish(track, key, ahead) }, ahead).also { created ->
                    openings[key] = created
                    created.deferred.invokeOnCompletion {
                        synchronized(lock) { if (openings[key] === created) openings.remove(key) }
                    }
                }
        }
        val handle = try {
            opening.deferred.await()
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        }
        if (handle != null && !ahead) synchronized(lock) { slots[key]?.ahead = false }
        return handle
    }

    override fun retain(currentSourceUrl: String?, nextSourceUrl: String?) {
        synchronized(lock) {
            retained = setOfNotNull(currentSourceUrl, nextSourceUrl)
            slots.values.forEach { slot ->
                if (slot.songKey in retained) cancelRelease(slot.songKey) else scheduleRelease(slot)
            }
            openings.filter { (key, opening) -> opening.ahead && key !in retained }
                .forEach { (_, opening) -> opening.deferred.cancel() }
        }
    }

    override fun markUnplayable(sourceUrl: String) {
        synchronized(lock) {
            skipUntil[sourceUrl] = SystemClock.elapsedRealtime() + UNPLAYABLE_SKIP_MS
            slots[sourceUrl]?.let(::release)
        }
        telemetry.record(TELEMETRY_AREA, "broke")
    }

    override fun stopAll() {
        synchronized(lock) {
            openings.values.forEach { it.deferred.cancel() }
            openings.clear()
            latestPlayKey = null
            slots.values.toList().forEach(::release)
        }
    }

    private suspend fun establish(track: RemoteTrack, key: String, ahead: Boolean): SoulseekPeerStreamHandle? {
        val started = TimeSource.Monotonic.markNow()
        val repository = soulseek.get()
        if (repository.savedUsername() == null || !gate.isOpen()) return null
        clearStaleFiles(repository)
        replayed(track, key, repository)?.let { return it }
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(track.artist.orEmpty(), track.title)
        val query = SoulseekMatching.buildQuery(artist, title)
        if (query.isBlank()) return miss(key, "no query")
        var pool = emptyList<SoulseekSearchItem>()
        var candidates = emptyList<SoulseekSearchItem>()
        val searched = try {
            withTimeoutOrNull(SEARCH_WINDOW) {
                repository.search(query, SoulseekMatching.SEARCH_LIMIT)
                    .onEach { result ->
                        pool = result.items
                        candidates = SoulseekMatching.streamCandidates(pool, artist, title, track.durationMs, MAX_PEERS)
                    }
                    .firstOrNull { candidates.size >= MAX_PEERS }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.i(TAG, "search for \"$query\" failed: ${error.message}")
            false
        }
        if (candidates.isEmpty()) {
            return miss(key, if (searched) "no match for \"$query\"" else "search failed", if (searched) MISS_SKIP_MS else ERROR_SKIP_MS)
        }
        val streamKey = SoulseekPeerStream.KEY_PREFIX + hashOf(key)
        val stream = SoulseekLiveStream(
            id = streamKey,
            candidates = candidates,
            pool = pool,
            destTreeUri = null,
            repository = repository,
            saveToLibrary = false,
        ) { notice -> Log.i(TAG, "$streamKey: $notice") }
        val url = streamServer.register(streamKey, stream)
        val job = appScope.launch(ioDispatcher) { stream.run() }
        val cacheDir = repository.streamCacheFile(streamKey, candidates.first()).parentFile
        val remaining = READY_DEADLINE - started.elapsedNow()
        val ready = try {
            withTimeoutOrNull(remaining.coerceAtLeast(MIN_READY_WAIT)) {
                merge(
                    stream.watermark.filter { it > 0L }.map { true },
                    stream.completion.filterNotNull().map { it.status == SoulseekStreamStatus.COMPLETED },
                ).first()
            }
        } catch (cancelled: CancellationException) {
            discard(stream, job, streamKey, cacheDir)
            throw cancelled
        }
        if (ready != true) {
            discard(stream, job, streamKey, cacheDir)
            return miss(key, "no peer sent \"${track.title}\" within ${READY_DEADLINE.inWholeSeconds} s")
        }
        val handle = SoulseekPeerStreamHandle(url = url, mimeType = mimeTypeOf(stream.cacheFile.name))
        synchronized(lock) {
            val slot = Slot(key, streamKey, stream, job, cacheDir, handle, ahead)
            slots.put(key, slot)?.takeIf { it !== slot }?.let(::release)
            if (key !in retained) scheduleRelease(slot)
        }
        Log.i(TAG, "peer ready for \"${track.title}\" after ${started.elapsedNow().inWholeMilliseconds} ms (ahead=$ahead)")
        telemetry.record(TELEMETRY_AREA, if (ahead) "ready:ahead" else "ready")
        return handle
    }

    private fun miss(key: String, reason: String, skipMs: Long = MISS_SKIP_MS): SoulseekPeerStreamHandle? {
        Log.i(TAG, "falling back: $reason")
        synchronized(lock) { skipUntil[key] = SystemClock.elapsedRealtime() + skipMs }
        telemetry.record(TELEMETRY_AREA, "fallback")
        return null
    }

    private fun isSkipped(key: String): Boolean {
        val until = skipUntil[key] ?: return false
        if (SystemClock.elapsedRealtime() < until) return true
        skipUntil.remove(key)
        return false
    }

    private fun replacePlayOpening(key: String) {
        val previous = latestPlayKey
        latestPlayKey = key
        if (previous == null || previous == key) return
        openings[previous]?.takeIf { !it.ahead }?.deferred?.cancel()
    }

    private fun dropOtherAhead(keep: String) {
        openings.filter { (key, opening) -> opening.ahead && key != keep }.forEach { (_, opening) -> opening.deferred.cancel() }
        slots.values.filter { it.ahead && it.songKey != keep && it.songKey !in retained }.forEach(::release)
    }

    private fun scheduleRelease(slot: Slot) {
        if (releases[slot.songKey]?.isActive == true) return
        releases[slot.songKey] = appScope.launch {
            delay(RELEASE_GRACE_MS)
            synchronized(lock) {
                if (slots[slot.songKey] === slot && slot.songKey !in retained) release(slot)
            }
        }
    }

    private fun cancelRelease(key: String) {
        releases.remove(key)?.cancel()
    }

    /** Callers hold [lock]. */
    private fun release(slot: Slot) {
        if (slots[slot.songKey] === slot) slots.remove(slot.songKey)
        cancelRelease(slot.songKey)
        discard(slot.stream, slot.job, slot.streamKey, slot.cacheDir, slot.songKey)
    }

    private fun discard(stream: SoulseekStreamHandle, job: Job?, streamKey: String, cacheDir: File?, songKey: String? = null) {
        val completed = stream.completion.value?.status == SoulseekStreamStatus.COMPLETED
        val finished = stream.cacheFile
        stream.cancel()
        job?.cancel()
        streamServer.unregister(streamKey)
        if (cacheDir == null) return
        appScope.launch(ioDispatcher) {
            job?.join()
            if (completed && songKey != null) keepForReplay(cacheDir, songKey, finished)
            cacheDir.listFiles { file -> file.name.startsWith(streamKey) }?.forEach { runCatching { it.delete() } }
        }
    }

    private fun keepForReplay(cacheDir: File, songKey: String, file: File) {
        if (!file.isFile || file.length() <= 0L) return
        val replayDir = File(cacheDir.parentFile, REPLAY_DIR).apply { mkdirs() }
        val target = File(replayDir, "${hashOf(songKey)}.${file.extension.lowercase().ifBlank { "bin" }}")
        if (!file.renameTo(target)) return
        target.setLastModified(System.currentTimeMillis())
        val files = replayDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var bytes = 0L
        files.forEachIndexed { index, cached ->
            bytes += cached.length()
            if (index >= REPLAY_MAX_FILES || bytes > REPLAY_MAX_BYTES) cached.delete()
        }
    }

    private fun replayed(track: RemoteTrack, key: String, repository: SoulseekRepository): SoulseekPeerStreamHandle? {
        val probe = SoulseekSearchItem(username = "", fileName = "probe", sizeBytes = 0L)
        val replayDir = File(repository.streamCacheFile(SoulseekPeerStream.KEY_PREFIX, probe).parentFile?.parentFile, REPLAY_DIR)
        val hash = hashOf(key)
        val file = replayDir.listFiles { candidate -> candidate.nameWithoutExtension == hash }?.firstOrNull() ?: return null
        file.setLastModified(System.currentTimeMillis())
        val streamKey = SoulseekPeerStream.KEY_PREFIX + "replay-" + hash
        val handle = ReplayStreamHandle(streamKey, file)
        val url = streamServer.register(streamKey, handle)
        val peerHandle = SoulseekPeerStreamHandle(url = url, mimeType = mimeTypeOf(file.name))
        synchronized(lock) {
            val slot = Slot(key, streamKey, handle, null, null, peerHandle, ahead = false)
            slots.put(key, slot)?.takeIf { it !== slot }?.let(::release)
            if (key !in retained) scheduleRelease(slot)
        }
        Log.i(TAG, "replaying \"${track.title}\" from disk")
        telemetry.record(TELEMETRY_AREA, "replay")
        return peerHandle
    }

    private fun clearStaleFiles(repository: SoulseekRepository) {
        if (!staleFilesCleared.compareAndSet(false, true)) return
        val live = synchronized(lock) { slots.values.map { it.streamKey } }
        val probe = SoulseekSearchItem(username = "", fileName = "probe", sizeBytes = 0L)
        repository.streamCacheFile(SoulseekPeerStream.KEY_PREFIX, probe).parentFile
            ?.listFiles { file -> file.name.startsWith(SoulseekPeerStream.KEY_PREFIX) && live.none(file.name::startsWith) }
            ?.forEach { runCatching { it.delete() } }
    }

    private fun hashOf(value: String): String {
        var hash = FNV_OFFSET
        value.forEach { char -> hash = (hash xor char.code.toLong()) * FNV_PRIME }
        return hash.toULong().toString(16)
    }

    private fun mimeTypeOf(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg", "oga", "opus" -> "audio/ogg"
        "m4a", "aac", "alac" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> null
    }

    private companion object {
        const val TAG = "SoulseekEngine"
        const val TELEMETRY_AREA = "soulseekStreaming"
        const val MAX_PEERS = 6
        val SEARCH_WINDOW = 4.seconds
        val READY_DEADLINE = 8.seconds
        val MIN_READY_WAIT = 250.milliseconds
        const val RELEASE_GRACE_MS = 15_000L
        const val MISS_SKIP_MS = 10 * 60_000L
        const val ERROR_SKIP_MS = 60_000L
        const val UNPLAYABLE_SKIP_MS = 30 * 60_000L
        const val REPLAY_DIR = "soulseek_replay"
        const val REPLAY_MAX_FILES = 200
        const val REPLAY_MAX_BYTES = 2L * 1024 * 1024 * 1024
        const val FNV_OFFSET = -0x340d631b7bdddcdbL
        const val FNV_PRIME = 0x100000001b3L
    }
}

private class ReplayStreamHandle(override val id: String, override val cacheFile: File) : SoulseekStreamHandle {
    override val total: Long = cacheFile.length()
    override val watermark: StateFlow<Long> = MutableStateFlow(total)
    override val completion: StateFlow<SoulseekStreamCompletion?> =
        MutableStateFlow(SoulseekStreamCompletion(SoulseekStreamStatus.COMPLETED, null, null))

    override fun cancel() = Unit
}
