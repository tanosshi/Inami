package com.tanos.inami.remote.discovery

import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceListener

/**
 * JmDNS 3.6.3 installs its own resolver with addServiceListener; never block its callback thread.
 * While browsing, its mDNS responder announces the local host name, but no Inami service or data.
 */
internal object JmDnsBrowserFactory : MdnsBrowserFactory {
    override fun open(address: InetAddress, listener: MdnsListener): AutoCloseable {
        val dns = JmDNS.create(address)
        val adapter = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) = Unit

            override fun serviceRemoved(event: ServiceEvent) {
                listener.removed(event.name)
            }

            override fun serviceResolved(event: ServiceEvent) {
                val info = event.info ?: return
                // Copy just the public protocol fields, never arbitrary TXT or library/account data.
                val values = linkedMapOf<String, String>()
                for (key in listOf("id", "name", "version", "pairingRequired")) {
                    val bytes = info.getPropertyBytes(key) ?: continue
                    if (bytes.size > 180) { listener.removed(event.name); return }
                    values[key] = bytes.toString(Charsets.UTF_8)
                }
                listener.resolved(MdnsRecord(
                    name = event.name,
                    addresses = info.inet4Addresses.take(16).map { it.hostAddress },
                    port = info.port,
                    properties = values,
                ))
            }
        }
        try {
            dns.addServiceListener(DesktopRemoteDiscovery.SERVICE_TYPE, adapter)
        } catch (failure: Exception) {
            try { dns.close() } catch (_: Exception) { }
            throw failure
        }
        return AutoCloseable {
            try { dns.removeServiceListener(DesktopRemoteDiscovery.SERVICE_TYPE, adapter) }
            finally { dns.close() }
        }
    }
}
