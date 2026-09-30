package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import kotlinx.coroutines.flow.Flow

interface AppearanceSettingsStore {
    fun observeSettings(): Flow<AppSettings>
    suspend fun setSettings(settings: AppSettings)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setThemePreset(id: ThemePresetId)
    suspend fun setAmoledDark(enabled: Boolean)
}
