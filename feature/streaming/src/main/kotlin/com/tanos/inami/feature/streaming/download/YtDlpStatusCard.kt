package com.tanos.inami.feature.streaming.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Card
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun YtDlpStatusCard(
    status: YtDlpStatus,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Streaming engine (yt-dlp)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = status.describe(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (status is YtDlpStatus.Updating) {
                LoadingIndicator(modifier = Modifier.size(24.dp))
            } else {
                TextButton(onClick = onUpdate, shapes = ButtonDefaults.shapes()) { Text("Update") }
            }
        }
    }
}

private fun YtDlpStatus.describe(): String = when (this) {
    YtDlpStatus.Unknown -> "Initializing on first use."
    is YtDlpStatus.Ready -> version?.let { "Ready (v$it)" } ?: "Ready"
    YtDlpStatus.Updating -> "Updating…"
    is YtDlpStatus.Updated -> message
    is YtDlpStatus.Error -> reason
}
