package com.tanos.inami.designsystem.health

import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppPermission
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.Need
import com.tanos.inami.model.SourceKind
import com.tanos.inami.model.needs

/** One sentence and the button that solves it; [destination] is set when the way out is a page of its own. */
data class FeatureLineText(val sentence: String, val action: String, val destination: FeatureDestination? = null)

/** What to write under a feature that is on but not working as promised; null when there is nothing to say. */
fun FeatureStatus.line(id: FeatureId): FeatureLineText? = when (this) {
    is FeatureStatus.Partly, is FeatureStatus.Blocked -> needs.first().line(id)
    is FeatureStatus.Paused -> when (by) {
        FeatureId.BIT_PERFECT ->
            FeatureLineText("Paused by bit-perfect output", "Audio output", FeatureDestination.AUDIO_OUTPUT)
        FeatureId.DATA_SAVER ->
            FeatureLineText("Paused by Data saver", "Data saver", FeatureDestination.DATA_AND_OFFLINE)
        else -> FeatureLineText("Paused by offline mode", "Offline mode", FeatureDestination.DATA_AND_OFFLINE)
    }
    FeatureStatus.Off, FeatureStatus.Working -> null
}

fun Need.line(id: FeatureId): FeatureLineText = when (this) {
    is Need.DownloadFolder -> FeatureLineText(
        sentence = when (state) {
            FolderState.NO_ACCESS -> "Inami lost access to the download folder"
            FolderState.MISSING -> "The download folder is gone"
            FolderState.NOT_CHOSEN, FolderState.READY ->
                if (id == FeatureId.LIKE_DOWNLOADS) "Nothing is saved yet: no download folder" else "No download folder yet"
        },
        action = if (state == FolderState.NO_ACCESS) "Allow access" else "Choose folder",
    )
    is Need.Source -> FeatureLineText(
        sentence = when (kind) {
            SourceKind.COMMENTS -> "No comment source yet"
            SourceKind.LYRICS -> "No lyrics source yet, so only your own files are used"
            SourceKind.SONG_INFO -> "No source for song info yet"
            SourceKind.TRANSLATION -> "No translation service yet"
        },
        action = "Choose sources",
    )
    is Need.SignIn -> FeatureLineText("Not signed in to ${service.displayName}", "Sign in")
    Need.LastFmPro -> FeatureLineText("Needs an API key with Last.fm Pro", "Use my key", FeatureDestination.LAST_FM_KEY)
    is Need.Permission -> when (permission) {
        AppPermission.OVERLAY -> FeatureLineText("Android doesn't let Inami show over other apps yet", "Allow")
        AppPermission.NOTIFICATIONS -> FeatureLineText("Android is hiding Inami's notifications", "Open settings")
    }
    is Need.Feature -> FeatureLineText(
        if (this.id == FeatureId.SOULSEEK_SHARING) {
            "Soulseek is locked while sharing is off"
        } else {
            "Needs ${this.id.displayName}"
        },
        "Turn on",
    )
}

val AccountService.displayName: String
    get() = when (this) {
        AccountService.LAST_FM -> "Last.fm"
        AccountService.YOUTUBE_MUSIC -> "YouTube Music"
        AccountService.SOULSEEK -> "Soulseek"
    }

/** How a sentence names the feature, in lower case unless it is a name. */
val FeatureId.displayName: String
    get() = when (this) {
        FeatureId.COMMENTS -> "comments"
        FeatureId.ONLINE_LYRICS -> "online lyrics"
        FeatureId.AUTO_SONG_INFO -> "automatic song info"
        FeatureId.AUTO_TRANSLATE -> "automatic translation"
        FeatureId.AUTO_TRANSLATE_COMMENTS -> "translating comments"
        FeatureId.SAVE_TRANSLATIONS -> "saving translations"
        FeatureId.YOUTUBE -> "YouTube"
        FeatureId.DOWNLOADS -> "downloads"
        FeatureId.LIKE_DOWNLOADS -> "saving liked songs"
        FeatureId.RESOLVED_DOWNLOADS -> "saving matched songs"
        FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS -> "offline playlists"
        FeatureId.YOUTUBE_LIKE_DOWNLOADS -> "offline likes"
        FeatureId.AUTOPLAY -> "online recommendations"
        FeatureId.FRESH_MIX -> "fresh mix suggestions"
        FeatureId.DEEZER_ARTISTS -> "Deezer artist search"
        FeatureId.LAST_FM_LOVE -> "loving songs on Last.fm"
        FeatureId.LAST_FM_RADIO -> "Last.fm radio picks"
        FeatureId.PROFILE_BUTTON -> "the profile button"
        FeatureId.FLOATING_LYRICS -> "floating lyrics"
        FeatureId.NOTIFICATIONS -> "notifications"
        FeatureId.EQUALIZER -> "the equalizer"
        FeatureId.VOLUME_LEVELLING -> "volume levelling"
        FeatureId.SKIP_SILENCE -> "skipping silence"
        FeatureId.BIT_PERFECT -> "bit-perfect output"
        FeatureId.OFFLINE_MODE -> "offline mode"
        FeatureId.DATA_SAVER -> "data saver"
        FeatureId.SOULSEEK -> "Soulseek"
        FeatureId.SOULSEEK_SHARING -> "Soulseek sharing"
        FeatureId.SOULSEEK_DOWNLOADS -> "Soulseek downloads"
    }

val FeatureId.sentenceStart: String get() = displayName.replaceFirstChar(Char::uppercase)
