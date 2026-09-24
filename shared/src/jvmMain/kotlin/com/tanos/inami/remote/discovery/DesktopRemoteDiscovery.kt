package com.tanos.inami.remote.discovery

import com.tanos.inami.remote.session.DiscoveredRemoteDevice
import com.tanos.inami.remote.session.RemoteDiscovery
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.session.RemoteTargetValidation
import com.tanos.inami.remote.session.RemoteTargetValidator
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Discovery is only a source of untrusted LAN hints. Pairing/bootstrap establish device identity.
 * start/stop are nonblocking; one IO worker owns every browser and closes even a late creation.
 */
class DesktopRemoteDiscovery internal constructor(
    private val addresses: () -> List<InetAddress>,
    private val factory: MdnsBrowserFactory,
    dispatcher: CoroutineDispatcher,
) : RemoteDiscovery, AutoCloseable {
    constructor() : this(::lanAddresses, JmDnsBrowserFactory, Dispatchers.IO)

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val signals = Channel<Long>(Channel.CONFLATED)
    private val devices = MutableStateFlow<List<DiscoveredRemoteDevice>>(emptyList())
    override val nearby = devices.asStateFlow()
    private val failure = MutableStateFlow<String?>(null)
    val error = failure.asStateFlow()
    private val records = LinkedHashMap<String, DiscoveredRemoteDevice>()
    private var epoch = 0L
    private var requested = false
    private var closed = false

    init {
        scope.launch {
            val browsers = mutableListOf<AutoCloseable>()
            try {
                for (version in signals) {
                    browsers.forEach(::closeBrowser)
                    browsers.clear()
                    if (synchronized(lock) { closed }) break
                    if (!isCurrent(version)) continue
                    val interfaces = try {
                        addresses().distinctBy { it.hostAddress }.take(MAX_INTERFACES)
                    } catch (_: Exception) {
                        reportFailure(version)
                        emptyList()
                    }
                    if (interfaces.isEmpty()) reportFailure(version)
                    for (address in interfaces) {
                        if (!isCurrent(version)) break
                        val source = address.hostAddress
                        val listener = object : MdnsListener {
                            override fun resolved(record: MdnsRecord) = accept(version, source, record)
                            override fun removed(name: String) = remove(version, source, name)
                        }
                        try {
                            // No cancellation between creation and ownership: stop invalidates the epoch.
                            val browser = factory.open(address, listener)
                            if (isCurrent(version)) browsers += browser else closeBrowser(browser)
                        } catch (_: Exception) {
                            reportFailure(version)
                        }
                    }
                }
            } finally {
                browsers.forEach(::closeBrowser)
                signals.close()
                scope.cancel()
            }
        }
    }

    override fun start() = synchronized(lock) {
        if (!closed && !requested) {
            requested = true
            failure.value = null
            signals.trySend(++epoch)
        }
        Unit
    }

    override fun stop() = synchronized(lock) {
        if (requested) {
            requested = false
            records.clear()
            devices.value = emptyList()
            failure.value = null
            signals.trySend(++epoch)
        }
        Unit
    }

    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            requested = false
            records.clear()
            devices.value = emptyList()
            failure.value = null
            signals.trySend(++epoch)
        }
        Unit
    }

    private fun isCurrent(version: Long) = synchronized(lock) { !closed && requested && epoch == version }

    private fun reportFailure(version: Long) = synchronized(lock) {
        if (isCurrent(version)) failure.value = "Nearby discovery is unavailable. Connect using Host/IP and Port."
    }

    private fun accept(version: Long, source: String, record: MdnsRecord) = synchronized(lock) {
        if (!isCurrent(version)) return@synchronized
        if (record.name.length !in 1..255) return@synchronized
        val key = source + "|" + record.name.lowercase()
        val parsed = parse(record)
        if (parsed == null) records.remove(key)
        else if (key in records || records.size < MAX_RECORDS) records[key] = parsed
        publish()
    }

    private fun remove(version: Long, source: String, name: String) = synchronized(lock) {
        if (isCurrent(version)) {
            records.remove(source + "|" + name.lowercase())
            publish()
        }
    }

    private fun publish() {
        // Keep another interface's advertisement when one source disappears.
        devices.value = records.values.distinctBy { it.id }
            .sortedWith(compareBy({ it.displayName.lowercase() }, { it.id }))
    }

    private fun closeBrowser(browser: AutoCloseable) {
        try { browser.close() } catch (_: Exception) { /* Manual connection is independent. */ }
    }

    companion object {
        const val SERVICE_TYPE = "_inami-remote._tcp.local."
        internal const val MAX_RECORDS = 128
        private const val MAX_INTERFACES = 8

        internal fun parse(record: MdnsRecord): DiscoveredRemoteDevice? {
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
            val target = record.addresses.asSequence().take(16).mapNotNull { host ->
                if (host.any { it !in '0'..'9' && it != '.' }) return@mapNotNull null
                val validated = (RemoteTargetValidator.validate(host, record.port) as? RemoteTargetValidation.Valid)?.target
                    ?: return@mapNotNull null
                val first = validated.host.substringBefore('.').toIntOrNull() ?: return@mapNotNull null
                validated.takeIf { first in 1..223 && first != 127 }
            }.filter(::isPrivate).firstOrNull() ?: return null
            // Only Android hosts exist in this protocol version; TXT cannot assert authenticated facts.
            return DiscoveredRemoteDevice(id, name, "ANDROID", target, version, pairing)
        }

        private fun isPrivate(target: RemoteTarget): Boolean {
            val parts = target.host.split('.').map(String::toInt)
            return parts[0] == 10 || parts[0] == 192 && parts[1] == 168 ||
                parts[0] == 172 && parts[1] in 16..31 || parts[0] == 169 && parts[1] == 254
        }

        private fun lanAddresses(): List<InetAddress> =
            Collections.list(NetworkInterface.getNetworkInterfaces()).asSequence()
                .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isAnyLocalAddress && !it.isLoopbackAddress && !it.isMulticastAddress }
                .sortedBy { if (it.isSiteLocalAddress || it.isLinkLocalAddress) 0 else 1 }
                .take(MAX_INTERFACES).toList()
    }
}

internal data class MdnsRecord(
    val name: String,
    val addresses: List<String>,
    val port: Int,
    val properties: Map<String, String>,
)

internal interface MdnsListener {
    fun resolved(record: MdnsRecord)
    fun removed(name: String)
}

internal fun interface MdnsBrowserFactory {
    fun open(address: InetAddress, listener: MdnsListener): AutoCloseable
}
