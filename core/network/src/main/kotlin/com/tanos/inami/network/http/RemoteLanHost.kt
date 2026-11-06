package com.tanos.inami.network.http

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import okhttp3.Dns

/**
 * Inami Remote talks plain HTTP to other devices on the same network, but the app's network security
 * config blocks cleartext everywhere, and it can only allow named hosts, never address ranges. LAN
 * addresses are therefore wrapped in a name under the reserved `.internal` TLD (allowed for cleartext in
 * `network_security_config.xml`) and turned back into the address by [RemoteLanDns]. Only private,
 * link-local and loopback addresses are wrapped or unwrapped, so the exception never reaches the internet.
 */
object RemoteLanHost {
    const val DOMAIN = "lan.inami.internal"
    private const val V6_PREFIX = "v6-"

    /** The cleartext-allowed name for a LAN address literal, or [host] itself when it isn't one. */
    fun wrap(host: String): String {
        val address = literal(host)?.takeIf(::isLan) ?: return host
        val label = when (address) {
            is Inet4Address -> address.hostAddress.orEmpty().replace('.', '-')
            else -> V6_PREFIX + address.address.joinToString("") { "%02x".format(it) }
        }
        return "$label.$DOMAIN"
    }

    /** The LAN address a wrapped name stands for, or null for any other name. */
    fun unwrap(hostname: String): InetAddress? {
        val name = hostname.lowercase().removeSuffix(".")
        if (!name.endsWith(".$DOMAIN")) return null
        val label = name.removeSuffix(".$DOMAIN")
        if (label.isEmpty() || '.' in label) return null
        val address = if (label.startsWith(V6_PREFIX)) {
            val hex = label.removePrefix(V6_PREFIX)
            if (hex.length != 32 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
            InetAddress.getByAddress(ByteArray(16) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() })
        } else {
            val parts = label.split('-')
            if (parts.size != 4) return null
            val bytes = parts.map { part -> part.toIntOrNull()?.takeIf { part.length in 1..3 && it in 0..255 } ?: return null }
            InetAddress.getByAddress(ByteArray(4) { bytes[it].toByte() })
        }
        return address.takeIf(::isLan)
    }

    private fun literal(host: String): InetAddress? {
        val bare = host.removePrefix("[").removeSuffix("]").substringBefore('%')
        val ipv4 = bare.split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 } }
        val ipv6 = ':' in bare && bare.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!ipv4 && !ipv6) return null
        return try { InetAddress.getByName(bare) } catch (_: Exception) { null }
    }

    private fun isLan(address: InetAddress): Boolean =
        address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
            (address is Inet6Address && (address.address[0].toInt() and 0xFE) == 0xFC)
}

/** Resolves [RemoteLanHost] names locally; every other name goes to [fallback]. */
class RemoteLanDns(private val fallback: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        RemoteLanHost.unwrap(hostname)?.let(::listOf) ?: fallback.lookup(hostname)
}
