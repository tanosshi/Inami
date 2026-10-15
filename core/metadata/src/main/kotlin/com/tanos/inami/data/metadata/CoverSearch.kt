package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.model.CoverSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select

internal object CoverSearch {
    suspend fun first(
        order: List<CoverSource>,
        race: Boolean,
        lookups: Map<CoverSource, suspend () -> ArtworkResult?>,
    ): ArtworkResult? {
        val ordered = order.mapNotNull { source -> lookups[source] }
        if (ordered.isEmpty()) return null
        if (!race || ordered.size == 1) {
            ordered.forEach { lookup -> attempt(lookup)?.let { return it } }
            return null
        }
        return coroutineScope {
            val pending = ordered.map { lookup -> async { attempt(lookup) } }.toMutableList()
            var winner: ArtworkResult? = null
            while (pending.isNotEmpty() && winner == null) {
                val (done, result) = select { pending.forEach { job -> job.onAwait { job to it } } }
                pending.remove(done)
                winner = result
            }
            pending.forEach { it.cancel() }
            winner
        }
    }

    private suspend fun attempt(lookup: suspend () -> ArtworkResult?): ArtworkResult? = try {
        lookup()?.takeIf { !it.imageUrl.isNullOrBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
