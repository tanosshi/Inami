package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.model.CoverSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

internal object CoverSearch {

    internal const val HEAD_START_MS = 450L

    suspend fun first(
        order: List<CoverSource>,
        race: Boolean,
        lookups: Map<CoverSource, suspend () -> ArtworkResult?>,
        http: MetadataHttp? = null,
    ): ArtworkResult? {
        val ordered = order.mapNotNull { source -> lookups[source] }
            .map { lookup -> if (http == null) lookup else suspend { http.abortOnCancel(lookup) } }
        if (ordered.isEmpty()) return null
        if (ordered.size == 1) return attempt(ordered.single())
        return coroutineScope {
            val start = if (race) CoroutineStart.DEFAULT else CoroutineStart.LAZY
            val pending = ordered.map { lookup -> async(start = start) { attempt(lookup) } }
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

    private suspend fun attempt(lookup: suspend () -> ArtworkResult?): ArtworkResult? = try {
        lookup()?.takeIf { !it.imageUrl.isNullOrBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
