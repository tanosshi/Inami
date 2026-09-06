package com.tanos.inami.data

import com.sun.jna.platform.win32.Crypt32Util
import java.util.Base64
import java.util.prefs.Preferences

class WindowsCredentialStore(
    private val preferences: Preferences,
) {
    fun put(name: String, value: String) {
        val encrypted = Crypt32Util.cryptProtectData(value.encodeToByteArray())
        preferences.put(name, Base64.getEncoder().encodeToString(encrypted))
        preferences.flush()
    }

    fun get(name: String): String? = preferences.get(name, null)?.let { encoded ->
        runCatching {
            Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(encoded)).decodeToString()
        }.getOrNull()
    }

    operator fun get(name: String, default: String? = null): String? = get(name) ?: default
    operator fun set(name: String, value: String) = put(name, value)

    fun remove(vararg names: String) {
        names.forEach(preferences::remove)
        preferences.flush()
    }
}
