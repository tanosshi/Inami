package com.tanos.inami.remote.desktop

import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.remote.backend.playhere.PlayHereSettingsController
import com.tanos.inami.remote.session.InamiSessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.prefs.Preferences

/** Preferences belong to this installation, never to the controlled host. */
class DesktopRemoteSettingsController(
    override val sessionManager: InamiSessionManager,
    override val thisDeviceName: String,
    private val preferences: Preferences,
    private val setDiscovery: (Boolean) -> Unit = {},
    override val playHere: PlayHereSettingsController? = null,
) : RemoteClientSettingsController {
    private val restore = MutableStateFlow(preferences.getBoolean("restore-last-device", true))
    override val restoreLastDevice = restore.asStateFlow()
    override val reconnectAutomatically get() = sessionManager.reconnectAutomatically

    init {
        sessionManager.setReconnectAutomatically(preferences.getBoolean("reconnect-automatically", true))
    }

    override fun setRestoreLastDevice(enabled: Boolean) {
        preferences.putBoolean("restore-last-device", enabled)
        restore.value = enabled
    }

    override fun setReconnectAutomatically(enabled: Boolean) {
        preferences.putBoolean("reconnect-automatically", enabled)
        sessionManager.setReconnectAutomatically(enabled)
    }

    private var discoveryUsers = 0

    @Synchronized
    override fun setDiscoveryActive(active: Boolean) {
        discoveryUsers = (discoveryUsers + if (active) 1 else -1).coerceAtLeast(0)
        setDiscovery(discoveryUsers > 0)
    }
}
