package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.common.EnhancedLrc
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater

internal object WordSyncedLyrics {

    private val KRC_KEY = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
    private const val KRC_MAGIC = "krc1"
    private val KRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val KRC_WORD = Regex("""<(\d+),(\d+),-?\d+>""")
    private val YRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD = Regex("""\((\d+),(\d+),-?\d+\)""")
    private val WORD_STAMP = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

    fun decodeKrc(base64: String): String? = runCatching {
        val bytes = Base64.getMimeDecoder().decode(base64)
        if (bytes.size <= KRC_MAGIC.length || String(bytes, 0, KRC_MAGIC.length, Charsets.US_ASCII) != KRC_MAGIC) {
            return null
        }
        val scrambled = bytes.copyOfRange(KRC_MAGIC.length, bytes.size)
        for (index in scrambled.indices) {
            scrambled[index] = (scrambled[index].toInt() xor KRC_KEY[index % KRC_KEY.size]).toByte()
        }
        inflate(scrambled).toString(Charsets.UTF_8).removePrefix("﻿")
    }.getOrNull()

    fun krcToEnhancedLrc(krc: String): String? = convert(krc, KRC_LINE, KRC_WORD, relativeWords = true)

    fun yrcToEnhancedLrc(yrc: String): String? = convert(yrc, YRC_LINE, YRC_WORD, relativeWords = false)

    fun stripWordStamps(lyrics: String): String = lyrics.replace(WORD_STAMP, "")

    private fun convert(source: String, linePattern: Regex, wordPattern: Regex, relativeWords: Boolean): String? {
        val lines = source.lineSequence().mapNotNull { raw ->
            val line = linePattern.find(raw.trim()) ?: return@mapNotNull null
            val lineStart = line.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val body = line.groupValues[3]
            val words = wordPattern.findAll(body).toList()
            if (words.isEmpty()) return@mapNotNull null
            buildString {
                append(stamp(lineStart, '[', ']'))
                var endMs = lineStart
                words.forEachIndexed { index, word ->
                    val offset = word.groupValues[1].toLong()
                    val start = if (relativeWords) lineStart + offset else offset
                    endMs = start + word.groupValues[2].toLong()
                    append(stamp(start, '<', '>'))
                    append(body, word.range.last + 1, words.getOrNull(index + 1)?.range?.first ?: body.length)
                }
                append(stamp(endMs, '<', '>'))
            }
        }.toList()
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun stamp(ms: Long, open: Char, close: Char): String = EnhancedLrc.stamp(ms, open, close)

    private fun inflate(data: ByteArray): ByteArray {
        val inflater = Inflater()
        return try {
            inflater.setInput(data)
            val output = ByteArrayOutputStream(data.size * 4)
            val buffer = ByteArray(8 * 1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } finally {
            inflater.end()
        }
    }
}
