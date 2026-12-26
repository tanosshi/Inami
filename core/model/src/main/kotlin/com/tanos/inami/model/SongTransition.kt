package com.tanos.inami.model

/** What happens between two songs. Crossfade wins while both older settings are on. */
enum class SongTransition { NONE, GAPLESS, CROSSFADE }

val SongGapRange = 0..10

val AppSettings.songTransition: SongTransition
    get() = when {
        crossfadeEnabled -> SongTransition.CROSSFADE
        gaplessPlaybackEnabled -> SongTransition.GAPLESS
        else -> SongTransition.NONE
    }
