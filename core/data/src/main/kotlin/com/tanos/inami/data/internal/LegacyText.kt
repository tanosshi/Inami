package com.tanos.inami.data.internal

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Reads text files that don't say how they are written. Older lyrics files come in the usual encoding of their
 * country, which only shows in how sensible the result looks.
 */
internal object LegacyText {
    fun decode(bytes: ByteArray): String {
        marked(bytes)?.let { return it }
        strict(bytes, Charsets.UTF_8)?.let { return it }
        utf16WithoutMark(bytes)?.let { return it }
        val best = if (hasPairedHighBytes(bytes)) {
            (EAST_ASIAN.mapNotNull { name -> readable(bytes, name)?.let { it to eastAsianScore(it) } } +
                listOfNotNull(cyrillic(bytes)))
                .maxByOrNull { it.second }?.takeIf { it.second > 0.0 }?.first
        } else {
            null
        }
        return best ?: String(bytes, charsetOrNull("windows-1252") ?: Charsets.ISO_8859_1)
    }

    private fun marked(bytes: ByteArray): String? {
        fun startsWith(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
        return when {
            startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> null
        }
    }

    /** Time stamps and line ends are plain characters, so half of their bytes are zero. */
    private fun utf16WithoutMark(bytes: ByteArray): String? {
        if (bytes.size < 4 || bytes.size % 2 != 0) return null
        var even = 0
        var odd = 0
        bytes.forEachIndexed { index, byte -> if (byte == ZERO) if (index % 2 == 0) even++ else odd++ }
        val wanted = bytes.size / 20
        return when {
            odd > wanted && odd > even * 4 -> strict(bytes, Charsets.UTF_16LE)
            even > wanted && even > odd * 4 -> strict(bytes, Charsets.UTF_16BE)
            else -> null
        }
    }

    /** Accented letters of western languages stand alone between plain ones; other scripts fill whole words. */
    private fun hasPairedHighBytes(bytes: ByteArray): Boolean {
        var high = 0
        var paired = 0
        for (index in bytes.indices) {
            if (bytes[index] >= 0) continue
            high++
            if (bytes.getOrElse(index - 1) { 0 } < 0 || bytes.getOrElse(index + 1) { 0 } < 0) paired++
        }
        return high > 0 && paired * 2 > high
    }

    private fun eastAsianScore(text: String): Double {
        val hasHangul = text.any { it in HANGUL }
        var count = 0
        var score = 0.0
        for (char in text) {
            if (char.code < 0x80) continue
            count++
            score += when {
                char in KANA -> 3.0
                char in HANGUL -> 2.0
                char in COMMON_IDEOGRAPHS -> if (hasHangul) -1.0 else 4.0
                char in IDEOGRAPHS -> if (hasHangul) -1.0 else 1.0
                char in PUNCTUATION -> 0.5
                else -> -3.0
            }
        }
        return if (count == 0) 0.0 else score / count
    }

    private fun cyrillic(bytes: ByteArray): Pair<String, Double>? {
        val high = bytes.count { it < 0 }
        val letters = bytes.count { (it.toInt() and 0xFF) >= 0xC0 }
        if (letters < high * 0.95) return null
        return readable(bytes, "windows-1251")?.let { it to CYRILLIC_SCORE }
    }

    private fun readable(bytes: ByteArray, name: String): String? = charsetOrNull(name)?.let { strict(bytes, it) }

    private fun charsetOrNull(name: String): Charset? = runCatching { Charset.forName(name) }.getOrNull()

    private fun strict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private const val ZERO: Byte = 0
    private const val CYRILLIC_SCORE = 1.7
    private val EAST_ASIAN = listOf("Shift_JIS", "EUC-JP", "GB18030", "Big5", "EUC-KR")
    private val KANA = '\u3041'..'\u30FE'
    private val HANGUL = '\uAC00'..'\uD7A3'
    private val IDEOGRAPHS = '\u4E00'..'\u9FFF'
    private val PUNCTUATION = '\u3000'..'\u3020'

    /** The characters most songs are full of, in both Chinese scripts. */
    private const val COMMON_IDEOGRAPHS =
        "的一是不了在人有我他这這们們你来來到爱愛心想要会會就说說没沒天地上下大小中出为為个個时時过過还還能那得着自己" +
            "生好多如果却卻只看见見听聽让讓谁誰再别別走开開无無梦夢夜风風雨花月日年今明知道什么麼怎样樣因为所以后後前里裡" +
            "情感觉覺快乐樂泪淚世界永远遠回手眼吗嗎吧啊曾经經对對和都也很太真又把被给給从從离離等间間"
}
