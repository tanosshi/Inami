package com.tanos.inami.remote.android

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.tanos.inami.remote.protocol.INAMI_REMOTE_PROTOCOL_VERSION
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Inert until start(); the server owner explicitly starts and withdraws advertisements. */
@Singleton
class AndroidRemoteNsd @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager by lazy { context.getSystemService(NsdManager::class.java) }
    private data class Configuration(val deviceId: String, val name: String, val port: Int)
    private var active: Registration? = null
    private val currentError = MutableStateFlow<String?>(null)
    val error = currentError.asStateFlow()

    @Synchronized fun start(deviceId: String, name: String, port: Int) {
        val config = Configuration(deviceId, name, port)
        if (active?.configuration == config) return
        stop()
        val registration = Registration(config)
        active = registration
        val info = NsdServiceInfo().apply {
            serviceName = dnsName(name)
            serviceType = SERVICE_TYPE
            this.port = port
            setAttribute("id", deviceId)
            setAttribute("name", dnsName(name, 180))
            setAttribute("version", INAMI_REMOTE_PROTOCOL_VERSION.toString())
            setAttribute("pairingRequired", "true")
            setAttribute("platform", "ANDROID")
        }
        try { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration.listener) }
        catch (_: Exception) {
            if (active === registration) active = null
            currentError.value = "Nearby discovery is unavailable. Connect with this device's address."
        }
    }

    @Synchronized fun stop() {
        val previous = active
        active = null
        currentError.value = null
        if (previous != null) withdraw(previous)
    }

    private fun withdraw(registration: Registration) {
        try { manager.unregisterService(registration.listener) }
        catch (_: IllegalArgumentException) { /* Already unregistered. */ }
        catch (_: Exception) { currentError.value = "Nearby discovery could not be withdrawn." }
    }

    private inner class Registration(val configuration: Configuration) {
        var retries = 0
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = synchronized(this@AndroidRemoteNsd) {
                if (active !== this@Registration) withdraw(this@Registration)
                else currentError.value = null
            }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = synchronized(this@AndroidRemoteNsd) {
                if (active === this@Registration) {
                    active = null
                    currentError.value = "Nearby discovery is unavailable. Connect with this device's address."
                }
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = synchronized(this@AndroidRemoteNsd) {
                // Bounded retry, no timer, job or immortal listener while Remote is OFF.
                if (retries++ == 0) withdraw(this@Registration)
                else currentError.value = "Nearby discovery could not be withdrawn."
            }
        }
    }

    companion object {
        const val SERVICE_TYPE = "_inami-remote._tcp."
        private fun dnsName(value: String, maxBytes: Int = 63): String {
            val clean = value.filterNot(Char::isISOControl).trim().ifBlank { "Inami" }
            val out = StringBuilder()
            var bytes = 0
            var index = 0
            while (index < clean.length) {
                val point = clean.codePointAt(index)
                val text = String(Character.toChars(point))
                val count = text.toByteArray(Charsets.UTF_8).size
                if (bytes + count > maxBytes) break
                out.append(text); bytes += count; index += Character.charCount(point)
            }
            return out.toString()
        }
    }
}
