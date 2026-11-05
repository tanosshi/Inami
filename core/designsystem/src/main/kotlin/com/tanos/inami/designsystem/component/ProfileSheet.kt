package com.tanos.inami.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.designsystem.LocalHapticController

const val PLACEHOLDER_AVATAR: String = ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    state: ProfileUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    onConfigure: () -> Unit = {},
    onOpenLastFm: () -> Unit = {},
    onSignIn: () -> Unit = {},
    additionalContent: @Composable ColumnScope.() -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        ProfileSheetContent(
            state = state,
            onConfigure = onConfigure,
            onOpenLastFm = onOpenLastFm,
            onSignIn = onSignIn,
            additionalContent = additionalContent,
        )
    }
}

@Composable
fun ProfileSheetContent(
    state: ProfileUiState,
    modifier: Modifier = Modifier,
    onConfigure: () -> Unit = {},
    onSignIn: () -> Unit = {},
    onOpenLastFm: () -> Unit = {},
    additionalContent: @Composable ColumnScope.() -> Unit = {},
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ArtworkImage(
            model = state.avatarUrl?.takeUnless { it.isEmpty() },
            contentDescription = "Avatar",
            modifier = Modifier
                .size(220.dp)
                .clickable(
                    enabled = state.isLoggedIn && state.username.isNotBlank(),
                    onClick = { haptic.quickClick(); onOpenLastFm() },
                ),
            shape = RoundedCornerShape(24.dp),
            fallbackIcon = {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = "Default profile avatar",
                    modifier = Modifier.size(72.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )

        if (state.isLoggedIn) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = state.username,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleLarge,
                )
                if (state.realName.isNotBlank() && !state.realName.equals(state.username, ignoreCase = true)) {
                    Text(
                        text = state.realName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${state.scrobblesToday} today",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatCell(Icons.Filled.PlayArrow, formatCount(state.totalScrobbles))
                StatCell(Icons.Filled.Mic, formatCount(state.artistCount.toLong()))
                StatCell(Icons.Filled.Album, formatCount(state.albumCount.toLong()))
                StatCell(Icons.Filled.MusicNote, formatCount(state.trackCount.toLong()))
            }
        } else {
            Text(
                text = "Not signed in",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Connect your Last.fm account to see your listening stats here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = { haptic.quickClick(); onSignIn() }, shapes = ButtonDefaults.shapes()) { Text("Sign in to Last.fm") }
        }

        additionalContent()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            OutlinedButton(onClick = { haptic.quickClick(); onConfigure() }, shape = RoundedCornerShape(24.dp)) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Configure")
            }
            OutlinedButton(
                onClick = { haptic.quickClick(); onOpenLastFm() },
                enabled = state.isLoggedIn && state.username.isNotBlank(),
                shape = RoundedCornerShape(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Last.fm")
            }
        }

        PoweredByAudioscrobbler(
            url = LastFmLinks.user(state.username) ?: LastFmLinks.HOME,
            contentPadding = PaddingValues(start = 12.dp, end = 22.dp, top = 6.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun StatCell(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun formatCount(value: Long): String =
    value.toString().reversed().chunked(3).joinToString(".").reversed()

@Preview
@Composable
private fun ProfileSheetLoggedInPreview() {
    InamiTheme(preset = ThemePresets.default, darkTheme = false) {
        ProfileSheetContent(
            state = ProfileUiState(
                avatarUrl = null,
                username = "tanos",
                scrobblesToday = 42,
                totalScrobbles = 128_433L,
                artistCount = 1_204,
                albumCount = 3_011,
                trackCount = 9_877,
                isLoggedIn = true,
            ),
        )
    }
}

@Preview
@Composable
private fun ProfileSheetLoggedOutPreview() {
    InamiTheme(preset = ThemePresets.default, darkTheme = true) {
        ProfileSheetContent(state = ProfileUiState(isLoggedIn = false))
    }
}
