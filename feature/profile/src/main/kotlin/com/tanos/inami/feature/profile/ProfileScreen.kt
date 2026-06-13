package com.tanos.inami.feature.profile

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.StatItem
import com.tanos.inami.feature.profile.component.ArtistFanBoard
import com.tanos.inami.feature.profile.component.EnergyScoreGauge
import com.tanos.inami.feature.profile.component.TagCloud
import com.tanos.inami.feature.profile.viewmodel.FanBoardUiState
import com.tanos.inami.feature.profile.viewmodel.FanBoardViewModel
import com.tanos.inami.feature.profile.viewmodel.ProfileScreenUiState
import com.tanos.inami.feature.profile.viewmodel.ProfileViewModel
import com.tanos.inami.model.ProfileUiState

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    onOpenGenreRecs: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    profileViewModel: ProfileViewModel = hiltViewModel(),
    fanBoardViewModel: FanBoardViewModel = hiltViewModel(),
) {
    val uiState by profileViewModel.uiState.collectAsStateWithLifecycle()
    val fanBoardState by fanBoardViewModel.uiState.collectAsStateWithLifecycle()

    ProfileContent(
        uiState = uiState,
        fanBoardState = fanBoardState,
        onOpenGenreRecs = onOpenGenreRecs,
        onConnectLastFm = onConnectLastFm,
        onTagClick = onTagClick,
        onArtistClick = onArtistClick,
        onUpload = { artist, uri -> fanBoardViewModel.saveUpload(artist, uri) },
        modifier = modifier
    )
}

@Composable
private fun ProfileContent(
    uiState: ProfileScreenUiState,
    fanBoardState: FanBoardUiState,
    onOpenGenreRecs: () -> Unit,
    onConnectLastFm: () -> Unit,
    onTagClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onUpload: (String, Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        ProfileHeader(
            state = uiState.profile,
            onConnectLastFm = onConnectLastFm,
        )

        SectionTitle("Today")
        EnergyScoreGauge(
            energy = uiState.energyScore.energy,
            mainstream = uiState.energyScore.mainstream,
        )

        Button(onClick = onOpenGenreRecs, modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.Icon(Icons.Filled.Explore, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Open your For-You feed")
        }

        SectionTitle("Your genres")
        if (uiState.tagCloud.isEmpty()) {
            Text(
                text = "Play more music to build your tag cloud.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TagCloud(tags = uiState.tagCloud, onTagClick = onTagClick)
        }

        SectionTitle("Artists")
        ArtistFanBoard(
            images = fanBoardState.images,
            onUpload = onUpload,
            onArtistClick = onArtistClick,
            modifier = Modifier.heightIn(max = 520.dp),
        )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatItem(Icons.Filled.PlayArrow, state.totalScrobbles.toString(), contentDescription = "Plays")
                StatItem(Icons.Filled.Mic, state.artistCount.toString(), contentDescription = "Artists")
                StatItem(Icons.Filled.Album, state.albumCount.toString(), contentDescription = "Albums")
                StatItem(Icons.Filled.MusicNote, state.trackCount.toString(), contentDescription = "Tracks")
            }
        } else {
            Text(
                text = "Connect Last.fm to see your stats.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onConnectLastFm, modifier = Modifier.fillMaxWidth()) {
                Text("Sign in to Last.fm")
            }
        }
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
        trackCount = 9877
    )
    InamiTheme {
        ProfileContent(
            uiState = ProfileScreenUiState(profile = sampleProfile),
            fanBoardState = FanBoardUiState(),
            onOpenGenreRecs = {},
            onConnectLastFm = {},
            onTagClick = {},
            onArtistClick = {},
            onUpload = { _, _ -> }
        )
    }
}
