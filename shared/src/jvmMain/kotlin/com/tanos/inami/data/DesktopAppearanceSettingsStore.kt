package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import java.util.prefs.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DesktopAppearanceSettingsStore(
    private val preferences: Preferences,
) : AppearanceSettingsStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val writeMutex = Mutex()
    private val state = MutableStateFlow(
        (preferences.get("appSettings", null)
            ?.let { encoded -> runCatching { json.decodeFromString<AppSettings>(encoded) }.getOrNull() }
            ?: AppSettings(
                navMode = preferences.enumValue("navMode", NavMode.BOTTOM),
                themeMode = preferences.enumValue("themeMode", ThemeMode.SYSTEM),
                themePresetId = preferences.enumValue("themePreset", ThemePresetId.DYNAMIC),
                amoledDark = preferences.getBoolean("amoledDark", true),
                appFont = AppFont.GOOGLE_SANS,
            )).desktopDefaults(),
    )

    override fun observeSettings(): Flow<AppSettings> = state

    override suspend fun setSettings(settings: AppSettings) {
        val normalized = settings.desktopDefaults()
        writeMutex.withLock { persistAtomically(normalized) }
    }

    override suspend fun setThemeMode(mode: ThemeMode) = setSettings(state.value.copy(themeMode = mode))

    override suspend fun setThemePreset(id: ThemePresetId) = setSettings(state.value.copy(themePresetId = id))

    override suspend fun setAmoledDark(enabled: Boolean) {
        setSettings(state.value.copy(amoledDark = enabled))
    }

    private fun persistAtomically(value: AppSettings) {
        val key = "appSettings"
        val previous = preferences.get(key, null)
        try {
            preferences.put(key, json.encodeToString(value))
            preferences.flush()
            state.value = value
        } catch (error: Throwable) {
            runCatching {
                if (previous == null) preferences.remove(key) else preferences.put(key, previous)
                preferences.flush()
            }
            throw error
        }
    }
}

private fun AppSettings.desktopDefaults(): AppSettings {
    val desktopFont = if (appFont == AppFont.AUTO) AppFont.GOOGLE_SANS else appFont
    val desktopSleepSchedule = if (automaticSleepTimerSchedule == AutomaticSleepTimerSchedule.PHONE_INACTIVITY) {
        AutomaticSleepTimerSchedule.MIDNIGHT
    } else {
        automaticSleepTimerSchedule
    }
    return copy(
        appFont = desktopFont,
        automaticSleepTimerSchedule = desktopSleepSchedule,
    )
}

private inline fun <reified T : Enum<T>> Preferences.enumValue(key: String, fallback: T): T =
    runCatching { enumValueOf<T>(get(key, fallback.name)) }.getOrDefault(fallback)
