package com.tanos.inami.model

/** False for a look that seeks on its picture and never brings the bar in [PlayerLookSnapshot.progressBarStyle] back by itself. */
val PlayerLookSnapshot.usesSeekBarStyle: Boolean
    get() {
        val style = playerStyle.expressive
        return when {
            uiPreset != UiPreset.DEFAULT || !style.layout.seeksOnPicture -> true
            style.layout == ExpressiveLayout.DIAL -> false
            style.layout == ExpressiveLayout.TIDE && !style.touchSeek -> true
            else -> playerAlwaysShowLyrics
        }
    }

/** Whether anything in the player draws the song's loudness, which has to be read from the audio first. */
val AppSettings.showsWaveform: Boolean
    get() = progressBarStyle == ProgressBarStyle.WAVEFORM ||
        (progressBarStateStyles.draggingEnabled && progressBarStateStyles.draggingStyle == ProgressBarStyle.WAVEFORM) ||
        (progressBarStateStyles.pausedEnabled && progressBarStateStyles.pausedStyle == ProgressBarStyle.WAVEFORM) ||
        (uiPreset == UiPreset.DEFAULT && playerStyle.expressive.layout == ExpressiveLayout.SOUND_BARS)
