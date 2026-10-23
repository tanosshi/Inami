package com.tanos.inami.playback.queue

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import java.io.DataInputStream
import java.io.DataOutputStream

sealed interface QueueEntry {
    val mediaId: String

    data class Library(val songId: Long) : QueueEntry {
        override val mediaId: String get() = songId.toString()
    }

    /** [polished]: the names and cover were already cleaned up online, so a restore reuses them as saved. */
    data class Online(val spec: MediaItemSpec, val polished: Boolean = false) : QueueEntry {
        override val mediaId: String get() = spec.id
    }
}

data class SavedQueue(
    val revision: Long,
    val entries: List<QueueEntry>,
    val shuffleOrder: List<Int>,
)

data class SavedPosition(
    val revision: Long,
    val index: Int,
    val mediaId: String,
    val positionMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
)

internal object SavedQueueCodec {
    private const val QUEUE_MAGIC = 0x494E5121
    private const val POSITION_MAGIC = 0x494E5050
    private const val VERSION = 2
    private const val FIRST_VERSION = 1
    private const val TYPE_LIBRARY: Byte = 0
    private const val TYPE_ONLINE: Byte = 1

    fun writeQueue(out: DataOutputStream, queue: SavedQueue) {
        out.writeInt(QUEUE_MAGIC)
        out.writeInt(VERSION)
        out.writeLong(queue.revision)
        out.writeInt(queue.entries.size)
        queue.entries.forEach { entry ->
            when (entry) {
                is QueueEntry.Library -> {
                    out.writeByte(TYPE_LIBRARY.toInt())
                    out.writeLong(entry.songId)
                }
                is QueueEntry.Online -> {
                    out.writeByte(TYPE_ONLINE.toInt())
                    out.writeSpec(entry.spec)
                    out.writeBoolean(entry.polished)
                }
            }
        }
        out.writeInt(queue.shuffleOrder.size)
        queue.shuffleOrder.forEach(out::writeInt)
    }

    fun readQueue(input: DataInputStream): SavedQueue? {
        if (input.readInt() != QUEUE_MAGIC) return null
        val version = input.readInt()
        if (version !in FIRST_VERSION..VERSION) return null
        val revision = input.readLong()
        val entries = List(input.readInt()) {
            when (input.readByte()) {
                TYPE_LIBRARY -> QueueEntry.Library(input.readLong())
                TYPE_ONLINE -> QueueEntry.Online(input.readSpec(), polished = version >= 2 && input.readBoolean())
                else -> return null
            }
        }
        val shuffleOrder = List(input.readInt()) { input.readInt() }
        return SavedQueue(revision, entries, shuffleOrder)
    }

    fun writePosition(out: DataOutputStream, position: SavedPosition) {
        out.writeInt(POSITION_MAGIC)
        out.writeInt(VERSION)
        out.writeLong(position.revision)
        out.writeInt(position.index)
        out.writeUTF(position.mediaId)
        out.writeLong(position.positionMs)
        out.writeBoolean(position.shuffleEnabled)
        out.writeInt(position.repeatMode)
    }

    fun readPosition(input: DataInputStream): SavedPosition? {
        if (input.readInt() != POSITION_MAGIC || input.readInt() !in FIRST_VERSION..VERSION) return null
        return SavedPosition(
            revision = input.readLong(),
            index = input.readInt(),
            mediaId = input.readUTF(),
            positionMs = input.readLong(),
            shuffleEnabled = input.readBoolean(),
            repeatMode = input.readInt(),
        )
    }

    private fun DataOutputStream.writeSpec(spec: MediaItemSpec) {
        writeUTF(spec.id)
        writeUTF(spec.uri)
        writeUTF(spec.title)
        writeUTF(spec.artist)
        writeUTF(spec.album)
        writeNullableUTF(spec.artworkUri)
        writeUTF(spec.source.name)
        writeNullableUTF(spec.sourceUrl)
        writeNullableUTF(spec.sourceBackend)
        writeLong(spec.durationMs)
        writeNullableDouble(spec.trackGainDb)
        writeNullableDouble(spec.albumGainDb)
    }

    private fun DataInputStream.readSpec(): MediaItemSpec = MediaItemSpec(
        id = readUTF(),
        uri = readUTF(),
        title = readUTF(),
        artist = readUTF(),
        album = readUTF(),
        artworkUri = readNullableUTF(),
        source = SongSource.valueOf(readUTF()),
        sourceUrl = readNullableUTF(),
        sourceBackend = readNullableUTF(),
        durationMs = readLong(),
        trackGainDb = readNullableDouble(),
        albumGainDb = readNullableDouble(),
    )

    private fun DataOutputStream.writeNullableUTF(value: String?) {
        writeBoolean(value != null)
        if (value != null) writeUTF(value)
    }

    private fun DataInputStream.readNullableUTF(): String? = if (readBoolean()) readUTF() else null

    private fun DataOutputStream.writeNullableDouble(value: Double?) {
        writeBoolean(value != null)
        if (value != null) writeDouble(value)
    }

    private fun DataInputStream.readNullableDouble(): Double? = if (readBoolean()) readDouble() else null
}
