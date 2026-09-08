package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.UiPreset
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDataStoreTest {

    @Test
    fun `visual settings are persisted and decoded`() = runTest {
        val file = File(createTempDirectory("inami-ui-settings").toFile(), "settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { file },
        )
        val store = SettingsDataStore(dataStore)
        assertTrue(store.settings.first().improveStreamedAlbumCovers)

        store.edit { preferences ->
            preferences.setThemeMode(ThemeMode.DARK)
            preferences.setUiPreset(UiPreset.SPOTIFY)
            preferences.setUseDynamicColor(false)
            preferences.setAmoledDark(false)
            preferences.setPlayerTopSongProperties(false)
            preferences.setProgressBarStateStyles(
                ProgressBarStateStyles(
                    draggingEnabled = true,
                    draggingStyle = ProgressBarStyle.WAVEFORM,
                    pausedEnabled = true,
                    pausedStyle = ProgressBarStyle.FLAT,
                ),
            )
            preferences.setAutoEnrich(true)
            preferences.setImproveStreamedAlbumCovers(false)
            preferences.setAutoEnrichOnlineOnly(true)
            preferences.setSmartShuffleEnabled(true)
            preferences.setNetworking(
                NetworkingSettings(
                    offlineMode = true,
                    lastFmTrackingEnabled = false,
                    automaticCommentFetchEnabled = false,
                    commentProfilePicturesEnabled = false,
                    translationsEnabled = false,
                    singleTranslationEngine = true,
                    onlineSongPreloadingEnabled = false,
                ),
            )
        }

        val saved = store.settings.first { it.themeMode == ThemeMode.DARK }
        assertEquals(ThemeMode.DARK, saved.themeMode)
        assertEquals(UiPreset.SPOTIFY, saved.uiPreset)
        assertFalse(saved.useDynamicColor)
        assertFalse(saved.amoledDark)
        assertFalse(saved.playerTopShowSongProperties)
        assertTrue(saved.autoEnrichEnabled)
        assertFalse(saved.improveStreamedAlbumCovers)
        assertTrue(saved.autoEnrichOnlineOnly)
        assertTrue(saved.smartShuffleEnabled)
        assertEquals(
            NetworkingSettings(
                offlineMode = true,
                lastFmTrackingEnabled = false,
                automaticCommentFetchEnabled = false,
                commentProfilePicturesEnabled = false,
                translationsEnabled = false,
                singleTranslationEngine = true,
                onlineSongPreloadingEnabled = false,
            ),
            saved.networking,
        )
        assertEquals(
            ProgressBarStateStyles(
                draggingEnabled = true,
                draggingStyle = ProgressBarStyle.WAVEFORM,
                pausedEnabled = true,
                pausedStyle = ProgressBarStyle.FLAT,
            ),
            saved.progressBarStateStyles,
        )
    }
}
