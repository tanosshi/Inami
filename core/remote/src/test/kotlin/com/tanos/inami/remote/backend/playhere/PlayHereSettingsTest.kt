package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlayHereSettingsTest {
    private var stored: String? = null
    private val cleared = mutableListOf<String?>()
    private val copies = object : RemoteSavedCopies {
        override suspend fun find(deviceId: String, songId: String): SavedCopy? = null
        override suspend fun save(context: RemoteBackendContext, songId: String, deviceName: String): SavedCopy = error("Not used")
        override suspend fun clear(deviceId: String?) { cleared += deviceId }
        override suspend fun usedBytes(): Long = 42
    }

    private fun settings(supportsOnline: Boolean = true) =
        StoredPlayHereSettings({ stored }, { stored = it }, copies, defaultSavedAudioBytes = 10L shl 30, supportsOnline = supportsOnline)

    @Test fun choicesAreKeptAcrossRestartsAndDamagedValuesFallBackToDefaults() = runBlocking<Unit> {
        assertEquals(PlayHereSettings(), settings().settings.value)
        assertEquals(10L shl 30, settings().savedAudioMaxBytes)

        val chosen = PlayHereSettings(
            priority = listOf(PlaybackSource.STREAM_FROM_DEVICE, PlaybackSource.ONLINE),
            fallback = false,
            savedAudioMaxBytes = 2L shl 30,
            minimumConfidence = MatchConfidence.MEDIUM,
            tapAction = RemoteSessionMode.PLAY_HERE,
        )
        settings().update(chosen)
        val again = settings()
        assertEquals(chosen, again.settings.value)
        assertEquals(2L shl 30, again.savedAudioMaxBytes)
        assertEquals(42L, again.savedAudioBytes())
        again.clearSavedAudio()
        assertEquals(listOf<String?>(null), cleared)

        stored = "{ not json"
        assertEquals(PlayHereSettings(), settings().settings.value)
    }

    @Test fun onlineMatchingOffLeavesOnlineOutWithoutForgettingItsPlace() {
        val order = listOf(PlaybackSource.ONLINE, PlaybackSource.STREAM_FROM_DEVICE)
        assertEquals(order, PlayHereSettings(priority = order).activeSources)
        val off = PlayHereSettings(priority = order, onlineMatching = false)
        assertEquals(listOf(PlaybackSource.STREAM_FROM_DEVICE), off.activeSources)
        assertEquals(order, off.copy(onlineMatching = true).activeSources)
    }

    @Test fun aDeviceWithoutOnlineSearchNeverTriesIt() {
        val settings = settings(supportsOnline = false)
        assertFalse(PlaybackSource.ONLINE in settings.settings.value.activeSources)

        settings.update(PlayHereSettings(priority = listOf(PlaybackSource.ONLINE, PlaybackSource.STREAM_FROM_DEVICE)))
        assertEquals(listOf(PlaybackSource.STREAM_FROM_DEVICE), settings.settings.value.activeSources)
    }
}
