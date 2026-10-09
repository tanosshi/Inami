package com.tanos.inami.feature.profile.screen

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmVerifyContent(
    state: LastFmAuthState.Verification,
    onConfirm: () -> Unit,
    onNotMe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profile = state.data.profile
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LastFmSteps(current = 2)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Is this you?",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = profile.username,
                style = MaterialTheme.typography.displaySmallEmphasized,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = profile.realName.ifBlank { "Last.fm listener" },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
            CountPill(profile.totalScrobbles, "scrobbles")
            CountPill(profile.artistCount.toLong(), "artists")
        }
        if (profile.recentTracks.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Last scrobbled",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    profile.recentTracks.take(VERIFY_PREVIEW_COUNT).forEach { track ->
                        ArtworkImage(
                            model = track.artworkUrl,
                            contentDescription = "${track.name} by ${track.artist}",
                            modifier = Modifier.size(64.dp),
                            shape = RoundedCornerShape(16.dp),
                            fallbackIcon = { FallbackIcon(Icons.Rounded.MusicNote) },
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = state.errorMessage != null,
            enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
            exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
        ) {
            InlineNotice(text = state.errorMessage.orEmpty(), error = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ProminentButton(
                text = if (state.isConfirming) "Connecting…" else "This is me!",
                icon = Icons.Rounded.Check,
                loading = state.isConfirming,
                onClick = onConfirm,
            )
            TextButton(
                onClick = onNotMe,
                enabled = !state.isConfirming,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Not me, use another account")
            }
        }
        Text(
            text = "Signed in to a different account on last.fm? Log out there first, then try again.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmAccountContent(
    profile: ProfileUiState,
    onOpenProfile: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasLoaded = profile.lastUpdatedEpochMillis > 0L || profile.totalScrobbles > 0L
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = profile.username,
                style = MaterialTheme.typography.headlineMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (profile.realName.isNotBlank()) {
                Text(
                    text = profile.realName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (profile.lastUpdatedEpochMillis > 0L) {
                Text(
                    text = "Synced ${relativeTime(profile.lastUpdatedEpochMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!hasLoaded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LoadingIndicator()
                Text(
                    text = "Loading your Last.fm profile…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ScrobbleTotals(profile)
            RecentScrobbles(profile.recentTracks)
            if (profile.topArtists.isNotEmpty()) {
                AccountSection("Top artists", "All time") { TopArtistsRow(profile.topArtists) }
            }
            if (profile.topAlbums.isNotEmpty()) {
                AccountSection("Top albums", "All time") { TopAlbumsRow(profile.topAlbums) }
            }
            if (profile.topTracks.isNotEmpty()) {
                AccountSection("Top tracks", "All time") { TopTracksList(profile.topTracks) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = onOpenProfile,
                modifier = Modifier.weight(1f).height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Last.fm", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.weight(1f).height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Log out", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScrobbleTotals(profile: ProfileUiState) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = grouped(profile.totalScrobbles),
                        style = MaterialTheme.typography.displaySmallEmphasized.tabularFigures(),
                        maxLines = 1,
                    )
                    Text(text = "scrobbles", style = MaterialTheme.typography.titleMedium)
                }
                Surface(shape = CircleShape, color = colors.tertiary, contentColor = colors.onTertiary) {
                    Column(
                        modifier = Modifier.size(76.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = grouped(profile.scrobblesToday.toLong()),
                            style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures(),
                            maxLines = 1,
                        )
                        Text(text = "today", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(Icons.Rounded.Person, profile.artistCount.toLong(), "artists", colors.secondaryContainer, colors.onSecondaryContainer)
            StatTile(Icons.Rounded.Album, profile.albumCount.toLong(), "albums", colors.tertiaryContainer, colors.onTertiaryContainer)
            StatTile(Icons.Rounded.MusicNote, profile.trackCount.toLong(), "tracks", colors.surfaceContainerHigh, colors.onSurface)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun androidx.compose.foundation.layout.RowScope.StatTile(
    icon: ImageVector,
    value: Long,
    label: String,
    container: Color,
    content: Color,
) {
    Surface(
        modifier = Modifier.weight(1f).fillMaxHeight(),
        shape = RoundedCornerShape(20.dp),
        color = container,
        contentColor = content,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = grouped(value),
                style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountSection(title: String, subtitle: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            subtitle?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

@Composable
private fun RecentScrobbles(tracks: List<LastFmRecentTrack>) {
    AccountSection("Recent scrobbles", null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            if (tracks.isEmpty()) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "Nothing scrobbled yet. Play something and it shows up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    tracks.forEach { track -> RecentScrobbleRow(track) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecentScrobbleRow(track: LastFmRecentTrack) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ArtworkImage(
            model = track.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(12.dp),
            fallbackIcon = { FallbackIcon(Icons.Rounded.MusicNote) },
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                style = if (track.isNowPlaying) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                color = if (track.isNowPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(track.artist, track.album).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (track.isNowPlaying) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NowPlayingBars(playing = true)
                Text("Now", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        } else {
            track.playedAtEpochSec?.let { seconds ->
                Text(
                    text = relativeTime(seconds * 1_000L),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopArtistsRow(artists: List<LastFmArtistPlayCount>) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        itemsIndexed(artists, key = { index, artist -> "${artist.name}#$index" }) { _, artist ->
            Column(
                modifier = Modifier.width(104.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ArtworkImage(
                    model = artist.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(96.dp),
                    shape = CircleShape,
                    fallbackIcon = { FallbackIcon(Icons.Rounded.Person) },
                )
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "${grouped(artist.playCount)} plays",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopAlbumsRow(albums: List<LastFmAlbumPlayCount>) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        itemsIndexed(albums, key = { index, album -> "${album.artist}|${album.name}#$index" }) { _, album ->
            Column(modifier = Modifier.width(148.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ArtworkImage(
                    model = album.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(148.dp),
                    shape = RoundedCornerShape(20.dp),
                    fallbackIcon = { FallbackIcon(Icons.Rounded.Album) },
                )
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${grouped(album.playCount)} plays",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopTracksList(tracks: List<LastFmTrackPlayCount>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            tracks.forEachIndexed { index, track ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (index == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${index + 1}", style = MaterialTheme.typography.labelLargeEmphasized.tabularFigures())
                        }
                    }
                    ArtworkImage(
                        model = track.artworkUrl,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        fallbackIcon = { FallbackIcon(Icons.Rounded.MusicNote) },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = grouped(track.playCount),
                        style = MaterialTheme.typography.labelLarge.tabularFigures(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CountPill(value: Long, label: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(grouped(value), style = MaterialTheme.typography.labelLarge.tabularFigures(), color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FallbackIcon(icon: ImageVector) {
    Box(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun InlineNotice(text: String, error: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProminentButton(
    text: String,
    icon: ImageVector?,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onClick,
        enabled = !loading,
        modifier = modifier.fillMaxWidth().height(height),
        shapes = ButtonDefaults.shapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
    ) {
        if (loading) {
            LoadingIndicator(modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)), color = LocalContentColor.current)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
        }
        Text(
            text = text,
            style = ButtonDefaults.textStyleFor(height),
            modifier = Modifier.padding(start = ButtonDefaults.iconSpacingFor(height)),
        )
    }
}

/** Two-step progress for the sign-in flow: approve on Last.fm, then confirm the account here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmSteps(current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("Approve", "Confirm").forEachIndexed { index, label ->
            val step = index + 1
            val active = step == current
            val done = step < current
            Surface(
                shape = CircleShape,
                color = when {
                    active -> MaterialTheme.colorScheme.primary
                    done -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = when {
                    active -> MaterialTheme.colorScheme.onPrimary
                    done -> MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (done) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    } else {
                        Text("$step", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                    Text(label, style = if (active) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun relativeTime(epochMillis: Long): String = remember(epochMillis) {
    DateUtils.getRelativeTimeSpanString(
        epochMillis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

private val Grouping: NumberFormat = NumberFormat.getIntegerInstance()

internal fun grouped(value: Long): String = Grouping.format(value)

private const val VERIFY_PREVIEW_COUNT = 4
