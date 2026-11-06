package com.tanos.inami.remote.ui

import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.remote.session.RemoteSessionMode
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.sync.RemoteSyncProgress

/**
 * Small target chip for an app bar, player or navigation header (FOCUS §31, §176-177):
 * `Galaxy S24+ ▾`. Tapping opens the device selector. While local it shows [thisDeviceName]
 * when given, so the selector stays reachable, and nothing otherwise. Never a banner or a recolor.
 */
@Composable
fun RemoteTargetLabel(
    session: InamiSession,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    thisDeviceName: String? = null,
) {
    val remote = session as? InamiSession.Remote
    val text = remote?.device?.displayName ?: thisDeviceName ?: return
    val haptic = LocalHapticController.current
    val status = remote?.device?.status?.let { RemoteUiText.status(it) }
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (remote != null) colors.secondaryContainer else colors.surfaceContainerHigh,
        InamiMotion.current.effects(),
        label = "targetChipContainer",
    )
    Surface(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        shape = RoundedCornerShape(50),
        color = container,
        modifier = modifier.semantics {
            contentDescription = listOfNotNull("Playing on $text", status, "Change device").joinToString(", ")
        },
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                when {
                    remote?.mode == RemoteSessionMode.PLAY_HERE -> Icons.Filled.Speaker
                    remote != null -> platformIcon(remote.device.platform)
                    else -> Icons.Filled.PhoneAndroid
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Subtle sync line (FOCUS §132): `Syncing Galaxy S24+… Songs 250 / 1000`, `Updating remote library…`,
 * `Offline · Showing cached library`. Renders nothing for background deltas or an idle session.
 */
@Composable
fun RemoteSyncStatus(
    session: InamiSession,
    progress: RemoteSyncProgress,
    modifier: Modifier = Modifier,
) {
    val text = RemoteUiText.syncStatus(session, progress) ?: return
    val fraction = RemoteUiText.syncFraction(session, progress)
    val offline = session is InamiSession.RemoteOfflineCache
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = if (offline) Icons.Filled.CloudOff else Icons.Filled.Sync,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (fraction != null) {
            LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}
