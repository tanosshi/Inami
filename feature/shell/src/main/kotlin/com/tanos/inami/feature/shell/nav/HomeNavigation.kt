package com.tanos.inami.feature.shell.nav

import androidx.navigation3.runtime.NavKey

internal fun TopLevelBackStack.openHomeDestination(destination: NavKey) {
    when (destination) {
        Tracks, Favourites -> switchTo(destination)
        RecentlyPlayed, MostPlayed -> add(destination)
        else -> error("Unsupported Home destination: $destination")
    }
}
