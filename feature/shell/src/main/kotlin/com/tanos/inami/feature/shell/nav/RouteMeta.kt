package com.tanos.inami.feature.shell.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey

data class RouteMeta(val label: String, val icon: ImageVector, val outlinedIcon: ImageVector = icon)

fun routeMeta(key: NavKey): RouteMeta = when (key) {
    Home -> RouteMeta("Home", Icons.Filled.Home, Icons.Outlined.Home)
    Library -> RouteMeta("Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
    Tracks -> RouteMeta("Tracks", Icons.Filled.MusicNote, Icons.Outlined.MusicNote)
    Albums -> RouteMeta("Albums", Icons.Filled.Album, Icons.Outlined.Album)
    Artists -> RouteMeta("Artists", Icons.Filled.Person, Icons.Outlined.Person)
    Playlists -> RouteMeta("Playlists", Icons.AutoMirrored.Filled.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic)
    Folders -> RouteMeta("Folders", Icons.Filled.Folder, Icons.Outlined.Folder)
    Genres -> RouteMeta("Genres", Icons.Filled.Category, Icons.Outlined.Category)
    Favourites -> RouteMeta("Favourites", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder)
    Settings -> RouteMeta("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    else -> RouteMeta(key.toString(), Icons.Filled.MusicNote, Icons.Outlined.MusicNote)
}
