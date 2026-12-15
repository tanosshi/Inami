package com.tanos.inami.feature.library.home

import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.HomeDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal class HomeOnlinePolisher(
    private val streamingRepository: StreamingRepository,
    private val scope: CoroutineScope,
) {
    private val _polished = MutableStateFlow<Map<String, OnlineHomeTrack>>(emptyMap())
    val polished: StateFlow<Map<String, OnlineHomeTrack>> = _polished.asStateFlow()

    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val attempts = ConcurrentHashMap<String, Int>()
    private val permits = Semaphore(MAX_PARALLEL)
    private val jobs: MutableSet<Job> = Collections.newSetFromMap(ConcurrentHashMap())

    fun request(picks: List<OnlineHomeTrack>, allowed: Boolean) {
        if (!allowed || picks.isEmpty()) return
        var started = 0
        for (track in picks) {
            if (started >= MAX_PER_EMISSION) return
            if (HomeDataSource.YOUTUBE_MUSIC !in track.origins || track.polished) continue
            if (track.sourceUrl.isNullOrBlank() || (attempts[track.key] ?: 0) >= MAX_ATTEMPTS) continue
            if (!inFlight.add(track.key)) continue
            started++
            val job = scope.launch(Dispatchers.Default) {
                var answered = false
                try {
                    val remote = track.toRemoteTrack()
                    val cleaned = remote?.let { candidate ->
                        permits.withPermit { runCatching { streamingRepository.cleanTrackMetadata(candidate) }.getOrNull() }
                    }
                    if (cleaned != null) {
                        answered = true
                        val named = track.polishedFrom(cleaned)
                        if (named != track) _polished.update { it.remember(track.key, named) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally {
                    if (answered) attempts[track.key] = MAX_ATTEMPTS else attempts.merge(track.key, 1, Int::plus)
                    inFlight -= track.key
                }
            }
            jobs += job
            job.invokeOnCompletion { jobs -= job }
        }
    }

    fun cancel() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        inFlight.clear()
    }

    private fun Map<String, OnlineHomeTrack>.remember(key: String, value: OnlineHomeTrack): Map<String, OnlineHomeTrack> {
        val next = this + (key to value)
        if (next.size <= CACHE_LIMIT) return next
        return next.entries.drop(next.size - CACHE_LIMIT).associate { it.key to it.value }
    }

    private companion object {
        const val MAX_PER_EMISSION = 12
        const val MAX_PARALLEL = 2
        const val MAX_ATTEMPTS = 2
        const val CACHE_LIMIT = 200
    }
}
