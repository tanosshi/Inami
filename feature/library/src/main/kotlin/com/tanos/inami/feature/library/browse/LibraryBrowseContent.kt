package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.ArtistGridShape
import com.tanos.inami.model.CollectionLayout

@Composable
fun InamiAlbumsContent(
    state: UiState<List<Album>>,
    onAlbumClick: (Long) -> Unit,
    onAlbumLongClick: (Album) -> Unit = {},
    sortField: LibrarySortField = LibrarySortField.TITLE,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    sortKey: Any = sortField,
    layout: CollectionLayout = CollectionLayout.GRID,
) {
    LibraryStateHost(state, "No albums yet", modifier) { albums ->
        LibraryCollection(
            layout = layout,
            items = albums,
            itemKey = Album::id,
            labelForItem = { album, index, totalCount -> albumScrollLabel(album, sortField, index, totalCount) },
            sortKey = sortKey,
            contentPadding = contentPadding,
            testTag = "albums_grid",
        ) { album, index ->
            val subtitle = albumSubtitle(album)
            when (layout) {
                CollectionLayout.GRID -> AlbumTile(
                    album = album,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                )
                CollectionLayout.COMPACT_GRID -> CaptionedCoverTile(
                    artwork = album.artworkUri,
                    title = album.name,
                    subtitle = album.artistName,
                    circle = false,
                    compact = true,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                )
                CollectionLayout.CARDS -> CollectionCard(
                    index = index,
                    count = albums.size,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                ) {
                    CardArtwork(album.artworkUri, circle = false)
                    CollectionCardText(album.name, subtitle, Modifier.weight(1f))
                }
                CollectionLayout.LIST -> {
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = album.name,
                        subtitle = subtitle,
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                haptic.microDialPrecision()
                                onAlbumClick(album.id)
                            },
                            onLongClick = {
                                haptic.screenTransition()
                                onAlbumLongClick(album)
                            },
                        ),
                        leadingIcon = {
                            ArtworkImage(
                                model = album.artworkUri,
                                contentDescription = null,
                                shape = InamiArtworkShapes.thumbnail,
                                modifier = Modifier.size(48.dp),
                                crossfade = false,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun albumSubtitle(album: Album): String = buildString {
    append(album.artistName)
    album.year?.takeIf { it > 0 }?.let { append(" · ").append(it) }
    if (album.trackCount > 0) append(" · ${album.trackCount} ${if (album.trackCount == 1) "song" else "songs"}")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTile(
    album: Album,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    subtitle: String = album.artistName,
) {
    OverlayCoverTile(
        artwork = album.artworkUri,
        title = album.name,
        subtitle = subtitle,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    )
}

@Composable
fun InamiArtistsContent(
    state: UiState<List<Artist>>,
    onArtistClick: (Long) -> Unit,
    onArtistLongClick: (Artist) -> Unit = {},
    sortField: LibrarySortField = LibrarySortField.TITLE,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    sortKey: Any = sortField,
    layout: CollectionLayout = CollectionLayout.LIST,
    gridShape: ArtistGridShape = ArtistGridShape.CIRCLE,
) {
    val gridArtShape = artistGridArtShape(gridShape)
    LibraryStateHost(state, "No artists yet", modifier) { artists ->
        LibraryCollection(
            layout = layout,
            items = artists,
            itemKey = Artist::id,
            labelForItem = { artist, index, totalCount -> artistScrollLabel(artist, sortField, index, totalCount) },
            sortKey = sortKey,
            contentPadding = contentPadding,
            testTag = "artists_list",
        ) { artist, index ->
            val name = com.tanos.inami.model.ArtistCredit.primary(artist.name)
            val personIcon: @Composable () -> Unit = {
                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.fillMaxSize().padding(12.dp))
            }
            when (layout) {
                CollectionLayout.GRID, CollectionLayout.COMPACT_GRID -> CaptionedCoverTile(
                    artwork = artist.imageUri,
                    title = name,
                    subtitle = if (layout == CollectionLayout.GRID) artistSubtitle(artist) else null,
                    circle = true,
                    compact = layout == CollectionLayout.COMPACT_GRID,
                    artShape = gridArtShape,
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { onArtistLongClick(artist) },
                    fallbackIcon = personIcon,
                )
                CollectionLayout.CARDS -> CollectionCard(
                    index = index,
                    count = artists.size,
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { onArtistLongClick(artist) },
                ) {
                    CardArtwork(artist.imageUri, circle = true, fallbackIcon = personIcon)
                    CollectionCardText(name, artistSubtitle(artist), Modifier.weight(1f))
                }
                CollectionLayout.LIST -> {
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = name,
                        subtitle = artistSubtitle(artist),
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                haptic.microDialPrecision()
                                onArtistClick(artist.id)
                            },
                            onLongClick = {
                                haptic.screenTransition()
                                onArtistLongClick(artist)
                            },
                        ),
                        leadingIcon = {
                            ArtworkImage(
                                model = artist.imageUri,
                                contentDescription = null,
                                shape = CircleShape,
                                modifier = Modifier.size(48.dp),
                                crossfade = false,
                                fallbackIcon = {
                                    Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(48.dp))
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun artistSubtitle(artist: Artist): String {
    val albums = "${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}"
    val tracks = "${artist.trackCount} ${if (artist.trackCount == 1) "track" else "tracks"}"
    return "$albums • $tracks"
}

private fun albumScrollLabel(
    album: Album,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
): String = when (field) {
    LibrarySortField.ARTIST -> bucket(album.artistName)
    LibrarySortField.YEAR -> album.year?.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.TRACK_NUMBER -> countOf(album.trackCount, "song")
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> "${index + 1} / $totalCount"
    else -> bucket(album.name)
}

private fun artistScrollLabel(
    artist: Artist,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
): String = when (field) {
    LibrarySortField.ALBUM -> countOf(artist.albumCount, "album")
    LibrarySortField.TRACK_NUMBER -> countOf(artist.trackCount, "song")
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> "${index + 1} / $totalCount"
    else -> bucket(artist.name)
}

private val RoundedArtistShape = RoundedCornerShape(percent = 30)

@Composable
private fun artistGridArtShape(shape: ArtistGridShape): Shape = when (shape) {
    ArtistGridShape.CIRCLE -> CircleShape
    ArtistGridShape.ROUNDED -> RoundedArtistShape
    ArtistGridShape.APP_CORNERS -> cardShapes.medium
}

private fun bucket(value: String): String = value.trim().firstOrNull()?.uppercase() ?: "#"
