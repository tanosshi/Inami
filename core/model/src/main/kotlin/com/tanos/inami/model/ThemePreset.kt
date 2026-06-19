package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemePresetId {
    DYNAMIC,
    YOUTUBE_MUSIC,
    PLAYFUL_PINK,
    SPOTIFY_REPLICA,
    SHARP_DARK,
    SAMSUNG_MUSIC,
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

@Serializable
enum class ColorSource {
    WALLPAPER,
    ALBUM_COVER,
    BRAND,
}
