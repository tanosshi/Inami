package com.tanos.inami.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.util.formatLocalizedInteger
import com.tanos.inami.feature.profile.viewmodel.ProfileScreenUiState
import com.tanos.inami.feature.profile.viewmodel.ProfileViewModel
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SongPlayCount

@Suppress("UNUSED_PARAMETER")
@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: () -> Unit = {},
    onOpenGenreRecs: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onRecentTrackClick: (LastFmRecentTrack) -> Unit = {},
    profileViewModel: ProfileViewModel = hiltViewModel(),
) {
    val uiState by profileViewModel.uiState.collectAsStateWithLifecycle()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding),
        ) {
            InamiTopBar(
                title = "Profile",
                onNavigateUp = onNavigateUp,
            )
            ProfileDashboard(
                uiState = uiState,
                onRefresh = profileViewModel::refresh,
                onConnectLastFm = onConnectLastFm,
                onOpenSettings = onOpenSettings,
                onArtistClick = onArtistClick,
                onRecentTrackClick = onRecentTrackClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ProfileContent(
    uiState: ProfileScreenUiState,
    onRefresh: () -> Unit,
    onConnectLastFm: () -> Unit,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            uiState.refreshError?.let { message ->
                item {
                    MessageCard(
                        title = "Last.fm refresh failed",
                        message = message,
                    )
                }
            }

            if (uiState.lastFmEnabled && uiState.profile.isLoggedIn) {
                item { ProfileHeader(uiState.profile) }
                item { ProfileStats(uiState.profile) }
                item { RecentTracks(uiState.profile.recentTracks.take(4)) }
                item {
                    TopArtists(
                        items = uiState.profile.topArtists,
                        onArtistClick = onArtistClick,
                    )
                }
                item { TopTracks(uiState.profile.topTracks) }
                item { TopAlbums(uiState.profile.topAlbums) }
            } else {
                item { LocalProfileHeader() }
                item {
                    LocalProfileStats(
                        playCount = uiState.localPlayCount,
                        artistCount = uiState.localArtistCount,
                        listeningMs = uiState.totalListeningMs,
                    )
                }
                item {
                    LocalTopArtists(
                        items = uiState.topArtists,
                        onArtistClick = onArtistClick,
                    )
                }
                item { LocalTopTracks(uiState.topTracks) }
                item {
                    EmptyProfile(
                        title = if (uiState.lastFmEnabled) "Last.fm not connected" else "Local listening profile",
                        message = if (uiState.lastFmEnabled) {
                            "Connect Last.fm to add account scrobbles and recent listening history."
                        } else {
                            "Your profile uses local telemetry. Last.fm is optional."
                        },
                        actionLabel = if (uiState.lastFmEnabled) "Connect Last.fm" else "Open Last.fm",
                        onAction = onConnectLastFm,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalProfileHeader() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Your local profile",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Built from listening telemetry stored on this device",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LocalProfileStats(
    playCount: Long,
    artistCount: Int,
    listeningMs: Long,
) {
    SectionCard(title = "Listening stats") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ProfileStat(formatCount(playCount), "Plays", Modifier.weight(1f))
            ProfileStat(formatCount(artistCount.toLong()), "Artists", Modifier.weight(1f))
            ProfileStat(formatListeningTime(listeningMs), "Listening", Modifier.weight(1f))
        }
    }
}

@Composable
private fun LocalTopArtists(
    items: List<ArtistPlayCount>,
    onArtistClick: (String) -> Unit,
) {
    SectionCard(title = "Top artists") {
        if (items.isEmpty()) {
            Text(
                text = "No local artist plays yet",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            items.take(8).forEach { artist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onArtistClick(artist.name) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = artist.name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatCount(artist.playCount.toLong())} plays",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalTopTracks(items: List<SongPlayCount>) {
    SectionCard(title = "Top tracks") {
        if (items.isEmpty()) {
            Text(
                text = "No local track plays yet",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            items.take(8).forEach { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = track.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatCount(track.playCount.toLong())} plays",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatListeningTime(milliseconds: Long): String {
    val totalMinutes = milliseconds.coerceAtLeast(0L) / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun EmptyProfile(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onAction,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ProfileHeader(profile: ProfileUiState) {
    val displayName = profile.realName.ifBlank { profile.username }
    val subtitle = if (profile.realName.isBlank()) {
        "Last.fm listener"
    } else {
        "@${profile.username}"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArtworkImage(
                model = profile.avatarUrl,
                contentDescription = "Last.fm profile picture",
                modifier = Modifier.size(96.dp),
                shape = RoundedCornerShape(24.dp),
                fallbackIcon = {
                    Icon(
                        imageVector = Icons.Filled.AccountCircle,
                        contentDescription = "Default profile picture",
                        modifier = Modifier.size(60.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatCount(profile.scrobblesToday)} scrobbles today",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProfileStats(profile: ProfileUiState) {
    SectionCard(title = "Last.fm stats") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ProfileStat(
                value = formatCount(profile.totalScrobbles),
                label = "Scrobbles",
                modifier = Modifier.weight(1f),
            )
            ProfileStat(
                value = formatCount(profile.artistCount),
                label = "Artists",
                modifier = Modifier.weight(1f),
            )
            ProfileStat(
                value = formatCount(profile.albumCount),
                label = "Albums",
                modifier = Modifier.weight(1f),
            )
            ProfileStat(
                value = formatCount(profile.trackCount),
                label = "Tracks",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ProfileStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun RecentTracks(items: List<LastFmRecentTrack>) {
    SectionCard(title = "Recent songs") {
        if (items.isEmpty()) {
            Text(
                text = "No recent songs",
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEach { track ->
                    RecentTrackCard(track)
                }
            }
        }
    }
}

@Composable
private fun RecentTrackCard(track: LastFmRecentTrack) {
    Surface(
        modifier = Modifier.width(116.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            ArtworkImage(
                model = track.artworkUrl,
                contentDescription = track.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp),
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = track.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TopArtists(
    items: List<LastFmArtistPlayCount>,
    onArtistClick: (String) -> Unit,
) {
    RankedSection(
        title = "Top artists",
        emptyMessage = "No top artists from Last.fm yet.",
        size = items.size,
    ) {
        items.take(TOP_ITEM_LIMIT).forEachIndexed { index, artist ->
            RankedItem(
                index = index,
                title = artist.name,
                subtitle = "${formatCount(artist.playCount)} plays",
                artworkUrl = artist.artworkUrl,
                modifier = Modifier.clickable { onArtistClick(artist.name) },
            )
        }
    }
}

@Composable
private fun TopTracks(items: List<LastFmTrackPlayCount>) {
    RankedSection(
        title = "Top tracks",
        emptyMessage = "No top tracks from Last.fm yet.",
        size = items.size,
    ) {
        items.take(TOP_ITEM_LIMIT).forEachIndexed { index, track ->
            RankedItem(
                index = index,
                title = track.name,
                subtitle = "${track.artist} · ${formatCount(track.playCount)} plays",
                artworkUrl = track.artworkUrl,
            )
        }
    }
}

@Composable
private fun TopAlbums(items: List<LastFmAlbumPlayCount>) {
    RankedSection(
        title = "Top albums",
        emptyMessage = "No top albums from Last.fm yet.",
        size = items.size,
    ) {
        items.take(TOP_ITEM_LIMIT).forEachIndexed { index, album ->
            RankedItem(
                index = index,
                title = album.name,
                subtitle = "${album.artist} · ${formatCount(album.playCount)} plays",
                artworkUrl = album.artworkUrl,
            )
        }
    }
}

@Composable
private fun RankedSection(
    title: String,
    emptyMessage: String,
    size: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    SectionCard(title = title) {
        if (size == 0) {
            Text(
                text = emptyMessage,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun RankedItem(
    index: Int,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "${index + 1}",
            modifier = Modifier.width(24.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        ArtworkImage(
            model = artworkUrl,
            contentDescription = title,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(12.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}

@Composable
private fun MessageCard(
    title: String,
    message: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

private fun formatCount(value: Number): String = formatLocalizedInteger(value)

private const val TOP_ITEM_LIMIT = 10
