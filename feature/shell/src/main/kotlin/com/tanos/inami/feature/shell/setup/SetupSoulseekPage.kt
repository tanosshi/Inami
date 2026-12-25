package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders

/** Soulseek on its own page for people who came for it; everyone else finds its card among the other sources. */
@Composable
internal fun SetupSoulseekPage(modifier: Modifier = Modifier) {
    val soulseek = LocalProviders.current.uis.firstOrNull { it.providerId == ProviderIds.SOULSEEK } ?: return
    SetupPageLayout(
        page = SetupPage.SOULSEEK,
        title = stringResource(R.string.setup_join_soulseek),
        subtitle = stringResource(R.string.setup_people_here_share_their_own_collections),
        modifier = modifier,
    ) {
        soulseek.SetupCard(index = 0, count = 1)
        SetupNote(
            icon = Icons.Rounded.Info,
            text = stringResource(R.string.setup_inami_hosts_no_music_youre_responsible),
        )
    }
}
