package com.tanos.inami.feature.shell.settings.directory

import com.tanos.inami.data.ScanState
import com.tanos.inami.feature.shell.settings.languageDisplayName
import com.tanos.inami.feature.shell.settings.playback.minutesLeft
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoCard
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.feature.shell.settings.songinfo.songs
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.colorSource
import com.tanos.inami.model.hasOwnAccent
import com.tanos.inami.model.songTransition
import com.tanos.inami.playback.SleepTimerState
import com.tanos.inami.playback.audio.AndroidOutputRoute
import kotlin.math.roundToInt

/*
 * One line per directory row, saying how things stand. Rows show a single line and cut the rest, so what matters most
 * comes first.
 */

internal fun libraryLine(songs: Int, scan: ScanState, addedFolders: Int): String = when {
    scan is ScanState.Scanning && scan.total > 0 -> "Reading your music · ${(scan.scanned * 100L / scan.total).coerceIn(0, 100)}%"
    scan is ScanState.Scanning -> "Reading your music"
    songs == 0 -> "No songs yet"
    addedFolders > 0 -> "${songs(songs)} · $addedFolders ${if (addedFolders == 1) "folder" else "folders"} added"
    else -> songs(songs)
}

/** Null while the songs are still being counted. */
internal fun songInfoLine(card: SongInfoCard): String? = when (card) {
    SongInfoCard.Loading -> null
    is SongInfoCard.NoSongs -> if (card.adding) "Waiting for your songs" else "No songs yet"
    is SongInfoCard.NoSources -> "No sources chosen yet"
    is SongInfoCard.Missing -> "${songs(card.missing)} ${if (card.missing == 1) "has" else "have"} something missing"
    is SongInfoCard.Running -> "Looking things up${progress(card.done, card.total)}"
    is SongInfoCard.Busy -> "Waiting for ${card.source ?: "a busy source"}${progress(card.done, card.total)}"
    is SongInfoCard.Offline -> "Waiting for a connection${progress(card.done, card.total)}"
    is SongInfoCard.Paused -> "Paused${progress(card.done, card.total)}"
    is SongInfoCard.Stopped -> "Stopped${progress(card.done, card.total)}"
    is SongInfoCard.NotFound -> "${songs(card.notFound)} couldn't be found"
    is SongInfoCard.Complete -> "Everything is filled in"
}

private fun progress(done: Int, total: Int) = if (total > 1) " · ${done.grouped()} of ${total.grouped()}" else ""

internal fun downloadsLine(active: Int, folder: String?): String = when {
    active > 0 -> "$active in progress"
    folder == null -> "No folder chosen yet"
    else -> "Saves to $folder"
}

internal fun sleepTimerLine(state: SleepTimerState): String? = when (state) {
    is SleepTimerState.Running -> "Sleep timer: ${state.remainingMs.minutesLeft()} min left"
    is SleepTimerState.Paused -> "Sleep timer is paused"
    SleepTimerState.EndOfTrack -> "Stops after this song"
    SleepTimerState.Inactive -> null
}

internal fun playbackLine(settings: AppSettings, sleepTimer: String?): String {
    val transition = when (settings.songTransition) {
        SongTransition.CROSSFADE -> "Crossfade ${(settings.crossfadeDurationMs / 1_000f).roundToInt()} s"
        SongTransition.GAPLESS -> "Gapless"
        SongTransition.NONE -> "Pauses between songs"
    }
    return listOfNotNull(
        sleepTimer,
        transition,
        "equalizer on".takeIf { settings.equalizer.enabled },
        "sleep timer off".takeIf { sleepTimer == null && !settings.equalizer.enabled },
    ).joinToString(" · ")
}

internal fun outputLine(route: AndroidOutputRoute): String {
    val khz = route.mixerRateHz / 1_000f
    return "${route.name} · ${if (khz % 1f == 0f) khz.toInt().toString() else "%.1f".format(khz)} kHz"
}

internal fun lookLine(settings: AppSettings, dynamicColorSupported: Boolean): String {
    val mode = when (settings.themeMode) {
        ThemeMode.SYSTEM -> "Light or dark like the phone"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> if (settings.amoledDark) "True black" else "Dark"
    }
    val colours = when (settings.colorSource(dynamicColorSupported)) {
        ColorSource.ALBUM_COVER -> "cover colours"
        ColorSource.WALLPAPER -> "wallpaper colours"
        ColorSource.MY_COLOR -> if (settings.hasOwnAccent) "your accent" else "Inami's own colours"
    }
    return "$mode · $colours"
}

internal fun tabsLine(settings: AppSettings): String {
    val count = settings.enabledTabs.size
    val place = when (settings.navMode) {
        NavMode.BOTTOM -> "at the bottom"
        NavMode.TOP_AUXIO -> "at the top"
        NavMode.SIDE -> "at the side"
        NavMode.MENU -> "in a menu"
    }
    return "$count ${if (count == 1) "tab" else "tabs"} $place"
}

internal fun playerLine(settings: AppSettings): String = PlayerLookPreset.detect(settings)?.title ?: "Your own look"

internal fun lyricsLine(settings: AppSettings, deviceLanguage: String): String {
    val source = when (settings.lyricsSource) {
        LyricsSource.PREFER_ONLINE -> "Online first"
        LyricsSource.PREFER_LOCAL -> "Your files first"
        LyricsSource.LOCAL_ONLY -> "Only from your files"
        LyricsSource.NONE -> return "Off"
    }
    val network = settings.networking
    val translates = settings.autoTranslateLyrics && network.translationsEnabled && !network.offlineMode
    return if (translates) {
        "$source · translated to ${languageDisplayName(settings.translationTargetLanguage.ifBlank { deviceLanguage })}"
    } else {
        source
    }
}

internal fun widgetsLine(placed: Int): String = when (placed) {
    0 -> "None on your home screen yet"
    1 -> "1 on your home screen"
    else -> "$placed on your home screen"
}

/** A service as the directory sees it; [needs] completes "Soulseek …". */
internal data class ConnectedService(val name: String, val on: Boolean, val needs: String? = null)

internal fun accountsLine(services: List<ConnectedService>): String {
    val waiting = services.firstOrNull { it.needs != null }
    val on = services.filter { it.on && it.needs == null }.map { it.name }
    val names = when {
        on.isEmpty() -> null
        on.size <= NAMES_SHOWN -> "${on.joinToString()} on"
        else -> "${on.take(NAMES_SHOWN).joinToString()} and ${on.size - NAMES_SHOWN} more on"
    }
    return listOfNotNull(waiting?.let { "${it.name} ${it.needs}" }, names).joinToString(" · ").ifEmpty { "Nothing connected" }
}

private const val NAMES_SHOWN = 2

internal fun remoteLine(controlling: String?, open: Boolean, devices: Int): String = when {
    controlling != null -> "Connected to $controlling"
    !open -> "Off"
    devices == 0 -> "On · nobody connected"
    else -> "On · $devices ${if (devices == 1) "device" else "devices"} connected"
}
