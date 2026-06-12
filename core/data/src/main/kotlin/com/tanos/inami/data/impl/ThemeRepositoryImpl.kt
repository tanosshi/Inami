package com.tanos.inami.data.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tanos.inami.data.ThemeRepository
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.ThemePreset
import com.tanos.inami.model.ThemePresetId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class ThemeRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val settingsStore: SettingsDataStore,
) : ThemeRepository {

    private val userPresetsKey = stringPreferencesKey("user_theme_presets")

    override fun observePresets(): Flow<List<ThemePreset>> =
        dataStore.data.map { prefs ->
            val user = prefs[userPresetsKey]?.let { decode(it) }.orEmpty().map { it.toModel() }
            BUILT_INS + user
        }

    override suspend fun upsertPreset(preset: ThemePreset) {
        dataStore.edit { prefs ->
            val current = prefs[userPresetsKey]?.let { decode(it) }.orEmpty().toMutableList()
            val storable = StoredPreset.from(preset)
            val idx = current.indexOfFirst { it.presetId == storable.presetId && it.name == storable.name }
            if (idx >= 0) current[idx] = storable else current += storable
            prefs[userPresetsKey] = json.encodeToString<List<StoredPreset>>(current)
        }
    }

    override suspend fun deletePreset(presetId: String) {
        dataStore.edit { prefs ->
            val current = prefs[userPresetsKey]?.let { decode(it) }.orEmpty()
            prefs[userPresetsKey] = json.encodeToString<List<StoredPreset>>(current.filterNot { it.key() == presetId })
        }
    }

    override fun observeAlbumSeed(): Flow<Long?> =
        combine(settingsStore.albumSeed, settingsStore.settings) { seed, settings ->
            if (settings.colorSource == ColorSource.ALBUM_COVER) seed else null
        }

    override suspend fun setAlbumSeed(argb: Long?) {
        settingsStore.edit { it.setColorSeed(argb) }
    }

    override fun observeColorSource(): Flow<ColorSource> =
        settingsStore.settings.map { it.colorSource }

    private fun decode(raw: String): List<StoredPreset> =
        runCatching { json.decodeFromString<List<StoredPreset>>(raw) }.getOrDefault(emptyList())

    private val json get() = Companion.json

    @Serializable
    private data class StoredPreset(
        val presetId: String,
        val name: String,
        val seedColor: Long? = null,
        val fontFamilyId: String? = null,
        val iconPackId: String? = null,
    ) {
        fun key(): String = "$presetId:$name"

        fun toModel(): ThemePreset = ThemePreset(
            id = runCatching { ThemePresetId.valueOf(presetId) }.getOrDefault(ThemePresetId.DYNAMIC),
            name = name,
            isBuiltIn = false,
            seedColor = seedColor,
            fontFamilyId = fontFamilyId,
            iconPackId = iconPackId,
        )

        companion object {
            fun from(p: ThemePreset) = StoredPreset(
                presetId = p.id.name,
                name = p.name,
                seedColor = p.seedColor,
                fontFamilyId = p.fontFamilyId,
                iconPackId = p.iconPackId,
            )
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        val BUILT_INS = listOf(
            ThemePreset(ThemePresetId.DYNAMIC, "Material You", isBuiltIn = true, seedColor = null),
            ThemePreset(ThemePresetId.YOUTUBE_MUSIC, "YouTube Music", isBuiltIn = true, seedColor = 0xFFFF0000),
            ThemePreset(ThemePresetId.PLAYFUL_PINK, "Playful Pink", isBuiltIn = true, seedColor = 0xFFFF4FA3),
            ThemePreset(ThemePresetId.SPOTIFY_REPLICA, "Spotify Replica", isBuiltIn = true, seedColor = 0xFF1DB954),
            ThemePreset(ThemePresetId.SHARP_DARK, "Sharp Dark", isBuiltIn = true, seedColor = 0xFF101114),
        )
    }
}
