package com.tanos.inami.feature.shell.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey

data class RouteMeta(val label: String, val icon: ImageVector)

fun routeMeta(key: NavKey): RouteMeta = when (key) {
    Home -> RouteMeta("Home", Icons.Filled.Home)
    Tracks -> RouteMeta("Tracks", Icons.Filled.MusicNote)
    Albums -> RouteMeta("Albums", Icons.Filled.Album)
    Artists -> RouteMeta("Artists", Icons.Filled.Person)
    Playlists -> RouteMeta("Playlists", Icons.AutoMirrored.Filled.QueueMusic)
    Folders -> RouteMeta("Folders", Icons.Filled.Folder)
    Genres -> RouteMeta("Genres", Icons.Filled.Category)
    Favourites -> RouteMeta("Favourites", Icons.Filled.Favorite)
    Settings -> RouteMeta("Settings", Icons.Filled.Settings)
    else -> RouteMeta(key.toString(), Icons.Filled.MusicNote)
}
