package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.AppSettings
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders

/** Each online provider of this build adds its own card. */
@Composable
internal fun SetupSourcesPage(
    settings: AppSettings,
    soulseekHasOwnPage: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val installed = LocalProviders.current.uis
    val providers = remember(installed, soulseekHasOwnPage) {
        if (soulseekHasOwnPage) installed.filter { it.providerId != ProviderIds.SOULSEEK } else installed
    }

    SetupPageLayout(
        page = SetupPage.SOURCES,
        title = "Find music beyond your library",
        subtitle = "Turn on where Inami may look. One, several or none; change it any time in Settings › Accounts & sources.",
        modifier = modifier,
    ) {
        SetupSegmentedColumn {
            providers.forEachIndexed { index, ui -> ui.SetupCard(index, providers.size) }
        }
        AnimatedVisibility(
            visible = settings.streamingEnabled || settings.soundCloudSearchEnabled || settings.soulseekSearchEnabled,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            SetupNote(
                icon = Icons.Rounded.Info,
                text = "Inami hosts no music. You're responsible for what you search, stream and download being legal where you live.",
            )
        }
    }
}
