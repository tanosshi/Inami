package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart

/**
 * The credit Last.fm's API terms require next to Last.fm data, linking back to Last.fm. [url] can point at the page
 * the surrounding data came from, such as the user's profile.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PoweredByAudioscrobbler(
    modifier: Modifier = Modifier,
    url: String = LastFmLinks.HOME,
    contentPadding: PaddingValues = PaddingValues(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = {
            haptic.quickClick()
            runCatching { uriHandler.openUri(url) }
        },
        shape = partShape(CornerPart.BUTTON),
        color = colors.surfaceContainerHigh,
        modifier = modifier.semantics { role = Role.Button },
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier.size(32.dp).background(colors.primary, badgeShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
            }
            Column {
                Text("Powered by AudioScrobbler", style = MaterialTheme.typography.labelLargeEmphasized)
                Text(
                    "Listening data from Last.fm",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Opens Last.fm",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
