package com.tanos.inami.feature.shell.settings.remote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.pairingAccessDescription
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.auth.RemotePairingPrompt
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android host side of the Remote settings page, backed by the core:remote controller and stores.
 * The controller is created off the main thread because it reads its settings and paired-device
 * files. Paired devices are mapped without their token hashes; no credential reaches the UI.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AndroidRemoteSettingsViewModel @Inject constructor(
    private val controllerProvider: Lazy<RemoteHostController>,
) : ViewModel(), RemoteHostSettingsController {
    private val controller = MutableStateFlow<RemoteHostController?>(null)

    override val state: StateFlow<RemoteHostSettingsUiState> = controller
        .flatMapLatest { host ->
            if (host == null) {
                flowOf(RemoteHostSettingsUiState(supportsBackgroundAvailability = true))
            } else {
                combine(
                    host.settingsStore.settings,
                    host.status,
                    host.pendingPairing,
                    combine(host.clients, host.connectedClientIds) { clients, connected ->
                        clients.map { pairedDevice(it, it.client.id in connected) }
                    },
                    host.discoveryError,
                ) { settings, status, prompt, clients, discoveryError ->
                    RemoteHostSettingsUiState(
                        settings = settings,
                        running = status.running,
                        addresses = if (status.running) lanAddresses() else emptyList(),
                        port = status.port,
                        connectedDevices = status.connectedClients,
                        error = status.error,
                        discoveryError = discoveryError,
                        pendingPairing = prompt?.let { pairingRequest(it) },
                        pairedDevices = clients,
                        supportsBackgroundAvailability = true,
                    )
                }.flowOn(Dispatchers.Default)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RemoteHostSettingsUiState(supportsBackgroundAvailability = true))

    init {
        viewModelScope.launch { host() }
    }

    override suspend fun updateSettings(settings: RemoteSettings) {
        host().updateSettings(settings)
    }

    /** A car is only useful to a phone while it can be reached, so it shares on every start and behind the map too. */
    fun shareAlways(enabled: Boolean) {
        viewModelScope.launch {
            val host = host()
            host.updateSettings(
                host.settingsStore.settings.value.copy(
                    enabled = enabled,
                    startAutomatically = enabled,
                    keepAvailableInBackground = enabled,
                ),
            )
        }
    }

    override suspend fun approvePairing(requestId: String): Boolean {
        val host = host()
        val code = host.pendingPairing.value?.takeIf { it.challenge.requestId == requestId }?.challenge?.code ?: return false
        return host.approveRequested(requestId, code)
    }

    override suspend fun denyPairing(requestId: String) {
        host().deny(requestId)
    }

    override suspend fun rename(deviceId: String, name: String) {
        check(host().rename(deviceId, name)) { "Unknown device" }
    }

    override suspend fun changeAccess(deviceId: String, level: RemoteAccessLevel, permissions: Set<RemotePermission>) {
        // Only Custom carries individual grants, and never more than the Remote-safe set.
        val granted = if (level == RemoteAccessLevel.CUSTOM) permissions intersect RemoteSettingsText.CUSTOM_PERMISSIONS.toSet() else emptySet()
        check(host().changeAccess(deviceId, level, RemoteClientPermissions(granted))) { "Unknown device" }
    }

    override suspend fun revoke(deviceId: String) {
        check(host().revoke(deviceId)) { "Unknown device" }
    }

    override suspend fun forget(deviceId: String) {
        check(host().forget(deviceId)) { "Unknown device" }
    }

    private suspend fun host(): RemoteHostController =
        controller.value ?: withContext(Dispatchers.IO) { controllerProvider.get() }.also { controller.value = it }

    private fun pairingRequest(prompt: RemotePairingPrompt) = RemotePairingRequestUi(
        requestId = prompt.challenge.requestId,
        deviceName = prompt.client.name.filterNot(Char::isISOControl),
        platform = prompt.client.platform.name,
        access = pairingAccessDescription(prompt),
        code = prompt.challenge.code,
    )

    private fun pairedDevice(record: PairedClientRecord, connected: Boolean) = RemotePairedDeviceUi(
        id = record.client.id,
        name = record.client.name.filterNot(Char::isISOControl),
        platform = record.client.platform.name,
        accessLevel = record.accessLevel,
        permissions = record.permissions.granted,
        lastConnectedEpochMs = record.lastConnectedEpochMs,
        revoked = record.revoked,
        connected = connected && !record.revoked,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_ADDRESSES = 4

        /** IPv4 LAN addresses other devices can use to reach this one. */
        fun lanAddresses(): List<String> = try {
            Collections.list(NetworkInterface.getNetworkInterfaces()).asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress || it.isLinkLocalAddress }
                .mapNotNull { it.hostAddress }
                .distinct()
                .take(MAX_ADDRESSES)
                .toList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
