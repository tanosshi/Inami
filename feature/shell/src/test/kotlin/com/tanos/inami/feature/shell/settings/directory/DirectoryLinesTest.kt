package com.tanos.inami.feature.shell.settings.directory

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.playback.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Test

class DirectoryLinesTest {
    private val settings = AppSettings(crossfadeEnabled = false, gaplessPlaybackEnabled = true)

    @Test
    fun `accounts name what needs attention before what works`() {
        assertEquals("Nothing connected", accountsLine(listOf(ConnectedService("YouTube", on = false))))
        assertEquals(
            "Soulseek needs a sign-in · YouTube on",
            accountsLine(listOf(ConnectedService("YouTube", on = true), ConnectedService("Soulseek", on = true, needs = "needs a sign-in"))),
        )
        assertEquals(
            "YouTube, SoundCloud and 2 more on",
            accountsLine(listOf("YouTube", "SoundCloud", "Last.fm", "Discord").map { ConnectedService(it, on = true) }),
        )
    }

    @Test
    fun `playback says a running sleep timer first`() {
        assertEquals("Gapless · sleep timer off", playbackLine(settings, null))
        val timer = sleepTimerLine(SleepTimerState.EndOfTrack)
        assertEquals("Stops after this song · Gapless · equalizer on", playbackLine(settings.copy(equalizer = EqualizerAppSettings(enabled = true)), timer))
        assertEquals("Crossfade 6 s · sleep timer off", playbackLine(settings.copy(crossfadeEnabled = true, crossfadeDurationMs = 6_000), null))
    }

    @Test
    fun `lyrics don't promise a translation that can't happen`() {
        val translated = settings.copy(lyricsSource = LyricsSource.PREFER_ONLINE, autoTranslateLyrics = true, translationTargetLanguage = "en")
        assertEquals("Online first · translated to English", lyricsLine(translated, "de"))
        assertEquals("Online first", lyricsLine(translated.copy(networking = translated.networking.copy(offlineMode = true)), "de"))
        assertEquals("Off", lyricsLine(translated.copy(lyricsSource = LyricsSource.NONE), "de"))
    }

    @Test
    fun `counts read as sentences`() {
        assertEquals("No folder chosen yet", downloadsLine(0, null))
        assertEquals("2 in progress", downloadsLine(2, null))
        assertEquals("On · 1 device connected", remoteLine(null, open = true, devices = 1))
        assertEquals("Connected to Desk", remoteLine("Desk", open = false, devices = 0))
    }
}
