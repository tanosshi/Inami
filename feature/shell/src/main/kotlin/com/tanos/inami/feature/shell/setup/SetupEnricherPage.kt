package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings

private val fillInShapes = listOf(
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Circle,
    MaterialShapes.Pill,
    MaterialShapes.Gem,
)

private enum class SourceList { READY, LOADING, NOTHING }

/** One tap per kind of info. A song sits in the middle of the page and gets each one as it is picked. */
@Composable
internal fun SetupEnricherPage(
    settings: AppSettings,
    fillIns: SetupFillIns,
    lyricsHavePage: Boolean,
    modifier: Modifier = Modifier,
) {
    val ui by fillIns.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { fillIns.load() }
    val shown = remember(ui.offers, lyricsHavePage) { shownFillIns(ui.offers.keys, lyricsHavePage) }
    val list = when {
        ui.offers.isNotEmpty() -> SourceList.READY
        ui.loading -> SourceList.LOADING
        else -> SourceList.NOTHING
    }

    SetupPageLayout(
        page = SetupPage.ENRICHER,
        title = stringResource(R.string.setup_fill_in_whats_missing),
        subtitle = stringResource(R.string.setup_pick_what_inami_may_look_up),
        hero = { compact -> FillInHero(shown.map { it to (it in ui.adding || it.isOn(settings)) }, compact) },
        modifier = modifier,
    ) {
        SetupTileGrid(shown) { fillIn, corners, wide, tileModifier ->
            val adding = fillIn in ui.adding
            val on = adding || fillIn.isOn(settings)
            SetupOptionTile(
                corners = corners,
                wide = wide,
                selected = on,
                multiple = true,
                busy = adding,
                enabled = on || fillIn in ui.offers,
                icon = fillIn.icon,
                title = stringResource(fillIn.title),
                description = when {
                    adding -> stringResource(R.string.setup_adding)
                    fillIn in ui.failed -> stringResource(R.string.setup_couldnt_add_this)
                    else -> ui.offers[fillIn]?.joinToString { it.name } ?: stringResource(fillIn.detail)
                },
                failed = fillIn in ui.failed,
                onClick = { fillIns.toggle(fillIn, !on) },
                modifier = tileModifier,
            )
        }
        AnimatedContent(
            targetState = list,
            transitionSpec = InamiMotion.current.crossfade(),
            label = "setupSourceList",
            modifier = Modifier.padding(top = 10.dp),
        ) { state ->
            when (state) {
                SourceList.LOADING -> StatusRow(
                    text = stringResource(R.string.setup_loading_the_sources),
                    icon = { LoadingIndicator(Modifier.size(32.dp)) },
                )
                SourceList.NOTHING -> NothingRow(onRetry = fillIns::retry)
                SourceList.READY -> SharedRow(ui)
            }
        }
    }
}

/** Lyrics and translations have a page of their own when someone came to sing along. */
internal fun shownFillIns(offered: Set<FillIn>, lyricsHavePage: Boolean): List<FillIn> = FillIn.entries.filter { fillIn ->
    val hasOwnPage = lyricsHavePage && (fillIn == FillIn.LYRICS || fillIn == FillIn.TRANSLATIONS)
    !hasOwnPage && (offered.isEmpty() || fillIn in offered)
}

@Composable
private fun FillInHero(picks: List<Pair<FillIn, Boolean>>, compact: Boolean) {
    val size = if (compact) 84.dp else 124.dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        SetupOrbitHero(
            mainShape = MaterialShapes.Sunny,
            mainSize = size,
            satellites = picks.map { (fillIn, on) -> OrbitSatellite(fillIn.icon, fillInShapes[fillIn.ordinal], filled = on) },
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

/** What a source gets to see, and every server behind the tiles, before anything is picked. */
@Composable
private fun SharedRow(ui: FillInUi) {
    val sources = remember(ui.offers) { ui.offers.values.flatten().distinctBy { it.id } }
    SetupExpandableRow(
        index = 0,
        count = 1,
        icon = Icons.Rounded.Shield,
        title = stringResource(R.string.setup_what_a_source_gets),
        summary = stringResource(R.string.setup_title_artist_and_ip_address),
    ) {
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sources.forEach { source ->
                Column {
                    Text(source.name, style = MaterialTheme.typography.labelLargeEmphasized)
                    Text(
                        source.hosts.joinToString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NothingRow(onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    StatusRow(
        text = stringResource(R.string.setup_couldnt_load_the_sources),
        icon = { SetupIconBadge(Icons.Rounded.CloudOff) },
    ) {
        FilledTonalButton(
            onClick = {
                haptic.quickClick()
                onRetry()
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.shell_try_again)) }
    }
}

@Composable
private fun StatusRow(text: String, icon: @Composable () -> Unit, action: @Composable () -> Unit = {}) {
    SetupSegment(index = 0, count = 1) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            icon()
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            action()
        }
    }
}
