package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders

/** Soulseek on its own page for people who came for it; everyone else finds its card among the other sources. */
@Composable
internal fun SetupSoulseekPage(modifier: Modifier = Modifier) {
    val soulseek = LocalProviders.current.uis.firstOrNull { it.providerId == ProviderIds.SOULSEEK } ?: return
    SetupPageLayout(
        page = SetupPage.SOULSEEK,
        title = "Join Soulseek",
        subtitle = "People here share their own collections with each other. You need an account, and something to share back.",
        modifier = modifier,
    ) {
        soulseek.SetupCard(index = 0, count = 1)
        SetupNote(
            icon = Icons.Rounded.Info,
            text = "Inami hosts no music. You're responsible for what you download and share being legal where you live.",
        )
    }
}
