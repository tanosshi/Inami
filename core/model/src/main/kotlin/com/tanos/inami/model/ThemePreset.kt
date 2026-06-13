package com.tanos.inami.model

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

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ColorSource {
    WALLPAPER,
    ALBUM_COVER,
    BRAND,
}
