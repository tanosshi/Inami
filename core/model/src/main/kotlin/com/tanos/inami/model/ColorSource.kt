package com.tanos.inami.model

/** Where the app takes its colours from. */
enum class ColorSource { ALBUM_COVER, WALLPAPER, MY_COLOR }

/** How far a cover's colour reaches into the backgrounds. */
enum class CoverTint { OFF, APP, APP_AND_PLAYER }

/** An own accent has always won over the wallpaper, even while the wallpaper colours were switched on. */
fun AppSettings.colorSource(wallpaperSupported: Boolean): ColorSource = when {
    syncThemeToAlbum -> ColorSource.ALBUM_COVER
    else -> restingColorSource(wallpaperSupported)
}

/** What the colours are while no cover is there to take them from. */
fun AppSettings.restingColorSource(wallpaperSupported: Boolean): ColorSource = when {
    hasOwnAccent || !useDynamicColor || !wallpaperSupported -> ColorSource.MY_COLOR
    else -> ColorSource.WALLPAPER
}

val AppSettings.hasOwnAccent: Boolean
    get() = customSeedColor != null || themePresetId != ThemePresetId.DYNAMIC

val AppSettings.coverTint: CoverTint
    get() = when {
        !coverTintedBackgrounds -> CoverTint.OFF
        coverTintedPlayer -> CoverTint.APP_AND_PLAYER
        else -> CoverTint.APP
    }
