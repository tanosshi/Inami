package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.PlayerControlStyle

/** What each layout actually draws, for the choice that used to be three bare names. */
internal fun PlayerControlStyle.description(): String = when (this) {
    PlayerControlStyle.MATERIAL -> "Tonal card with Material You buttons"
    PlayerControlStyle.GLASS -> "Cover art behind poster-style glass"
    PlayerControlStyle.PLAIN -> "Flat desktop look, plain buttons"
}
