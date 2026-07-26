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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.util.formatLocalizedInteger
import com.tanos.inami.feature.profile.viewmodel.ProfileScreenUiState
import com.tanos.inami.model.LastFmAlbumPlayCount
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.ProfileUiState

internal enum class ProfileMode {
    INAMI,
    LAST_FM,
}

private val LocalProfileSeeAll = compositionLocalOf<(String) -> Unit> { {} }

internal fun initialProfileMode(isLastFmLoggedIn: Boolean): ProfileMode =
    if (isLastFmLoggedIn) ProfileMode.LAST_FM else ProfileMode.INAMI

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileDashboard(
    uiState: ProfileScreenUiState,
    onRefresh: () -> Unit,
    onConnectLastFm: () -> Unit,
    onOpenSettings: () -> Unit,
    onArtistClick: (String) -> Unit,
    onRecentTrackClick: (LastFmRecentTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLastFmLoggedIn = uiState.profile.isLoggedIn
    var mode by rememberSaveable(isLastFmLoggedIn) {
        mutableStateOf(initialProfileMode(isLastFmLoggedIn))
    }
    var seeMoreTitle by rememberSaveable { mutableStateOf<String?>(null) }
    seeMoreTitle?.let { title ->
        ProfileSeeMorePage(
            title = title,
            entries = profileSeeMoreEntries(uiState, mode, title, onArtistClick),
            isRefreshing = mode == ProfileMode.LAST_FM && uiState.isRefreshing,
            onRefresh = onRefresh,
            onBack = { seeMoreTitle = null },
            modifier = modifier,
        )
        return
    }

    CompositionLocalProvider(LocalProfileSeeAll provides { seeMoreTitle = it }) {
        PullToRefreshBox(
            isRefreshing = mode == ProfileMode.LAST_FM && uiState.isRefreshing,
        onRefresh = {
            if (mode == ProfileMode.LAST_FM) onRefresh()
        },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    ProfileOverflowMenu(
                        mode = mode,
                        isLastFmLoggedIn = isLastFmLoggedIn,
                        username = uiState.profile.username,
                        onModeChange = { mode = it },
                        onConnectLastFm = onConnectLastFm,
                        onOpenSettings = onOpenSettings,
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
                            .widthIn(max = 960.dp),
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
                        .widthIn(max = 960.dp),
                ) { activeMode ->
                    when (activeMode) {
                        ProfileMode.LAST_FM -> LastFmDashboard(
                            profile = uiState.profile,
                            onArtistClick = onArtistClick,
                            onRecentTrackClick = onRecentTrackClick,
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
}

@Composable
private fun ProfileOverflowMenu(
    mode: ProfileMode,
    isLastFmLoggedIn: Boolean,
    username: String,
    onModeChange: (ProfileMode) -> Unit,
    onConnectLastFm: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    Box {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier.size(42.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "Profile menu")
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("Open Last.fm") },
                onClick = {
                    expanded = false
                    val path = username.takeIf(String::isNotBlank)?.let { "/user/$it" }.orEmpty()
                    uriHandler.openUri("https://www.last.fm$path")
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        when {
                            !isLastFmLoggedIn -> "Connect Last.fm"
                            mode == ProfileMode.LAST_FM -> "Show local stats"
                            else -> "Show Last.fm stats"
                        },
                    )
                },
                onClick = {
                    expanded = false
                    if (isLastFmLoggedIn) {
                        onModeChange(
                            if (mode == ProfileMode.LAST_FM) ProfileMode.INAMI else ProfileMode.LAST_FM,
                        )
                    } else {
                        onConnectLastFm()
                    }
                },
            )
            DropdownMenuItem(
                text = { Text("Settings") },
                onClick = {
                    expanded = false
                    onOpenSettings()
                },
            )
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
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(modifier = Modifier.padding(4.dp)) {
            ProfileModeTab(
                selected = mode == ProfileMode.INAMI,
                label = "On device",
                icon = Icons.Filled.MusicNote,
                onClick = { onModeChange(ProfileMode.INAMI) },
                modifier = Modifier.weight(1f),
            )
            ProfileModeTab(
                selected = mode == ProfileMode.LAST_FM,
                label = "Last.fm",
                icon = Icons.Filled.Cloud,
                onClick = { onModeChange(ProfileMode.LAST_FM) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ProfileModeTab(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
    val artistEntries = uiState.topArtists.take(5).map {
        RankedProfileEntry(
            title = it.name,
            subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
            artworkUrl = null,
            onClick = { onArtistClick(it.name) },
        )
    }
    val trackEntries = uiState.topTracks.take(5).map {
        RankedProfileEntry(
            title = it.title,
            subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
            artworkUrl = null,
        )
    }
    Column(
        modifier = Modifier.animateContentSize(spring()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        IdentityCard(
            title = "User",
            subtitle = "@unknown",
            badge = "LOCAL",
            avatarUrl = null,
            isLastFm = false,
        )
        StatGrid(
            stats = listOf(
                ProfileStat("Scrobbles", formatProfileCount(uiState.localPlayCount)),
                ProfileStat("Artists", formatProfileCount(uiState.localArtistCount.toLong())),
                ProfileStat("Albums", formatProfileCount(uiState.localAlbumCount.toLong())),
                ProfileStat("Tracks", formatProfileCount(uiState.localTrackCount.toLong())),
            ),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 700.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    CompactRankedSection(
                        title = "Top artists",
                        entries = artistEntries,
                        emptyMessage = "Play music to build your artist history.",
                        modifier = Modifier.weight(1f),
                    )
                    CompactRankedSection(
                        title = "Top songs",
                        entries = trackEntries,
                        emptyMessage = "Your most-played songs will appear here.",
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    CompactRankedSection(
                        title = "Top artists",
                        entries = artistEntries,
                        emptyMessage = "Play music to build your artist history.",
                    )
                    CompactRankedSection(
                        title = "Top songs",
                        entries = trackEntries,
                        emptyMessage = "Your most-played songs will appear here.",
                    )
                }
            }
        }
        if (showConnectAction) ConnectionCard(onConnectLastFm)
    }
}

@Composable
private fun LastFmDashboard(
    profile: ProfileUiState,
    onArtistClick: (String) -> Unit,
    onRecentTrackClick: (LastFmRecentTrack) -> Unit,
) {
    val artistEntries = profile.topArtists.take(5).map { it.toEntry(onArtistClick) }
    val trackEntries = profile.topTracks.take(5).map(LastFmTrackPlayCount::toEntry)
    Column(
        modifier = Modifier.animateContentSize(spring()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        IdentityCard(
            title = profile.realName.ifBlank { profile.username },
            subtitle = if (profile.realName.isBlank()) "Last.fm listening history" else "@${profile.username}",
            badge = "LAST.FM",
            avatarUrl = profile.avatarUrl,
            isLastFm = true,
        )
        StatGrid(
            stats = listOf(
                ProfileStat("Scrobbles", formatProfileCount(profile.totalScrobbles)),
                ProfileStat("Artists", formatProfileCount(profile.artistCount.toLong())),
                ProfileStat("Albums", formatProfileCount(profile.albumCount.toLong())),
                ProfileStat("Tracks", formatProfileCount(profile.trackCount.toLong())),
            ),
        )
        RecentListening(profile.recentTracks.take(6), onRecentTrackClick)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 700.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    CompactRankedSection(
                        title = "Top artists",
                        entries = artistEntries,
                        emptyMessage = "No Last.fm artist history yet.",
                        modifier = Modifier.weight(1f),
                    )
                    CompactRankedSection(
                        title = "Top songs",
                        entries = trackEntries,
                        emptyMessage = "No Last.fm song history yet.",
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    CompactRankedSection(
                        title = "Top artists",
                        entries = artistEntries,
                        emptyMessage = "No Last.fm artist history yet.",
                    )
                    CompactRankedSection(
                        title = "Top songs",
                        entries = trackEntries,
                        emptyMessage = "No Last.fm song history yet.",
                    )
                }
            }
        }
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
    val gradient = if (isLastFm) {
        listOf(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer,
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = Color.Transparent,
    ) {
        Box(modifier = Modifier.background(Brush.linearGradient(gradient))) {
            Row(
                modifier = Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLastFm) {
                    ArtworkImage(
                        model = avatarUrl,
                        contentDescription = "Last.fm profile picture",
                        modifier = Modifier.size(88.dp),
                        shape = RoundedCornerShape(26.dp),
                        fallbackIcon = {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(54.dp),
                            )
                        },
                    )
                } else {
                    Surface(
                        modifier = Modifier.size(88.dp),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

private data class ProfileStat(val label: String, val value: String)

@Composable
private fun StatGrid(stats: List<ProfileStat>) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        items(stats, key = ProfileStat::label) { stat ->
            Column(modifier = Modifier.widthIn(min = 88.dp)) {
                Text(
                    text = stat.value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = stat.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RecentListening(
    items: List<LastFmRecentTrack>,
    onTrackClick: (LastFmRecentTrack) -> Unit,
) {
    val onSeeAll = LocalProfileSeeAll.current
    ProfileSection(title = "Recent listening") {
        if (items.isNotEmpty()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = { onSeeAll("Recent listening") }) { Text("See all") }
            }
        }
        if (items.isEmpty()) {
            EmptySectionText("No recent Last.fm songs.")
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(
                    items = items,
                    key = ::recentTrackStableKey,
                ) { track ->
                    RecentTrackTile(track, onTrackClick)
                }
            }
        }
    }
}

@Composable
private fun RecentTrackTile(
    track: LastFmRecentTrack,
    onClick: (LastFmRecentTrack) -> Unit,
) {
    Surface(
        onClick = { onClick(track) },
        modifier = Modifier.width(264.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = track.artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(17.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                if (track.isNowPlaying) {
                    Text(
                        text = "PLAYING NOW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ProfileSeeMorePage(
    title: String,
    entries: List<RankedProfileEntry>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var reverse by rememberSaveable(title) { mutableStateOf(false) }
    var shuffleSeed by rememberSaveable(title) { mutableStateOf(0) }
    val displayEntries = when {
        shuffleSeed > 0 -> entries.shuffled(kotlin.random.Random(shuffleSeed))
        reverse -> entries.sortedByDescending { it.title.lowercase() }
        else -> entries.sortedBy { it.title.lowercase() }
    }
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = { shuffleSeed += 1 },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text("Random", Modifier.padding(14.dp), fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        onClick = {
                            shuffleSeed = 0
                            reverse = !reverse
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            if (reverse) "Filter: Z–A" else "Filter: A–Z",
                            Modifier.padding(14.dp),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            if (displayEntries.isEmpty()) {
                item { EmptySectionText("Nothing to show yet.") }
            } else {
                itemsIndexed(
                    items = displayEntries,
                    key = { index, entry -> "$index:${entry.title}:${entry.subtitle}" },
                ) { index, entry ->
                    ProfileEntryRow(
                        rank = index + 1,
                        title = entry.title,
                        subtitle = entry.subtitle,
                        artworkUrl = entry.artworkUrl,
                        onClick = entry.onClick,
                    )
                }
            }
        }
    }
}

private fun profileSeeMoreEntries(
    uiState: ProfileScreenUiState,
    mode: ProfileMode,
    title: String,
    onArtistClick: (String) -> Unit,
): List<RankedProfileEntry> = when (title) {
    "Recent listening" -> uiState.profile.recentTracks.map { track ->
        RankedProfileEntry(
            title = track.name,
            subtitle = track.artist,
            artworkUrl = track.artworkUrl,
        )
    }
    "Top artists" -> if (mode == ProfileMode.LAST_FM) {
        uiState.profile.topArtists.map { it.toEntry(onArtistClick) }
    } else {
        uiState.topArtists.map {
            RankedProfileEntry(
                title = it.name,
                subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
                artworkUrl = null,
                onClick = { onArtistClick(it.name) },
            )
        }
    }
    "Top songs" -> if (mode == ProfileMode.LAST_FM) {
        uiState.profile.topTracks.map(LastFmTrackPlayCount::toEntry)
    } else {
        uiState.topTracks.map {
            RankedProfileEntry(
                title = it.title,
                subtitle = "${formatProfileCount(it.playCount.toLong())} plays",
                artworkUrl = null,
            )
        }
    }
    "Top albums" -> uiState.profile.topAlbums.map(LastFmAlbumPlayCount::toEntry)
    else -> emptyList()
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
    modifier: Modifier = Modifier,
) {
    val onSeeAll = LocalProfileSeeAll.current
    ProfileSection(title = title, modifier = modifier) {
        if (entries.isNotEmpty()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = { onSeeAll(title) }) { Text("See all") }
            }
        }
        if (entries.isEmpty()) {
            EmptySectionText(emptyMessage)
        } else if (title == "Top artists") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                entries.take(4).chunked(2).forEachIndexed { rowIndex, rowEntries ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowEntries.forEachIndexed { columnIndex, entry ->
                            ArtistCloudTile(
                                entry = entry,
                                shapeIndex = rowIndex * 2 + columnIndex,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowEntries.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            entries.forEachIndexed { index, entry ->
                ProfileEntryRow(
                    rank = index + 1,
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
private fun ArtistCloudTile(
    entry: RankedProfileEntry,
    shapeIndex: Int,
    modifier: Modifier = Modifier,
) {
    val shape = when (shapeIndex.mod(4)) {
        0 -> RoundedCornerShape(30.dp, 18.dp, 28.dp, 14.dp)
        1 -> RoundedCornerShape(16.dp, 32.dp, 14.dp, 26.dp)
        2 -> RoundedCornerShape(28.dp, 12.dp, 30.dp, 18.dp)
        else -> RoundedCornerShape(14.dp, 26.dp, 18.dp, 32.dp)
    }
    Surface(
        onClick = entry.onClick ?: {},
        modifier = modifier.height(96.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                entry.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold,
            )
            Text(
                entry.subtitle.replace(" plays", " scrobbles"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ProfileSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        content()
    }
}

@Composable
private fun ProfileEntryRow(
    rank: Int,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onClick: (() -> Unit)? = null,
) {
    val highlighted = rank == 1
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null, onClick = onClick ?: {}),
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(32.dp),
                shape = CircleShape,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(rank.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
            ArtworkImage(
                model = artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(50.dp),
                shape = RoundedCornerShape(14.dp),
                fallbackIcon = {
                    Text(
                        text = title.firstOrNull()?.uppercase() ?: "•",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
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
            if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptySectionText(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp),
        )
    }
}

@Composable
private fun ConnectionCard(onConnectLastFm: () -> Unit) {
    Surface(
        onClick = onConnectLastFm,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Cloud, contentDescription = null)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Bring in Last.fm",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Add scrobbles and account history to your profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.76f),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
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

private fun formatProfileCount(value: Long): String = formatLocalizedInteger(value)

private fun formatListeningDuration(milliseconds: Long): String {
    val minutes = (milliseconds / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60L
    return if (hours > 0) "${hours}h ${minutes % 60}m" else "${minutes}m"
}
