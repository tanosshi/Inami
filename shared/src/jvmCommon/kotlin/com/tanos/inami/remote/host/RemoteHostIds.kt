package com.tanos.inami.remote.host

import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.RemoteHostPlaylistRow
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.server.RemoteServerException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/** A revision derived from [fields]; each field is length-prefixed, so no two field lists hash alike. */
fun logicalHash(vararg fields: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fields.forEach { digest.addField(it) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun MessageDigest.addField(value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    update(ByteBuffer.allocate(4).putInt(bytes.size).array())
    update(bytes)
}

/** A host's numeric ID from the wire; anything else is an invalid request. */
fun remoteId(value: String): Long = value.toLongOrNull()
    ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)

fun pageLimit(value: Int): Int = value.also { require(it in 1..500) }

/** Content is checked inside the same Room transaction as a mutation; local edits cannot bypass it. */
open class RemotePlaylistRevisions(private val dao: PlaylistDao) {
    private data class Entry(val fingerprint: String, val revision: Long)
    private val entries = mutableMapOf<Long, Entry>()
    private val clock = AtomicLong(System.currentTimeMillis())

    suspend fun revision(row: RemoteHostPlaylistRow, forceAdvance: Boolean = false): Long {
        val playlist = row.playlist
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(playlist.id.toString(), playlist.name, playlist.createdAtSec.toString(),
            playlist.isSmart.toString(), playlist.customArtworkUri.orEmpty(), row.trackCount.toString(), row.durationMs.toString(), row.source, row.syncState.orEmpty()).forEach { digest.addField(it) }
        var position = -1
        var songId = 0L
        while (true) {
            val items = dao.remoteItems(playlist.id, position, songId, 500)
            if (items.isEmpty()) break
            items.forEach {
                digest.addField(it.songId.toString()); digest.addField(it.position.toString()); digest.addField(it.addedAtSec.toString())
            }
            position = items.last().position
            songId = items.last().songId
            if (items.size < 500) break
        }
        val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }
        return synchronized(entries) {
            val old = entries[playlist.id]
            if (!forceAdvance && old?.fingerprint == fingerprint) old.revision else clock.incrementAndGet().also {
                entries[playlist.id] = Entry(fingerprint, it)
            }
        }
    }
}
