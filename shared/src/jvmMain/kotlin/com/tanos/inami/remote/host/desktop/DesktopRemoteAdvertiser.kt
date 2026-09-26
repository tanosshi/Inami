package com.tanos.inami.remote.host.desktop

import com.tanos.inami.remote.discovery.DesktopRemoteDiscovery
import com.tanos.inami.remote.protocol.INAMI_REMOTE_PROTOCOL_VERSION
import com.tanos.inami.remote.protocol.RemotePlatform
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Announces this PC as an Inami host on its LAN while it is hosting (D9). The announcement carries only
 * the public protocol fields (ID, name, protocol version, pairing required), never library or account data.
 * Registering and withdrawing block for a moment: call them from an IO thread.
 */
class DesktopRemoteAdvertiser(
    private val addresses: () -> List<InetAddress> = ::lanAddresses,
    private val announce: (InetAddress, ServiceInfo) -> AutoCloseable = ::jmdnsAnnouncement,
) : AutoCloseable {
    private data class Configuration(val deviceId: String, val name: String, val port: Int)

    private val currentError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = currentError.asStateFlow()
    private var active: Configuration? = null
    private var announcements: List<AutoCloseable> = emptyList()

    @Synchronized fun start(deviceId: String, name: String, port: Int) {
        val configuration = Configuration(deviceId, name, port)
        if (active == configuration) return
        stop()
        val started = mutableListOf<AutoCloseable>()
        for (address in addresses()) {
            try {
                started += announce(address, serviceInfo(configuration))
            } catch (_: Exception) {
                // Another interface may still work; the error below covers the case where none does.
            }
        }
        announcements = started
        active = configuration
        currentError.value = if (started.isEmpty()) "Nearby devices can't find this PC automatically. Connect with its address instead." else null
    }

    @Synchronized fun stop() {
        announcements.forEach { runCatching { it.close() } }
        announcements = emptyList()
        active = null
        currentError.value = null
    }

    override fun close() = stop()

    private fun serviceInfo(configuration: Configuration): ServiceInfo = ServiceInfo.create(
        DesktopRemoteDiscovery.SERVICE_TYPE, dnsName(configuration.name), configuration.port, 0, 0,
        mapOf(
            "id" to configuration.deviceId,
            "name" to dnsName(configuration.name, 180),
            "version" to INAMI_REMOTE_PROTOCOL_VERSION.toString(),
            "pairingRequired" to "true",
            "platform" to RemotePlatform.WINDOWS.name,
        ),
    )

    companion object {
        /** A DNS-SD label: no control characters, at most [maxBytes] UTF-8 bytes, never split inside a character. */
        fun dnsName(value: String, maxBytes: Int = 63): String {
            val clean = value.filterNot(Char::isISOControl).trim().ifBlank { "Inami" }
            val out = StringBuilder()
            var bytes = 0
            var index = 0
            while (index < clean.length) {
                val codePoint = clean.codePointAt(index)
                val size = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
                if (bytes + size > maxBytes) break
                out.appendCodePoint(codePoint)
                bytes += size
                index += Character.charCount(codePoint)
            }
            return out.toString().trim().ifBlank { "Inami" }
        }

        private fun jmdnsAnnouncement(address: InetAddress, info: ServiceInfo): AutoCloseable {
            val dns = JmDNS.create(address)
            try {
                dns.registerService(info)
            } catch (failure: Exception) {
                runCatching { dns.close() }
                throw failure
            }
            return AutoCloseable {
                try { dns.unregisterAllServices() } finally { dns.close() }
            }
        }

        /** IPv4 LAN addresses of this PC's active, non-loopback, non-virtual interfaces. */
        fun lanAddresses(): List<InetAddress> = try {
            Collections.list(NetworkInterface.getNetworkInterfaces()).asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .distinctBy { it.hostAddress }
                .take(MAX_INTERFACES)
                .toList()
        } catch (_: Exception) {
            emptyList()
        }

        private const val MAX_INTERFACES = 4
    }
}
