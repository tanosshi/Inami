package com.tanos.inami.provider.youtube.network.recovery

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.provider.youtube.network.newpipe.InnertubeClient
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers which YouTube clients let this phone down, so the next song starts with one that works. A refused client
 * moves to the end of the line, never out of it, and gets its place back after a rest that grows with each refusal.
 * A client only counts as refused when another one served the same song; otherwise the song or the network was at fault.
 */
@Singleton
class YouTubeClientMemory internal constructor(
    private val prefs: SharedPreferences,
    private val now: () -> Long,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
        System::currentTimeMillis,
    )

    private data class Refusals(val count: Int, val lastAtMs: Long)

    internal fun order(clients: List<InnertubeClient>): List<InnertubeClient> = clients.sortedBy(::isResting)

    @Synchronized
    internal fun served(client: InnertubeClient, refused: List<InnertubeClient>) {
        refused.filter { it.clientName != client.clientName }.forEach(::refuse)
        if (prefs.contains(client.key)) prefs.edit().remove(client.key).apply()
    }

    @Synchronized
    internal fun refuse(client: InnertubeClient) {
        val count = (read(client)?.count ?: 0) + 1
        prefs.edit().putString(client.key, "$count:${now()}").apply()
    }

    private fun isResting(client: InnertubeClient): Boolean {
        val refusals = read(client) ?: return false
        val rest = RESTS_MS[(refusals.count - 1).coerceIn(RESTS_MS.indices)]
        return now() - refusals.lastAtMs in 0 until rest
    }

    private fun read(client: InnertubeClient): Refusals? {
        val parts = prefs.getString(client.key, null)?.split(':') ?: return null
        return Refusals(
            count = parts.getOrNull(0)?.toIntOrNull() ?: return null,
            lastAtMs = parts.getOrNull(1)?.toLongOrNull() ?: return null,
        )
    }

    /** A new version of a client starts without its predecessor's record. */
    private val InnertubeClient.key: String get() = "$clientName@${fixedVersion.orEmpty()}"

    private companion object {
        const val PREFS = "inami_youtube_clients"
        const val MINUTE_MS = 60_000L
        val RESTS_MS = listOf(5 * MINUTE_MS, 20 * MINUTE_MS, 60 * MINUTE_MS, 6 * 60 * MINUTE_MS)
    }
}
