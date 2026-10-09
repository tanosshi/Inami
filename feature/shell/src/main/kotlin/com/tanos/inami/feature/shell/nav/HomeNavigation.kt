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

/** Home shortcuts always push a screen onto the Home stack so back returns to Home and no tab state changes. */
internal fun TopLevelBackStack.openHomeDestination(destination: NavKey) {
    when (destination) {
        RecentlyPlayed, MostPlayed, RecentlyAdded, FavouritesDetail, GenresDetail, OnThisDay -> add(destination)
        else -> error("Unsupported Home destination: $destination")
    }
}
