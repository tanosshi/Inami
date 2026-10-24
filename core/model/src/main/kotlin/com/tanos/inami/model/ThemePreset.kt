package com.tanos.inami.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@OptIn(ExperimentalSerializationApi::class)
@Serializable
enum class ThemePresetId {
    DYNAMIC,
    @JsonNames("YOUTUBE_MUSIC") CLASSIC,
    PLAYFUL_PINK,
    @JsonNames("SPOTIFY_REPLICA") IMMERSING,
    SHARP_DARK,
    @JsonNames("SAMSUNG_MUSIC") DISCOD,
    ;

    companion object {
        /** Reads a stored name, including the names older versions saved. */
        fun fromStored(name: String?): ThemePresetId? = when (name) {
            "YOUTUBE_MUSIC" -> CLASSIC
            "SPOTIFY_REPLICA" -> IMMERSING
            "SAMSUNG_MUSIC" -> DISCOD
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

data class ThemePreset(
    val id: ThemePresetId,
    val name: String,
    val isBuiltIn: Boolean,
    val seedColor: Long? = null,
    val fontFamilyId: String? = null,
    val iconPackId: String? = null,
)

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

