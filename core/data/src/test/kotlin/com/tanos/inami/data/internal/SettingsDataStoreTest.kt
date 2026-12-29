package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.StoredQuaternion
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.toPlayerLook
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDataStoreTest {

    @Test
    fun `a change that fails halfway leaves every setting as it was`() = runTest {
        val file = File(createTempDirectory("inami-restore").toFile(), "settings.preferences_pb")
        val store = SettingsDataStore(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))
        store.edit { it.setThemeMode(ThemeMode.DARK) }

        val failure = runCatching {
            store.allOrNothing {
                store.edit { it.setThemeMode(ThemeMode.LIGHT) }
                store.edit { it.setSmartShuffleEnabled(true) }
                error("broken backup")
            }
        }

        assertEquals("broken backup", failure.exceptionOrNull()?.message)
        assertEquals(ThemeMode.DARK, store.settings.first().themeMode)
        assertFalse(store.settings.first().smartShuffleEnabled)
        assertEquals("done", store.allOrNothing { store.edit { it.setThemeMode(ThemeMode.LIGHT) }; "done" })
        assertEquals(ThemeMode.LIGHT, store.settings.first().themeMode)
    }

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
            preferences.setUiPreset(UiPreset.CLASSIC)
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
        assertEquals(UiPreset.CLASSIC, saved.uiPreset)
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

    @Test
    fun `saved player looks persist and a preset resets the lyric line size`() = runTest {
        val file = File(createTempDirectory("inami-saved-looks").toFile(), "settings.preferences_pb")
        val store = SettingsDataStore(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))
        store.edit { it.setPlayerOneLineLyricsFontScalePercent(150) }
        store.updatePlayerLook(com.tanos.inami.model.PlayerLookPreset.GLASS::applyTo)
        val glass = store.settings.first()
        assertEquals(com.tanos.inami.model.DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT, glass.playerOneLineLyricsFontScalePercent)

        val saved = com.tanos.inami.model.SavedPlayerLook(id = "mine", name = "Mine", look = glass.toPlayerLook())
        store.updateSavedPlayerLooks { listOf(saved) }
        assertEquals(listOf(saved), store.settings.first().savedPlayerLooks)

        store.updateSavedPlayerLooks { emptyList() }
        assertTrue(store.settings.first().savedPlayerLooks.isEmpty())
    }

    @Test
    fun `a restored backup can't switch on what the build doesn't have`() = runTest {
        val file = File(createTempDirectory("inami-local-build").toFile(), "settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file })
        SettingsDataStore(dataStore).edit {
            it.setStreamingEnabled(true)
            it.setSoundCloudSearchEnabled(true)
            it.setPlayerCommentButton(true)
            it.setAutoTranslateComments(true)
        }

        val settings = SettingsDataStore(dataStore, onlineMusic = false).settings.first()
        assertEquals(false, settings.hasPlayableOnlineSource)
        assertEquals(false, settings.playerCommentButtonEnabled)
        assertEquals(false, settings.autoTranslateComments)
    }

    @Test
    fun `head gesture sync survives a restart`() = runTest {
        val file = File(createTempDirectory("inami-head-gestures").toFile(), "settings.preferences_pb")
        val synced = HeadGestureSettings(
            budsAddress = "AA:BB:CC:DD:EE:FF",
            budsName = "Galaxy Buds4 Pro",
            budToHead = StoredQuaternion(0.2153, -0.3186, -0.9221, 0.0431),
            syncedAtMs = 1_790_000_000_000L,
        )
        val writerJob = Job()
        SettingsDataStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(coroutineContext + writerJob), produceFile = { file }))
            .edit { it.updateHeadGestures { synced } }
        writerJob.cancelAndJoin()

        val reopened = SettingsDataStore(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))
        assertEquals(synced, reopened.settings.first().headGestures)
    }

    @Test
    fun `someone who had autoplay off keeps a queue that ends and no fresh mixes`() = runTest {
        val file = File(createTempDirectory("inami-queue-end").toFile(), "settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file })
        val store = SettingsDataStore(dataStore)
        assertEquals(QueueEnd.SIMILAR, store.settings.first().queueEnd)

        dataStore.edit { it[booleanPreferencesKey("autoplay_similar_songs")] = false }
        assertEquals(QueueEnd.STOP, store.settings.first().queueEnd)
        assertFalse(store.settings.first().freshMixSuggestions)

        store.edit { it.setQueueEnd(QueueEnd.LIBRARY) }
        assertEquals(QueueEnd.LIBRARY, store.settings.first().queueEnd)
        assertFalse(store.settings.first().freshMixSuggestions)
    }
}
