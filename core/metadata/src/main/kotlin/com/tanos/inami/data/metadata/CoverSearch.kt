package com.tanos.inami.data.metadata

import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.util.concurrent.ConcurrentHashMap

internal object CoverSearch {

    internal const val HEAD_START_MS = 450L
    const val HEALTH_AREA = "covers"

    /**
     * Tries the cover sources in [order], racing them or taking them one by one. Sources Inami has marked off are
     * left out unless that would leave nothing to try; slowed sources go last and start a little later. Every source
     * that answered reports whether it was useful, so covers learn the same way lyrics do.
     */
    suspend fun first(
        order: List<CoverSource>,
        race: Boolean,
        lookups: Map<CoverSource, suspend () -> ArtworkResult?>,
        http: MetadataHttp? = null,
        health: SourceHealthGate = SourceHealthGate.None,
    ): ArtworkResult? {
        val available = order.mapNotNull { source -> lookups[source]?.let { source to it } }
        if (available.isEmpty()) return null

        val runnable = available
            .filter { health.status(HEALTH_AREA, it.first.label) != SourceHealthStatus.OFF }
            .ifEmpty { available }
        val ordered = runnable.sortedBy { source ->
            if (health.status(HEALTH_AREA, source.first.label) == SourceHealthStatus.SLOWED) 1 else 0
        }
        val outcomes = ConcurrentHashMap<String, SourceOutcome>()

        suspend fun attempt(source: CoverSource, lookup: suspend () -> ArtworkResult?): ArtworkResult? = try {
            val result = lookup()?.takeIf { !it.imageUrl.isNullOrBlank() }
            outcomes[source.label] = if (result != null) SourceOutcome.USEFUL else SourceOutcome.EMPTY
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            outcomes[source.label] = SourceOutcome.FAILED
            null
        }

        val attempts = ordered.map { (source, lookup) ->
            val slowed = health.status(HEALTH_AREA, source.label) == SourceHealthStatus.SLOWED
            suspend {
                if (slowed) delay(HEAD_START_MS)
                attempt(source) { if (http == null) lookup() else http.abortOnCancel(lookup) }
            }
        }

        try {
            if (attempts.size == 1) return attempts.single().invoke()
            return coroutineScope {
                val start = if (race) CoroutineStart.DEFAULT else CoroutineStart.LAZY
                val pending = attempts.map { lookup -> async(start = start) { lookup() } }
                val stagger = if (race) null else launch {
                    pending.drop(1).forEach { next ->
                        delay(HEAD_START_MS)
                        next.start()
                    }
                }
                try {
                    if (race) firstAnswer(pending) else bestInOrder(pending)
                } finally {
                    stagger?.cancel()
                    pending.forEach { it.cancel() }
                }
            }
        } finally {
            if (outcomes.isNotEmpty()) health.reportRace(HEALTH_AREA, outcomes)
        }
    }

    private suspend fun bestInOrder(pending: List<Deferred<ArtworkResult?>>): ArtworkResult? {
        pending.forEach { lookup -> lookup.await()?.let { return it } }
        return null
    }

    private suspend fun firstAnswer(pending: List<Deferred<ArtworkResult?>>): ArtworkResult? {
        val open = pending.toMutableList()
        while (open.isNotEmpty()) {
            val (done, result) = select { open.forEach { job -> job.onAwait { job to it } } }
            open.remove(done)
            if (result != null) return result
        }
        return null
    }
}
