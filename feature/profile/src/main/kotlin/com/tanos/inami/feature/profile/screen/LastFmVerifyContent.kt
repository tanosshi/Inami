package com.tanos.inami.feature.profile.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.profile.viewmodel.LastFmAuthState
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmVerifyContent(
    state: LastFmAuthState.Verification,
    onConfirm: () -> Unit,
    onNotMe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val profile = state.data.profile
    val shownError = rememberLastShown(state.errorMessage)
    RevealColumn(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = 20.dp,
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
        // Zero stands for "Last.fm didn't say" here as well, and says nothing that helps recognise the account.
        if (profile.totalScrobbles > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                CountPill(profile.totalScrobbles, "scrobbles")
                CountPill(profile.artistCount.toLong(), "artists")
            }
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
                            shape = InamiArtworkShapes.tile,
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
            InlineNotice(text = shownError.orEmpty(), error = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ProminentButton(
                text = if (state.isConfirming) "Connecting…" else "This is me!",
                icon = Icons.Rounded.Check,
                loading = state.isConfirming,
                onClick = onConfirm,
            )
            TextButton(
                onClick = { haptic.quickClick(); onNotMe() },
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

@Composable
private fun CountPill(value: Long, label: String) {
    Surface(shape = badgeShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
        shape = cardShapes.large,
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
    val haptic = LocalHapticController.current
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = { haptic.quickClick(); onClick() },
        enabled = !loading,
        modifier = modifier.fillMaxWidth().height(height),
        shapes = buttonShapesFor(height),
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
                shape = badgeShape,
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

private val Grouping: NumberFormat = NumberFormat.getIntegerInstance()

internal fun grouped(value: Long): String = Grouping.format(value)

private const val VERIFY_PREVIEW_COUNT = 4
