package com.tanos.inami.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SharedScaffoldCheckpoint(
    visible: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = if (visible) {
            modifier.padding(24.dp)
        } else {
            modifier.size(0.dp)
        },
    ) {
        if (visible) {
            Text(
                text = "Inami shared UI is running",
                style = MaterialTheme.typography.headlineSmall,
            )
        }
    }
}
