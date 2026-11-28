package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Kept for the existing navigation key; the screen itself now lives with the Notifications category. */
@Composable
fun NotificationStyleRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    NotificationsSettingsRoute(modifier = modifier, contentPadding = contentPadding)
}
