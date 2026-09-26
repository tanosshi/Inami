package com.tanos.inami.remote.discovery

import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.session.DiscoveredRemoteDevice
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.session.RemoteTargetValidation
import com.tanos.inami.remote.session.RemoteTargetValidator

/** One resolved DNS-SD announcement, reduced to the public protocol fields. */
data class MdnsRecord(
    val name: String,
    val addresses: List<String>,
    val port: Int,
    val properties: Map<String, String>,
)

/** How Inami hosts announce themselves on a LAN, and how an announcement becomes a nearby device. */
object RemoteMdns {
    /** The TXT keys a host sends; nothing else is read from an announcement. */
    val TXT_KEYS = listOf("id", "name", "version", "pairingRequired", "platform")

    /**
     * A nearby host from [record], or null when anything in it is malformed. TXT records are unauthenticated:
     * the name and platform are only shown until the connection's own identity check.
     */
    fun parse(record: MdnsRecord): DiscoveredRemoteDevice? {
        fun text(key: String, limit: Int): String? = record.properties[key]?.takeIf {
            it.length <= limit && it.toByteArray(Charsets.UTF_8).size <= limit && it.none(Char::isISOControl)
        }
        val id = text("id", 128)?.takeIf { it.isNotBlank() && it.none(Char::isWhitespace) } ?: return null
        val name = if ("name" in record.properties) text("name", 180)?.trim() ?: return null else record.name
        if (name.isBlank() || name.any(Char::isISOControl)) return null
        val version = if ("version" in record.properties) {
            val value = text("version", 9) ?: return null
            if (value.isEmpty() || value.any { it !in '0'..'9' }) return null
            value.toIntOrNull()?.takeIf { it > 0 } ?: return null
        } else null
        val pairing = when (text("pairingRequired", 5)) {
            "true", null -> true
            "false" -> false
            else -> return null
        }
        if ("pairingRequired" in record.properties && text("pairingRequired", 5) == null) return null
        // Hosts from before Windows hosting existed were all phones and don't say.
        val platform = text("platform", 16)?.takeIf { value -> RemotePlatform.entries.any { it.name == value } }
            ?: RemotePlatform.ANDROID.name
        val target = record.addresses.asSequence().take(16).mapNotNull { host ->
            if (host.any { it !in '0'..'9' && it != '.' }) return@mapNotNull null
            val validated = (RemoteTargetValidator.validate(host, record.port) as? RemoteTargetValidation.Valid)?.target
                ?: return@mapNotNull null
            val first = validated.host.substringBefore('.').toIntOrNull() ?: return@mapNotNull null
            validated.takeIf { first in 1..223 && first != 127 }
        }.filter(::isPrivate).firstOrNull() ?: return null
        return DiscoveredRemoteDevice(id, name, platform, target, version, pairing)
    }

    private fun isPrivate(target: RemoteTarget): Boolean {
        val parts = target.host.split('.').map(String::toInt)
        return parts[0] == 10 || parts[0] == 192 && parts[1] == 168 ||
            parts[0] == 172 && parts[1] in 16..31 || parts[0] == 169 && parts[1] == 254
    }
}
