package com.tanos.inami.feature.profile.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.profile.viewmodel.AvatarPaletteViewModel
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.ProfileUiState

@Composable
fun LastFmConnectScreen(
    modifier: Modifier = Modifier,
    onConnected: () -> Unit = {},
    onCancelled: () -> Unit = onConnected,
    viewModel: LastFmConnectViewModel = hiltViewModel(),
    paletteViewModel: AvatarPaletteViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val storedProfile by viewModel.profile.collectAsStateWithLifecycle()
    val seedColor by paletteViewModel.seedColor.collectAsStateWithLifecycle()
    val verificationProfile =
        (authState as? LastFmAuthState.Verification)?.data?.profile
    val visibleProfile = verificationProfile ?: storedProfile
    val context = LocalContext.current

    LaunchedEffect(visibleProfile.avatarUrl) {
        paletteViewModel.setAvatarUrl(visibleProfile.avatarUrl)
    }
    LaunchedEffect(authState) {
        val state = authState
        if (state is LastFmAuthState.AwaitingApproval) {
            openAuthorizePage(context, state.request.authorizeUrl)
        }
        if (state is LastFmAuthState.Connected) {
            viewModel.consumeConnected()
            onConnected()
        }
    }

    LastFmConnectContent(
        authState = authState,
        storedProfile = storedProfile,
        seedColor = seedColor,
        onBack = {
            viewModel.cancelConnection()
            onCancelled()
        },
        onSignOut = viewModel::signOut,
        onRequestAuth = viewModel::requestAuth,
        onCompleteAuth = viewModel::completeAuth,
        onConfirmConnection = viewModel::confirmConnection,
        onReopenAuthorize = { url -> openAuthorizePage(context, url) },
        modifier = modifier,
    )
}

@Composable
private fun LastFmConnectContent(
    authState: LastFmAuthState,
    storedProfile: ProfileUiState,
    seedColor: Long?,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onRequestAuth: () -> Unit,
    onCompleteAuth: () -> Unit,
    onConfirmConnection: () -> Unit,
    onReopenAuthorize: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val connected = authState is LastFmAuthState.Connected
    var previouslyConnected by remember { mutableStateOf(connected) }
    LaunchedEffect(connected) {
        if (connected && !previouslyConnected) haptic.successPulse()
        previouslyConnected = connected
    }
    val baseColors = MaterialTheme.colorScheme
    val profileColors = seedColor?.let {
        ThemePresets.schemeFromSeed(it, dark = isSystemInDarkTheme())
    } ?: baseColors

    MaterialTheme(
        colorScheme = profileColors,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 8.dp, top = 4.dp),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .statusBarsPadding()
                        .padding(start = 24.dp, top = 64.dp, end = 24.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (storedProfile.isLoggedIn &&
                        authState !is LastFmAuthState.Verification
                    ) {
                        AccountOverview(profile = storedProfile)
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Logout")
                        }
                        return@Column
                    }

                    when (val state = authState) {
                        LastFmAuthState.Idle ->
                            ConnectPrompt(onConnect = onRequestAuth)

                        LastFmAuthState.Requesting ->
                            LoadingState("Starting secure Last.fm sign-in…")

                        LastFmAuthState.Completing ->
                            LoadingState("Loading your Last.fm profile…")

                        is LastFmAuthState.AwaitingApproval -> {
                            Text(
                                text = "Approve access in your browser, then return here.",
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = onCompleteAuth,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("I've approved access")
                            }
                            OutlinedButton(
                                onClick = {
                                    onReopenAuthorize(state.request.authorizeUrl)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Reopen authorize page")
                            }
                        }

                        is LastFmAuthState.Verification -> {
                            AccountOverview(profile = state.data.profile)
                            state.errorMessage?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Button(
                                onClick = onConfirmConnection,
                                enabled = !state.isConfirming,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                if (state.isConfirming) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("This is me!")
                            }
                            OutlinedButton(
                                onClick = onBack,
                                enabled = !state.isConfirming,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Cancel")
                            }
                        }

                        LastFmAuthState.Connected -> LoadingState("Connected")

                        is LastFmAuthState.Error -> {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = onRequestAuth,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Try again")
                            }
                            OutlinedButton(
                                onClick = onBack,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectPrompt(onConnect: () -> Unit) {
    Text(
        text = "Connect Last.fm",
        style = MaterialTheme.typography.headlineSmall,
    )
    Text(
        text = "Connect your account for profile data and scrobbling. Authorization happens on Last.fm.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Button(
        onClick = onConnect,
        modifier = Modifier.fillMaxWidth(),
        shapes = ButtonDefaults.shapes(),
    ) {
        Text("Connect")
    }
}

@Composable
private fun LoadingState(message: String) {
    LoadingIndicator()
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun AccountOverview(profile: ProfileUiState) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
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
                    modifier = Modifier.size(88.dp),
                    shape = RoundedCornerShape(20.dp),
                    fallbackIcon = {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = "Default profile picture",
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = profile.username,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = profile.realName.ifBlank { "Last.fm listener" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AccountStat(profile.totalScrobbles.toString(), "Scrobbles")
                AccountStat(profile.artistCount.toString(), "Artists")
                AccountStat(profile.trackCount.toString(), "Tracks")
            }
        }

        if (profile.recentTracks.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Text(
                    text = "No recent songs",
                    modifier = Modifier.padding(20.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Recent songs", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        profile.recentTracks.take(4).forEach { track ->
                            RecentTrackCard(track)
                        }
                    }
                }
            }
        }

        val topArtistsWithImages = profile.topArtists
            .filter { !it.artworkUrl.isNullOrBlank() }
            .take(6)

        if (topArtistsWithImages.isNotEmpty()) {
            TopArtistsOfAllTime(artists = topArtistsWithImages)
        }
    }
}

@Composable
private fun TopArtistsOfAllTime(
    artists: List<LastFmArtistPlayCount>,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Top artists of all time",
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                artists.forEach { artist ->
                    ArtworkImage(
                        model = artist.artworkUrl,
                        contentDescription = artist.name,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LastFmConnectScreenPreview() {
    InamiTheme(darkTheme = false) {
        LastFmConnectContent(
            authState = LastFmAuthState.Idle,
            storedProfile = ProfileUiState(isLoggedIn = false),
            seedColor = null,
            onBack = {},
            onSignOut = {},
            onRequestAuth = {},
            onCompleteAuth = {},
            onConfirmConnection = {},
            onReopenAuthorize = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LastFmConnectScreenVerificationPreview() {
    InamiTheme(darkTheme = false) {
        LastFmConnectContent(
            authState = LastFmAuthState.Verification(
                data = com.tanos.inami.model.LastFmVerification(
                    profile = ProfileUiState(
                        username = "tanos",
                        realName = "Tanos",
                        totalScrobbles = 128433,
                        artistCount = 1204,
                        trackCount = 9877,
                        isLoggedIn = true,
                    )
                )
            ),
            storedProfile = ProfileUiState(isLoggedIn = false),
            seedColor = null,
            onBack = {},
            onSignOut = {},
            onRequestAuth = {},
            onCompleteAuth = {},
            onConfirmConnection = {},
            onReopenAuthorize = {},
        )
    }
}

@Composable
private fun RecentTrackCard(track: LastFmRecentTrack) {
    Surface(
        modifier = Modifier.width(112.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            ArtworkImage(
                model = track.artworkUrl,
                contentDescription = track.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp),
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

private fun openAuthorizePage(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
