package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.CoverTint
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.colorSource
import com.tanos.inami.model.coverTint
import com.tanos.inami.model.restingColorSource
import com.tanos.inami.model.songTransition
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ColorSourceSettingsTest {
    private fun TestScope.store() = SettingsDataStore(
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(createTempDirectory("inami-colours").toFile(), "settings.preferences_pb")
        },
    )

    private suspend fun SettingsDataStore.now(): AppSettings = settings.first()

    @Test
    fun `an own accent wins over wallpaper colours that are switched on`() {
        val settings = AppSettings(syncThemeToAlbum = false, useDynamicColor = true, customSeedColor = 0xFF336699)
        assertEquals(ColorSource.MY_COLOR, settings.colorSource(wallpaperSupported = true))
        assertEquals(ColorSource.WALLPAPER, settings.copy(customSeedColor = null).colorSource(wallpaperSupported = true))
        assertEquals(ColorSource.MY_COLOR, settings.copy(customSeedColor = null).colorSource(wallpaperSupported = false))
        assertEquals(ColorSource.ALBUM_COVER, settings.copy(syncThemeToAlbum = true).colorSource(wallpaperSupported = true))
    }

    @Test
    fun `an own accent comes back after the wallpaper was tried`() = runTest {
        val store = store()
        store.edit { it.setAccent(ThemePresetId.SHARP_DARK, 0xFF336699) }
        store.edit { it.setColorSource(ColorSource.WALLPAPER) }
        store.edit { it.setColorSource(ColorSource.WALLPAPER) }
        store.now().let {
            assertEquals(ColorSource.WALLPAPER, it.colorSource(wallpaperSupported = true))
            assertNull(it.customSeedColor)
        }
        store.edit { it.setColorSource(ColorSource.MY_COLOR) }
        store.now().let {
            assertEquals(ColorSource.MY_COLOR, it.colorSource(wallpaperSupported = true))
            assertEquals(0xFF336699, it.customSeedColor)
            assertEquals(ThemePresetId.SHARP_DARK, it.themePresetId)
        }
    }

    @Test
    fun `cover colours keep what shows while nothing plays`() = runTest {
        val store = store()
        store.edit { it.setAccent(ThemePresetId.CLASSIC, null) }
        store.edit { it.setColorSource(ColorSource.ALBUM_COVER) }
        assertEquals(ThemePresetId.CLASSIC, store.now().themePresetId)
        store.edit { it.setRestingColorSource(ColorSource.WALLPAPER) }
        store.now().let {
            assertEquals(ColorSource.ALBUM_COVER, it.colorSource(wallpaperSupported = true))
            assertEquals(ColorSource.WALLPAPER, it.restingColorSource(wallpaperSupported = true))
        }
    }

    @Test
    fun `switching the cover tint off remembers whether the player had it`() = runTest {
        val store = store()
        store.edit { it.setCoverTint(CoverTint.APP_AND_PLAYER) }
        store.edit { it.setCoverTint(CoverTint.OFF) }
        assertEquals(CoverTint.OFF, store.now().coverTint)
        store.edit { it.setCoverTint(CoverTint.APP) }
        assertEquals(CoverTint.APP, store.now().coverTint)
    }

    @Test
    fun `songs follow each other in one way at a time`() = runTest {
        val store = store()
        SongTransition.entries.forEach { transition ->
            store.edit { it.setSongTransition(transition) }
            assertEquals(transition, store.now().songTransition)
        }
        store.edit { it.setSongTransition(SongTransition.NONE) }
        assertFalse(store.now().gaplessPlaybackEnabled)
    }
}
