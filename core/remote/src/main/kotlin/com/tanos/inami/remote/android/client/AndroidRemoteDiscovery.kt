package com.tanos.inami.remote.android.client

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.tanos.inami.remote.discovery.MdnsRecord
import com.tanos.inami.remote.discovery.RemoteMdns
import com.tanos.inami.remote.session.DiscoveredRemoteDevice
import com.tanos.inami.remote.session.RemoteDiscovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Nearby Inami devices through NsdManager, only while the selector or Remote settings asks for them
 * (FOCUS §118). Announcements are untrusted hints; pairing and the connection check establish identity.
 * Resolves run one at a time, which every Android version supports.
 */
internal class AndroidRemoteDiscovery(context: Context) : RemoteDiscovery {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val found = MutableStateFlow<List<DiscoveredRemoteDevice>>(emptyList())
    override val nearby: StateFlow<List<DiscoveredRemoteDevice>> = found.asStateFlow()

    private val lock = Any()
    private var listener: NsdManager.DiscoveryListener? = null
    private var epoch = 0L
    private val devices = linkedMapOf<String, DiscoveredRemoteDevice>()
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    override fun start(): Unit = synchronized(lock) {
        if (listener != null || nsd == null) return@synchronized
        val version = ++epoch
        val created = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo): Unit = synchronized(lock) {
                if (version != epoch) return@synchronized
                if (waiting.size < MAX_WAITING) waiting.addLast(info)
                resolveNext(version)
            }

            override fun onServiceLost(info: NsdServiceInfo): Unit = synchronized(lock) {
                if (version != epoch) return@synchronized
                if (devices.remove(info.serviceName) != null) publish()
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int): Unit = synchronized(lock) {
                if (version == epoch) listener = null
            }

            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        listener = created
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, created) }.onFailure { listener = null }
    }

    override fun stop(): Unit = synchronized(lock) {
        epoch++
        listener?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        listener = null
        waiting.clear()
        resolving = false
        devices.clear()
        publish()
    }

    @Suppress("DEPRECATION")
    private fun resolveNext(version: Long) {
        if (resolving || nsd == null) return
        val next = waiting.removeFirstOrNull() ?: return
        resolving = true
        val callback = object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo): Unit = synchronized(lock) {
                if (version != epoch) return@synchronized
                resolving = false
                record(info)?.let(RemoteMdns::parse)?.let {
                    devices[info.serviceName] = it
                    while (devices.size > MAX_DEVICES) devices.remove(devices.keys.first())
                    publish()
                }
                resolveNext(version)
            }

            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int): Unit = synchronized(lock) {
                if (version != epoch) return@synchronized
                resolving = false
                resolveNext(version)
            }
        }
        runCatching { nsd.resolveService(next, callback) }.onFailure { resolving = false }
    }

    @Suppress("DEPRECATION")
    private fun record(info: NsdServiceInfo): MdnsRecord? {
        val address = info.host?.hostAddress ?: return null
        val properties = RemoteMdns.TXT_KEYS.mapNotNull { key ->
            val bytes = info.attributes[key] ?: return@mapNotNull null
            if (bytes.size > MAX_TXT_BYTES) return null
            key to bytes.toString(Charsets.UTF_8)
        }.toMap()
        return MdnsRecord(info.serviceName, listOf(address), info.port, properties)
    }

    private fun publish() {
        found.value = devices.values.toList()
    }

    private companion object {
        const val SERVICE_TYPE = "_inami-remote._tcp."
        const val MAX_DEVICES = 64
        const val MAX_WAITING = 64
        const val MAX_TXT_BYTES = 180
    }
}
