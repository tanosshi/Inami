package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Where the library pages are switched on phones. Wide windows always use the rail. */
@Serializable
enum class NavMode {
    BOTTOM,
    TOP_AUXIO,

    /** A narrow bar along one edge, in a [SideNavStyle]. */
    SIDE,

    /** The page name is the title, and tapping it lists all pages. */
    MENU,
}
