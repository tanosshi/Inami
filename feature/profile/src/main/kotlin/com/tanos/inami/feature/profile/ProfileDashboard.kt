package com.tanos.inami.feature.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.profile.viewmodel.ProfileScreenUiState
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState
import java.text.NumberFormat

internal enum class ProfileMode {
    INAMI,
    LAST_FM,
}

internal fun initialProfileMode(isLastFmLoggedIn: Boolean): ProfileMode =
    if (isLastFmLoggedIn) ProfileMode.LAST_FM else ProfileMode.INAMI

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileDashboard(
    uiState: ProfileScreenUiState,
    onRefresh: () -> Unit,
    onConnectLastFm: () -> Unit,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLastFmLoggedIn = uiState.profile.isLoggedIn
    var mode by rememberSaveable(isLastFmLoggedIn) {
        mutableStateOf(initialProfileMode(isLastFmLoggedIn))
    }

    PullToRefreshBox(
        isRefreshing = mode == ProfileMode.LAST_FM && uiState.isRefreshing,
        onRefresh = {
            if (mode == ProfileMode.LAST_FM) onRefresh()
        },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isLastFmLoggedIn) {
                item {
                    ProfileModeSwitch(
                        mode = mode,
                        onModeChange = { mode = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp),
                    )
                }
            }

            uiState.refreshError?.takeIf { mode == ProfileMode.LAST_FM }?.let { error ->
                item {
                    InlineNotice(
                        title = "Could not refresh Last.fm",
                        message = error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp),
                    )
                }
            }

            item {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        val direction = if (targetState == ProfileMode.LAST_FM) 1 else -1
                        (fadeIn() + slideInHorizontally { it / 8 * direction })
                            .togetherWith(fadeOut() + slideOutHorizontally { -it / 8 * direction })
                            .using(SizeTransform(clip = false))
                    },
                    label = "profile_source",
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp),
                ) { activeMode ->
                    when (activeMode) {
                        ProfileMode.LAST_FM -> LastFmDashboard(
                            profile = uiState.profile,
                            onArtistClick = onArtistClick,
                        )

                        ProfileMode.INAMI -> InamiDashboard(
                            uiState = uiState,
                            showConnectAction = uiState.lastFmEnabled && !isLastFmLoggedIn,
                            onConnectLastFm = onConnectLastFm,
                            onArtistClick = onArtistClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileModeSwitch(
    mode: ProfileMode,
    onModeChange: (ProfileMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (mode == ProfileMode.LAST_FM) "Last.fm profile" else "Inami profile",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (mode == ProfileMode.LAST_FM) {
                        "Account listening history"
                    } else {
                        "Listening stored on this device"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Inami",
                style = MaterialTheme.typography.labelMedium,
                color = if (mode == ProfileMode.INAMI) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Switch(
                checked = mode == ProfileMode.LAST_FM,
                onCheckedChange = {
                    onModeChange(if (it) ProfileMode.LAST_FM else ProfileMode.INAMI)
                },
            )
            Text(
                text = "Last.fm",
                style = MaterialTheme.typography.labelMedium,
                color = if (mode == ProfileMode.LAST_FM) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun InamiDashboard(
    uiState: ProfileScreenUiState,
    showConnectAction: Boolean,
    onConnectLastFm: () -> Unit,
    onArtistClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier.animateContentSize(spring()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IdentityCard(
            title = "Your listening",
            subtitle = "Private, on-device profile",
            badge = "Inami",
            avatarUrl = null,
            isLastFm = false,
        )
        StatGrid(
            stats = listOf(
                ProfileStat("Plays", formatProfileCount(uiState.localPlayCount)),
                ProfileStat("Artists", formatProfileCount(uiState.localArtistCount.toLong())),
                ProfileStat("Listening", formatListeningDuration(uiState.totalListeningMs)),
            ),
        )
        CompactRankedSection(
            title = "Top artists",
            entries = uiState.topArtists.take(5).map {
                RankedProfileEntry(
                    title = it.name,
                    subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
                    artworkUrl = null,
                    onClick = { onArtistClick(it.name) },
                )
            },
            emptyMessage = "Play music to build your artist history.",
        )
        CompactRankedSection(
            title = "Top songs",
            entries = uiState.topTracks.take(5).map {
                RankedProfileEntry(
                    title = it.title,
                    subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
                    artworkUrl = null,
                )
            },
            emptyMessage = "Your most-played songs will appear here.",
        )
        if (showConnectAction) {
            ConnectionCard(onConnectLastFm)
        }
    }
}

@Composable
private fun LastFmDashboard(
    profile: ProfileUiState,
    onArtistClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier.animateContentSize(spring()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IdentityCard(
            title = profile.realName.ifBlank { profile.username },
            subtitle = if (profile.realName.isBlank()) "Last.fm listener" else "@${profile.username}",
            badge = "Last.fm",
            avatarUrl = profile.avatarUrl,
            isLastFm = true,
        )
        StatGrid(
            stats = listOf(
                ProfileStat("Scrobbles", formatProfileCount(profile.totalScrobbles)),
                ProfileStat("Today", formatProfileCount(profile.scrobblesToday.toLong())),
                ProfileStat("Artists", formatProfileCount(profile.artistCount.toLong())),
                ProfileStat("Albums", formatProfileCount(profile.albumCount.toLong())),
            ),
        )
        RecentListening(profile.recentTracks.take(4))
        CompactRankedSection(
            title = "Top artists",
            entries = profile.topArtists.take(5).map { it.toEntry(onArtistClick) },
            emptyMessage = "No Last.fm artist history yet.",
        )
        CompactRankedSection(
            title = "Top songs",
            entries = profile.topTracks.take(5).map(LastFmTrackPlayCount::toEntry),
            emptyMessage = "No Last.fm song history yet.",
        )
        CompactRankedSection(
            title = "Top albums",
            entries = profile.topAlbums.take(5).map(LastFmAlbumPlayCount::toEntry),
            emptyMessage = "No Last.fm album history yet.",
        )
    }
}

@Composable
private fun IdentityCard(
    title: String,
    subtitle: String,
    badge: String,
    avatarUrl: String?,
    isLastFm: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isLastFm) {
                ArtworkImage(
                    model = avatarUrl,
                    contentDescription = "Last.fm profile picture",
                    modifier = Modifier.size(76.dp),
                    shape = RoundedCornerShape(22.dp),
                    fallbackIcon = {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                    },
                )
            } else {
                Surface(
                    modifier = Modifier.size(76.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                ) {
                    Text(
                        text = badge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class ProfileStat(val label: String, val value: String)

@Composable
private fun StatGrid(stats: List<ProfileStat>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.chunked(2).forEach { rowStats ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowStats.forEach { stat ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = stat.value,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                text = stat.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (rowStats.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RecentListening(items: List<LastFmRecentTrack>) {
    ProfileSection(title = "Recent listening") {
        if (items.isEmpty()) {
            EmptySectionText("No recent Last.fm songs.")
        } else {
            items.forEach { track ->
                ProfileEntryRow(
                    title = track.name,
                    subtitle = if (track.isNowPlaying) {
                        "${track.artist} · Playing now"
                    } else {
                        track.artist
                    },
                    artworkUrl = track.artworkUrl,
                )
            }
        }
    }
}

private data class RankedProfileEntry(
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val onClick: (() -> Unit)? = null,
)

@Composable
private fun CompactRankedSection(
    title: String,
    entries: List<RankedProfileEntry>,
    emptyMessage: String,
) {
    ProfileSection(title) {
        if (entries.isEmpty()) {
            EmptySectionText(emptyMessage)
        } else {
            entries.forEach { entry ->
                ProfileEntryRow(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    artworkUrl = entry.artworkUrl,
                    onClick = entry.onClick,
                )
            }
        }
    }
}

@Composable
private fun ProfileSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
private fun ProfileEntryRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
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
}

@Composable
private fun EmptySectionText(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ConnectionCard(onConnectLastFm: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Cloud,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Connect Last.fm",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Add account scrobbles to this profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.76f),
                )
            }
            Button(onClick = onConnectLastFm) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun InlineNotice(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun LastFmArtistPlayCount.toEntry(
    onArtistClick: (String) -> Unit,
) = RankedProfileEntry(
    title = name,
    subtitle = "${formatProfileCount(playCount)} plays",
    artworkUrl = artworkUrl,
    onClick = { onArtistClick(name) },
)

private fun LastFmTrackPlayCount.toEntry() = RankedProfileEntry(
    title = name,
    subtitle = "$artist · ${formatProfileCount(playCount)} plays",
    artworkUrl = artworkUrl,
)

private fun LastFmAlbumPlayCount.toEntry() = RankedProfileEntry(
    title = name,
    subtitle = "$artist · ${formatProfileCount(playCount)} plays",
    artworkUrl = artworkUrl,
)

private fun formatProfileCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

private fun formatListeningDuration(milliseconds: Long): String {
    val minutes = (milliseconds / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60L
    return if (hours > 0) "${hours}h ${minutes % 60}m" else "${minutes}m"
}
