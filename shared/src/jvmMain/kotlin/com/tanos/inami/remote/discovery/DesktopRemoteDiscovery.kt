package com.tanos.inami.remote.discovery

import com.tanos.inami.remote.session.DiscoveredRemoteDevice
import com.tanos.inami.remote.session.RemoteDiscovery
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

        internal fun parse(record: MdnsRecord): DiscoveredRemoteDevice? = RemoteMdns.parse(record)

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

internal interface MdnsListener {
    fun resolved(record: MdnsRecord)
    fun removed(name: String)
}

internal fun interface MdnsBrowserFactory {
    fun open(address: InetAddress, listener: MdnsListener): AutoCloseable
}
