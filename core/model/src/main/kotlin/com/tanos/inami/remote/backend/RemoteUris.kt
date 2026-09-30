package com.tanos.inami.remote.backend

import com.tanos.inami.remote.protocol.RemoteArtworkRef

object RemoteUris {
    const val SCHEME = "inami-remote"
    private const val PREFIX = "$SCHEME://"

    fun isRemote(uri: String?): Boolean = uri?.startsWith(PREFIX) == true

    fun song(deviceId: String, songId: String): String = "$PREFIX${encode(deviceId)}/song/${encode(songId)}"

    fun artwork(deviceId: String, ref: RemoteArtworkRef): String =
        "$PREFIX${encode(deviceId)}/artwork/${encode(ref.entity)}/${encode(ref.id)}?revision=${encode(ref.revision)}"

    /** (deviceId, songId) of a song URI, or null. */
    fun parseSong(uri: String): Pair<String, String>? {
        val parts = segments(uri) ?: return null
        if (parts.size != 3 || parts[1] != "song") return null
        val deviceId = decode(parts[0]) ?: return null
        val songId = decode(parts[2]) ?: return null
        return deviceId to songId
    }

    /** (deviceId, artwork reference) of an artwork URI, or null. */
    fun parseArtwork(uri: String): Pair<String, RemoteArtworkRef>? {
        if (!isRemote(uri)) return null
        val path = uri.removePrefix(PREFIX).substringBefore('?')
        val query = uri.substringAfter('?', missingDelimiterValue = "")
        val parts = path.split('/')
        if (parts.size != 4 || parts[1] != "artwork" || !query.startsWith("revision=")) return null
        val deviceId = decode(parts[0]) ?: return null
        val entity = decode(parts[2]) ?: return null
        val id = decode(parts[3]) ?: return null
        val encodedRevision = query.removePrefix("revision=")
        val revision = if (encodedRevision.isEmpty()) "" else decode(encodedRevision) ?: return null
        return deviceId to RemoteArtworkRef(entity, id, revision)
    }

    private fun segments(uri: String): List<String>? =
        if (isRemote(uri) && '?' !in uri) uri.removePrefix(PREFIX).split('/') else null

    private fun encode(value: String): String = buildString {
        for (byte in value.encodeToByteArray()) {
            val char = (byte.toInt() and 0xff).toChar()
            if (char.isLetterOrDigit() && char.code < 0x80 || char in "-._~") {
                append(char)
            } else {
                append('%').append(HEX[(byte.toInt() shr 4) and 0xf]).append(HEX[byte.toInt() and 0xf])
            }
        }
    }

    private fun decode(value: String): String? {
        if (value.isEmpty()) return null
        val bytes = ArrayList<Byte>(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%') {
                if (index + 2 >= value.length) return null
                val high = HEX.indexOf(value[index + 1].uppercaseChar())
                val low = HEX.indexOf(value[index + 2].uppercaseChar())
                if (high < 0 || low < 0) return null
                bytes += ((high shl 4) or low).toByte()
                index += 3
            } else {
                if (char.code >= 0x80 || !(char.isLetterOrDigit() || char in "-._~")) return null
                bytes += char.code.toByte()
                index++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private const val HEX = "0123456789ABCDEF"
}
