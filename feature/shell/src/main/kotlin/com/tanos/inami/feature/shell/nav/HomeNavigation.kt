package com.tanos.inami.feature.shell.nav

import androidx.navigation3.runtime.NavKey

internal fun topNavRoutesWithTransientSelection(
    configuredRoutes: List<NavKey>,
    selectedRoute: NavKey,
): List<NavKey> = if (selectedRoute == Favourites && selectedRoute !in configuredRoutes) {
    configuredRoutes + selectedRoute
} else {
    configuredRoutes
}

internal fun TopLevelBackStack.openHomeDestination(destination: NavKey) {
    when (destination) {
        Tracks, Favourites -> switchTo(destination)
        RecentlyPlayed, MostPlayed -> add(destination)
        else -> error("Unsupported Home destination: $destination")
    }
}
