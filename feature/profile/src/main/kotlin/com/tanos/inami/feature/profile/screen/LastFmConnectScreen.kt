package com.tanos.inami.feature.profile.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel

@Composable
fun LastFmConnectScreen(
    modifier: Modifier = Modifier,
    onConnected: () -> Unit = {},
    viewModel: LastFmConnectViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(authState) {
        val state = authState
        if (state is LastFmAuthState.AwaitingApproval) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(state.request.authorizeUrl))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
        if (state is LastFmAuthState.Connected) onConnected()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        if (profile.isLoggedIn) {
            Text(
                text = "Connected as ${profile.username}",
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedButton(onClick = viewModel::signOut, modifier = Modifier.fillMaxWidth()) {
                Text("Sign out of Last.fm")
            }
            return@Column
        }

        Text(
            text = "Connect Last.fm",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "Scrobble your local plays and pull your stats. Your data stays private to this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        when (val state = authState) {
            LastFmAuthState.Idle -> {
                Button(onClick = viewModel::requestAuth, modifier = Modifier.fillMaxWidth()) {
                    Text("Connect")
                }
            }

            LastFmAuthState.Requesting, LastFmAuthState.Completing -> {
                CircularProgressIndicator()
            }

            is LastFmAuthState.AwaitingApproval -> {
                Text(
                    text = "Approve access in your browser, then return here.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = viewModel::completeAuth, modifier = Modifier.fillMaxWidth()) {
                    Text("I've approved access")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(state.request.authorizeUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Reopen authorize page")
                }
            }

            LastFmAuthState.Connected -> {
                Text(
                    text = "Connected!",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            is LastFmAuthState.Error -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = viewModel::requestAuth, modifier = Modifier.fillMaxWidth()) {
                    Text("Try again")
                }
            }
        }
    }
}
