package com.tanos.inami.data.fonts

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.Charset

/** What Inami needs from a TrueType/OpenType file: its family name, weight, slant and whether it is variable. */
internal data class FontFileInfo(
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val variable: Boolean,
) {
    companion object {
        fun read(file: File): FontFileInfo? = runCatching {
            RandomAccessFile(file, "r").use { raf -> parse(TableReader(raf)) }
        }.getOrNull()

        fun parse(bytes: ByteArray): FontFileInfo? = runCatching { parse(TableReader(bytes)) }.getOrNull()

        private fun parse(reader: TableReader): FontFileInfo? {
            val header = reader.read(0, 12)
            if (sniff(header) != FontFileKind.SFNT) return null
            val tableCount = header.getShort(4).toInt() and 0xFFFF
            if (tableCount == 0 || tableCount > MAX_TABLES) return null
            val directory = reader.read(12, tableCount * 16)
            val tables = HashMap<String, Pair<Long, Int>>(tableCount)
            for (i in 0 until tableCount) {
                val base = i * 16
                val tag = String(ByteArray(4) { directory.get(base + it) }, Charsets.ISO_8859_1)
                val offset = directory.getInt(base + 8).toLong() and 0xFFFFFFFFL
                val length = directory.getInt(base + 12)
                tables[tag] = offset to length
            }
            val name = tables["name"]?.let { (offset, length) ->
                familyName(reader.read(offset, length.coerceAtMost(MAX_NAME_TABLE)))
            } ?: return null
            var weight = 400
            var italic = false
            tables["OS/2"]?.let { (offset, length) ->
                if (length >= 64) {
                    val os2 = reader.read(offset, 64)
                    weight = (os2.getShort(4).toInt() and 0xFFFF).takeIf { it in 1..1000 } ?: 400
                    italic = os2.getShort(62).toInt() and 0x1 != 0
                }
            }
            return FontFileInfo(name, weight, italic, variable = "fvar" in tables)
        }

        /** Prefers the typographic family (ID 16) so "Inter Bold" and "Inter" land in one family. */
        private fun familyName(table: ByteBuffer): String? {
            val count = table.getShort(2).toInt() and 0xFFFF
            val stringBase = table.getShort(4).toInt() and 0xFFFF
            var best: String? = null
            var bestScore = -1
            for (i in 0 until count) {
                val record = 6 + i * 12
                if (record + 12 > table.limit()) break
                val platform = table.getShort(record).toInt() and 0xFFFF
                val language = table.getShort(record + 4).toInt() and 0xFFFF
                val nameId = table.getShort(record + 6).toInt() and 0xFFFF
                if (nameId != 1 && nameId != 16) continue
                val length = table.getShort(record + 8).toInt() and 0xFFFF
                val start = stringBase + (table.getShort(record + 10).toInt() and 0xFFFF)
                if (length == 0 || start + length > table.limit()) continue
                val charset: Charset = when (platform) {
                    0, 3 -> Charsets.UTF_16BE
                    1 -> Charsets.ISO_8859_1
                    else -> continue
                }
                val score = (if (nameId == 16) 4 else 0) +
                    (if (platform == 3) 2 else 0) +
                    (if (platform == 1 && language == 0 || platform == 3 && language == 0x409) 1 else 0)
                if (score <= bestScore) continue
                val bytes = ByteArray(length) { table.get(start + it) }
                val text = String(bytes, charset).trim()
                if (text.isNotEmpty()) {
                    best = text
                    bestScore = score
                }
            }
            return best
        }

        private const val MAX_TABLES = 512
        private const val MAX_NAME_TABLE = 256 * 1024
    }
}

internal enum class FontFileKind { SFNT, COLLECTION, WEB_FONT, ZIP, UNKNOWN }

/** Recognises a download by its first bytes, since servers often send fonts as `application/octet-stream`. */
internal fun sniff(head: ByteBuffer): FontFileKind {
    if (head.limit() < 4) return FontFileKind.UNKNOWN
    return when (head.getInt(0)) {
        0x00010000, 0x4F54544F, 0x74727565 -> FontFileKind.SFNT // 1.0, "OTTO", "true"
        0x74746366 -> FontFileKind.COLLECTION // "ttcf"
        0x774F4646, 0x774F4632 -> FontFileKind.WEB_FONT // "wOFF", "wOF2"
        0x504B0304 -> FontFileKind.ZIP
        else -> FontFileKind.UNKNOWN
    }
}

internal fun sniff(bytes: ByteArray): FontFileKind = sniff(ByteBuffer.wrap(bytes, 0, minOf(bytes.size, 4)).slice())

private class TableReader private constructor(
    private val raf: RandomAccessFile?,
    private val bytes: ByteArray?,
) {
    constructor(raf: RandomAccessFile) : this(raf, null)
    constructor(bytes: ByteArray) : this(null, bytes)

    fun read(offset: Long, length: Int): ByteBuffer {
        require(offset >= 0 && length >= 0)
        if (bytes != null) {
            require(offset + length <= bytes.size)
            return ByteBuffer.wrap(bytes, offset.toInt(), length).slice()
        }
        val file = raf!!
        require(offset + length <= file.length())
        val buffer = ByteArray(length)
        file.seek(offset)
        file.readFully(buffer)
        return ByteBuffer.wrap(buffer)
    }
}
