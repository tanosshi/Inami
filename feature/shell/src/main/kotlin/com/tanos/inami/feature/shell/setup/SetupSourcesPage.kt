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
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.R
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
        installed.filter { it.hasSetupCard && !(soulseekHasOwnPage && it.providerId == ProviderIds.SOULSEEK) }
    }

    SetupPageLayout(
        page = SetupPage.SOURCES,
        title = stringResource(R.string.setup_find_music_beyond_your_library),
        subtitle = stringResource(R.string.setup_turn_on_where_inami_may_look_one),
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
                text = stringResource(R.string.setup_inami_hosts_no_music_youre_responsible_2),
            )
        }
    }
}
