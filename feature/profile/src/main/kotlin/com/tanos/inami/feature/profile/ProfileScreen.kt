package com.tanos.inami.feature.profile

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.profile.component.ArtistFanBoard
import com.tanos.inami.feature.profile.component.EnergyScoreGauge
import com.tanos.inami.feature.profile.component.TagCloud
import com.tanos.inami.feature.profile.viewmodel.FanBoardUiState
import com.tanos.inami.feature.profile.viewmodel.FanBoardViewModel
import com.tanos.inami.feature.profile.viewmodel.ProfileScreenUiState
import com.tanos.inami.feature.profile.viewmodel.ProfileViewModel
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SongPlayCount

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: () -> Unit = {},
    onOpenGenreRecs: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    profileViewModel: ProfileViewModel = hiltViewModel(),
    fanBoardViewModel: FanBoardViewModel = hiltViewModel(),
) {
    val uiState by profileViewModel.uiState.collectAsStateWithLifecycle()
    val fanBoardState by fanBoardViewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding),
    ) {
        InamiTopBar(
            title = "Profile",
            onNavigateUp = onNavigateUp,
        )
        ProfileContent(
            uiState = uiState,
            fanBoardState = fanBoardState,
            onRefresh = profileViewModel::refresh,
            onOpenGenreRecs = onOpenGenreRecs,
            onConnectLastFm = onConnectLastFm,
            onTagClick = onTagClick,
            onArtistClick = onArtistClick,
            onUpload = fanBoardViewModel::saveUpload,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileContent(
    uiState: ProfileScreenUiState,
    fanBoardState: FanBoardUiState,
    onRefresh: () -> Unit,
    onOpenGenreRecs: () -> Unit,
    onConnectLastFm: () -> Unit,
    onTagClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onUpload: (String, Uri) -> Unit,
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
            item {
                ProfileHeader(
                    state = uiState.profile,
                    onConnectLastFm = onConnectLastFm,
                )
            }
            item { ProfileSummary(uiState) }
            item { TopTracks(items = uiState.topTracks) }
            item { TopArtists(items = uiState.topArtists) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Today")
                    if (uiState.energyScore.localDate.isBlank()) {
                        MissingProfileData("Energy insight appears after listening activity is recorded.")
                    } else {
                        EnergyScoreGauge(
                            energy = uiState.energyScore.energy,
                            mainstream = uiState.energyScore.mainstream,
                        )
                    }
                }
            }
            item {
                Button(
                    onClick = onOpenGenreRecs,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Explore, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Open your For-You feed")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Your genres")
                    if (uiState.tagCloud.isEmpty()) {
                        MissingProfileData("Play more music to build your tag cloud.")
                    } else {
                        TagCloud(tags = uiState.tagCloud, onTagClick = onTagClick)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Artist board")
                    ArtistFanBoard(
                        images = fanBoardState.images,
                        onUpload = onUpload,
                        onArtistClick = onArtistClick,
                        modifier = Modifier.heightIn(max = 520.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    state: ProfileUiState,
    onConnectLastFm: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            model = state.avatarUrl.takeUnless { it.isNullOrEmpty() },
            contentDescription = "Profile avatar",
            modifier = Modifier.size(96.dp),
            shape = RoundedCornerShape(24.dp),
        )
        if (state.isLoggedIn) {
            Text(
                text = state.username,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "${state.scrobblesToday} scrobbles today",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "Not signed in",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Local listening stats remain available.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onConnectLastFm,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Sign in to Last.fm")
            }
        }
    }
}

@Composable
private fun ProfileSummary(uiState: ProfileScreenUiState) {
    val profile = uiState.profile
    val totalPlays =
        if (profile.isLoggedIn && profile.totalScrobbles > 0L) {
            profile.totalScrobbles
        } else {
            uiState.localPlayCount
        }
    val artistCount =
        if (profile.isLoggedIn && profile.artistCount > 0) {
            profile.artistCount
        } else {
            uiState.localArtistCount
        }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Listening overview")
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileMetric(
                        icon = Icons.Filled.PlayArrow,
                        value = totalPlays.toString(),
                        label = "Total plays",
                        modifier = Modifier.weight(1f),
                    )
                    ProfileMetric(
                        icon = Icons.Filled.Mic,
                        value = artistCount.toString(),
                        label = "Artists",
                        modifier = Modifier.weight(1f),
                    )
                    ProfileMetric(
                        icon = Icons.Filled.Schedule,
                        value = formatListeningHours(uiState.totalListeningMs),
                        label = "Local time",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (profile.isLoggedIn) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProfileMetric(
                            icon = Icons.Filled.MusicNote,
                            value = profile.trackCount.toString(),
                            label = "Tracks",
                            modifier = Modifier.weight(1f),
                        )
                        ProfileMetric(
                            icon = Icons.Filled.Album,
                            value = profile.albumCount.toString(),
                            label = "Albums",
                            modifier = Modifier.weight(1f),
                        )
                        ProfileMetric(
                            icon = Icons.Filled.PlayArrow,
                            value = profile.scrobblesToday.toString(),
                            label = "Today",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = if (profile.isLoggedIn) {
                        "Last.fm totals with listening time recorded on this device."
                    } else {
                        "Play totals from completed tracks; listening time includes all local playback."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProfileMetric(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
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
private fun TopTracks(items: List<SongPlayCount>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Top tracks")
        if (items.isEmpty()) {
            MissingProfileData("No track plays recorded yet.")
        } else {
            ProfileList {
                items.forEachIndexed { index, item ->
                    ListItem(
                        headlineContent = {
                            Text(
                                text = item.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingContent = { Text("${index + 1}") },
                        trailingContent = { Text("${item.playCount} plays") },
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TopArtists(items: List<ArtistPlayCount>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Top artists")
        if (items.isEmpty()) {
            MissingProfileData("No artist plays recorded yet.")
        } else {
            ProfileList {
                items.forEachIndexed { index, item ->
                    ListItem(
                        headlineContent = {
                            Text(
                                text = item.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingContent = { Text("${index + 1}") },
                        trailingContent = { Text("${item.playCount} plays") },
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileList(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
    ) {
        Column(content = content)
    }
}

@Composable
private fun MissingProfileData(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

private fun formatListeningHours(milliseconds: Long): String {
    if (milliseconds <= 0L) return "0 h"
    val hours = milliseconds / MILLIS_PER_HOUR
    return if (hours == 0L) "<1 h" else "$hours h"
}

private const val MILLIS_PER_HOUR = 3_600_000L

@Preview(showBackground = true)
@Composable
private fun ProfileContentPreview() {
    val sampleProfile = ProfileUiState(
        username = "tanos",
        isLoggedIn = true,
        scrobblesToday = 42,
        totalScrobbles = 128433,
        artistCount = 1204,
        albumCount = 3011,
        trackCount = 9877,
    )
    InamiTheme {
        ProfileContent(
            uiState = ProfileScreenUiState(
                profile = sampleProfile,
                totalListeningMs = 135 * MILLIS_PER_HOUR,
                localPlayCount = 2048,
                localArtistCount = 312,
            ),
            fanBoardState = FanBoardUiState(),
            onRefresh = {},
            onOpenGenreRecs = {},
            onConnectLastFm = {},
            onTagClick = {},
            onArtistClick = {},
            onUpload = { _, _ -> },
        )
    }
}
