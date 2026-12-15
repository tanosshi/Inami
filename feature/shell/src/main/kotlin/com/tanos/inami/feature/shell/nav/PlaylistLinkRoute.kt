package com.tanos.inami.feature.shell.nav

import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.streaming.search.PlaylistLinkSource
import com.tanos.inami.feature.streaming.search.SearchPlaylistLink

fun SearchPlaylistLink.toNavKey(): NavKey = when (source) {
    PlaylistLinkSource.YOUTUBE_MUSIC -> OnlinePlaylistDetail(playlistId, title, thumbnailUrl, trackCount)
    PlaylistLinkSource.SPOTIFY -> SpotifyPlaylistOpen(playlistId, title, thumbnailUrl)
}
