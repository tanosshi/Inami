package com.tanos.inami.data.scan

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset

internal data class DsdFileTags(
    val container: String,
    val dsdRateHz: Int,
    val channelCount: Int,
    val durationMs: Long,
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val trackNumber: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val artwork: ByteArray? = null,
    val trackGainDb: Double? = null,
    val albumGainDb: Double? = null,
) {
    val mimeType: String get() = if (container == "dsf") "audio/x-dsf" else "audio/x-dff"
    val bitrate: Int get() = dsdRateHz * channelCount
}

internal object DsdTagReader {
    fun isDsdName(name: String?): Boolean =
        name?.substringAfterLast('.', "")?.lowercase() in DSD_EXTENSIONS

    fun read(channel: FileChannel): DsdFileTags? {
        val head = readAt(channel, 0, 16) ?: return null
        return when {
            String(head, 0, 4, Charsets.US_ASCII) == "DSD " -> readDsf(channel)
            String(head, 0, 4, Charsets.US_ASCII) == "FRM8" && String(head, 12, 4, Charsets.US_ASCII) == "DSD " ->
                readDff(channel)
            else -> null
        }
    }

    private fun readDsf(channel: FileChannel): DsdFileTags? {
        val header = readAt(channel, 0, 92)?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) } ?: return null
        val metadataOffset = header.getLong(20)
        val channels = header.getInt(52)
        val rate = header.getInt(56)
        val samples = header.getLong(64)
        if (channels <= 0 || rate <= 0) return null
        val base = DsdFileTags("dsf", rate, channels, samples * 1_000L / rate)
        if (metadataOffset <= 0 || metadataOffset >= channel.size()) return base
        val tag = readId3(channel, metadataOffset) ?: return base
        return base.withId3(tag)
    }

    private fun readDff(channel: FileChannel): DsdFileTags? {
        var position = 16L
        var rate = 0
        var channels = 0
        var dataBytes = 0L
        var diinTitle: String? = null
        var diinArtist: String? = null
        var id3: Map<String, Id3Value>? = null
        val size = channel.size()
        while (position + 12 <= size) {
            val chunk = readAt(channel, position, 12)?.let { ByteBuffer.wrap(it) } ?: break
            val id = String(chunk.array(), 0, 4, Charsets.US_ASCII)
            val length = chunk.getLong(4)
            val body = position + 12
            if (length < 0 || body + length > size + 1) break
            when (id) {
                "PROP" -> {
                    val prop = readAt(channel, body, length.toInt().coerceAtMost(MAX_PROP_BYTES))
                        ?.let { ByteBuffer.wrap(it) }
                    var sub = 4
                    while (prop != null && sub + 12 <= prop.limit()) {
                        val subId = String(prop.array(), sub, 4, Charsets.US_ASCII)
                        val subLength = prop.getLong(sub + 4).toInt()
                        when (subId) {
                            "FS  " -> rate = prop.getInt(sub + 12)
                            "CHNL" -> channels = prop.getShort(sub + 12).toInt() and 0xFFFF
                        }
                        sub += 12 + subLength + (subLength and 1)
                    }
                }
                "DSD ", "DST " -> dataBytes = length
                "DIIN" -> {
                    val diin = readAt(channel, body, length.toInt().coerceAtMost(MAX_PROP_BYTES))
                    if (diin != null) {
                        diinTitle = diinText(diin, "DITI")
                        diinArtist = diinText(diin, "DIAR")
                    }
                }
                "ID3 " -> id3 = readId3(channel, body)
            }
            position = body + length + (length and 1)
        }
        if (rate <= 0 || channels <= 0) return null
        val durationMs = dataBytes / channels * 8L * 1_000L / rate
        val base = DsdFileTags("dff", rate, channels, durationMs, title = diinTitle, artist = diinArtist)
        return id3?.let { base.withId3(it) } ?: base
    }

    private fun diinText(diin: ByteArray, wanted: String): String? {
        val buffer = ByteBuffer.wrap(diin)
        var offset = 0
        while (offset + 12 <= diin.size) {
            val id = String(diin, offset, 4, Charsets.US_ASCII)
            val length = buffer.getLong(offset + 4).toInt()
            if (id == wanted && offset + 16 <= diin.size) {
                val count = buffer.getInt(offset + 12).coerceIn(0, diin.size - offset - 16)
                return String(diin, offset + 16, count, Charsets.ISO_8859_1).trim().takeIf(String::isNotEmpty)
            }
            offset += 12 + length + (length and 1)
        }
        return null
    }

    private fun DsdFileTags.withId3(tag: Map<String, Id3Value>): DsdFileTags {
        fun text(vararg ids: String) = ids.firstNotNullOfOrNull { (tag[it] as? Id3Value.Text)?.value?.takeIf(String::isNotBlank) }
        val gains = tag.values.filterIsInstance<Id3Value.UserText>().associate { it.description.uppercase() to it.value }
        return copy(
            title = text("TIT2", "TT2") ?: title,
            artist = text("TPE1", "TP1") ?: artist,
            albumArtist = text("TPE2", "TP2"),
            album = text("TALB", "TAL"),
            trackNumber = text("TRCK", "TRK")?.substringBefore('/')?.trim()?.toIntOrNull(),
            year = text("TDRC", "TYER", "TYE")?.take(4)?.toIntOrNull(),
            genre = text("TCON", "TCO")?.let(::cleanGenre),
            artwork = (tag["APIC"] as? Id3Value.Picture)?.data ?: (tag["PIC"] as? Id3Value.Picture)?.data,
            trackGainDb = gains["REPLAYGAIN_TRACK_GAIN"]?.toGainDb(),
            albumGainDb = gains["REPLAYGAIN_ALBUM_GAIN"]?.toGainDb(),
        )
    }

    private fun String.toGainDb(): Double? = substringBefore("dB").substringBefore("db").trim().toDoubleOrNull()

    private fun cleanGenre(raw: String): String? = raw.replace(Regex("^\\(\\d+\\)"), "").trim().ifEmpty { null }

    internal sealed interface Id3Value {
        data class Text(val value: String) : Id3Value
        data class UserText(val description: String, val value: String) : Id3Value
        class Picture(val data: ByteArray) : Id3Value
    }

    private fun readId3(channel: FileChannel, offset: Long): Map<String, Id3Value>? {
        val header = readAt(channel, offset, 10) ?: return null
        if (String(header, 0, 3, Charsets.US_ASCII) != "ID3") return null
        val version = header[3].toInt()
        val flags = header[5].toInt()
        val size = synchsafe(header, 6)
        if (size <= 0 || size > MAX_TAG_BYTES) return null
        var body = readAt(channel, offset + 10, size) ?: return null
        if (flags and 0x80 != 0 && version < 4) body = deunsynchronise(body)
        return parseFrames(body, version, extendedHeader = flags and 0x40 != 0)
    }

    internal fun parseFrames(body: ByteArray, version: Int, extendedHeader: Boolean): Map<String, Id3Value> {
        val frames = mutableMapOf<String, Id3Value>()
        val idLength = if (version == 2) 3 else 4
        val headerLength = if (version == 2) 6 else 10
        var offset = if (extendedHeader && version >= 3) {
            if (version == 4) synchsafe(body, 0) else ByteBuffer.wrap(body, 0, 4).int + 4
        } else {
            0
        }
        while (offset + headerLength <= body.size) {
            if (body[offset].toInt() == 0) break
            val id = String(body, offset, idLength, Charsets.US_ASCII)
            val size = when (version) {
                2 -> (body[offset + 3].toInt() and 0xFF shl 16) or (body[offset + 4].toInt() and 0xFF shl 8) or
                    (body[offset + 5].toInt() and 0xFF)
                4 -> synchsafe(body, offset + 4)
                else -> ByteBuffer.wrap(body, offset + 4, 4).int
            }
            val start = offset + headerLength
            if (size <= 0 || start + size > body.size) break
            var data = body.copyOfRange(start, start + size)
            if (version == 4 && body[offset + 9].toInt() and 0x02 != 0) data = deunsynchronise(data)
            when {
                id == "TXXX" -> parseUserText(data)?.let { frames["TXXX:${it.description}"] = it }
                id.startsWith("T") -> decodeText(data)?.let { frames[id] = Id3Value.Text(it) }
                id == "APIC" -> parsePicture(data, legacy = false)?.let { frames.putIfAbsent(id, it) }
                id == "PIC" -> parsePicture(data, legacy = true)?.let { frames.putIfAbsent(id, it) }
            }
            offset = start + size
        }
        return frames
    }

    private fun decodeText(data: ByteArray): String? {
        if (data.isEmpty()) return null
        return String(data, 1, data.size - 1, charsetFor(data[0].toInt()))
            .trimEnd('\u0000')
            .substringBefore('\u0000')
            .trim()
            .takeIf(String::isNotEmpty)
    }

    private fun parseUserText(data: ByteArray): Id3Value.UserText? {
        if (data.size < 2) return null
        val encoding = data[0].toInt()
        val terminator = terminatorAt(data, 1, encoding) ?: return null
        val charset = charsetFor(encoding)
        val description = String(data, 1, terminator - 1, charset).trim()
        val valueStart = terminator + if (encoding == 1 || encoding == 2) 2 else 1
        if (valueStart > data.size) return null
        val value = String(data, valueStart, data.size - valueStart, charset).trimEnd('\u0000').trim()
        return Id3Value.UserText(description, value)
    }

    private fun parsePicture(data: ByteArray, legacy: Boolean): Id3Value.Picture? {
        if (data.size < 4) return null
        val encoding = data[0].toInt()
        var index = if (legacy) 4 else (data.indexOf(0.toByte(), 1).takeIf { it > 0 } ?: return null) + 1
        index += 1 // picture type
        val terminator = terminatorAt(data, index, encoding) ?: return null
        index = terminator + if (encoding == 1 || encoding == 2) 2 else 1
        if (index >= data.size) return null
        return Id3Value.Picture(data.copyOfRange(index, data.size))
    }

    private fun terminatorAt(data: ByteArray, from: Int, encoding: Int): Int? {
        if (encoding == 1 || encoding == 2) {
            var i = from
            while (i + 1 < data.size) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i
                i += 2
            }
            return null
        }
        return data.indexOf(0.toByte(), from).takeIf { it >= 0 }
    }

    private fun ByteArray.indexOf(value: Byte, from: Int): Int {
        for (i in from until size) if (this[i] == value) return i
        return -1
    }

    private fun charsetFor(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun synchsafe(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0x7F shl 21) or (data[offset + 1].toInt() and 0x7F shl 14) or
            (data[offset + 2].toInt() and 0x7F shl 7) or (data[offset + 3].toInt() and 0x7F)

    private fun deunsynchronise(data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var length = 0
        var i = 0
        while (i < data.size) {
            out[length++] = data[i]
            if (data[i] == 0xFF.toByte() && i + 1 < data.size && data[i + 1].toInt() == 0) i++
            i++
        }
        return out.copyOf(length)
    }

    private fun readAt(channel: FileChannel, position: Long, length: Int): ByteArray? {
        if (length <= 0 || position < 0 || position + length > channel.size()) return null
        val buffer = ByteBuffer.allocate(length)
        var read = 0
        while (read < length) {
            val count = channel.read(buffer, position + read)
            if (count <= 0) return null
            read += count
        }
        return buffer.array()
    }

    private val DSD_EXTENSIONS = setOf("dsf", "dff")
    private const val MAX_TAG_BYTES = 32 * 1024 * 1024
    private const val MAX_PROP_BYTES = 64 * 1024
}
