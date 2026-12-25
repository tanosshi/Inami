package com.tanos.inami.feature.shell.settings.data

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsRowText
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.network.http.NetworkKind

internal const val OFFLINE_TITLE = "Offline mode"

private val HeroCorner = 32.dp
private val HeroPadding = 12.dp

private data class HeroColors(val container: Color, val content: Color, val shape: Color, val onShape: Color)

/** Which network this is, what Inami does on it, and the switch that stops all of it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DataHero(status: DataStatus, offline: Boolean, onOfflineChange: (Boolean) -> Unit) {
    val motion = InamiMotion.current
    val colors = heroColors(status.mood)
    val container by animateColorAsState(colors.container, motion.effects(), label = "dataHero")
    val content by animateColorAsState(colors.content, motion.effects(), label = "dataHeroText")
    val badge by animateColorAsState(colors.shape, motion.effects(), label = "dataHeroShape")
    Surface(
        shape = cardShapes.extraLargeIncreased,
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(HeroPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MorphingShapeBadge(
                    from = MaterialShapes.Cookie9Sided,
                    to = if (status.mood == DataMood.SAVES) MaterialShapes.Clover4Leaf else MaterialShapes.Square,
                    morphed = status.mood != DataMood.LOADS,
                    rotation = if (status.mood == DataMood.LOADS) 0f else 90f,
                    color = badge,
                    modifier = Modifier.size(96.dp),
                ) {
                    AnimatedContent(
                        targetState = status.icon,
                        transitionSpec = {
                            (fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.7f)) togetherWith
                                fadeOut(motion.fastEffects())
                        },
                        label = "dataHeroIcon",
                    ) { icon -> Icon(icon, contentDescription = null, tint = colors.onShape, modifier = Modifier.size(44.dp)) }
                }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        status.headline(),
                        style = MaterialTheme.typography.headlineLargeEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(status.sentence(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
                }
            }
            OfflineToggle(offline, onOfflineChange)
        }
    }
}

@Composable
private fun OfflineToggle(offline: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val shape = cardShape(HeroCorner - HeroPadding)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(OFFLINE_TITLE, shape, onCard = true))
            .clip(shape)
            .toggleable(value = offline, role = Role.Switch) {
                haptic.toggleSwitch()
                onChange(it)
            },
    ) {
        Row(
            Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AirplanemodeActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            SettingsRowText(
                title = OFFLINE_TITLE,
                subtitle = stringResource(R.string.data_offline_switch),
                modifier = Modifier.weight(1f),
            )
            InamiSwitch(checked = offline, onCheckedChange = null)
        }
    }
}

@Composable
private fun heroColors(mood: DataMood): HeroColors = with(MaterialTheme.colorScheme) {
    when (mood) {
        DataMood.LOADS -> HeroColors(primaryContainer, onPrimaryContainer, primary, onPrimary)
        DataMood.SAVES -> HeroColors(tertiaryContainer, onTertiaryContainer, tertiary, onTertiary)
        DataMood.NO_CONNECTION, DataMood.OFFLINE_MODE -> HeroColors(surfaceContainerHigh, onSurface, inverseSurface, inverseOnSurface)
    }
}

private val DataStatus.icon: ImageVector
    get() = when {
        mood == DataMood.OFFLINE_MODE -> Icons.Rounded.AirplanemodeActive
        mood == DataMood.NO_CONNECTION -> Icons.Rounded.CloudOff
        kind == NetworkKind.WIFI -> Icons.Rounded.Wifi
        kind == NetworkKind.MOBILE -> Icons.Rounded.SignalCellularAlt
        kind == NetworkKind.ETHERNET -> Icons.Rounded.Lan
        else -> Icons.Rounded.Public
    }

@Composable
private fun DataStatus.headline(): String = stringResource(
    when {
        mood == DataMood.OFFLINE_MODE -> R.string.data_offline
        mood == DataMood.NO_CONNECTION -> R.string.data_no_connection
        kind == NetworkKind.WIFI -> R.string.data_wifi
        kind == NetworkKind.MOBILE -> R.string.data_mobile
        kind == NetworkKind.ETHERNET -> R.string.data_ethernet
        else -> R.string.data_online
    },
)

@Composable
private fun DataStatus.sentence(): String = when (mood) {
    DataMood.OFFLINE_MODE -> stringResource(R.string.data_offline_now)
    DataMood.NO_CONNECTION -> stringResource(R.string.data_no_connection_now)
    DataMood.SAVES -> stringResource(R.string.data_saving_now, listed(held.map { it.shortName() }).replaceFirstChar(Char::uppercase))
    DataMood.LOADS -> stringResource(
        when {
            !metered -> R.string.data_loads_all
            kind == NetworkKind.MOBILE -> R.string.data_loads_all_on_mobile
            else -> R.string.data_loads_all_metered
        },
    )
}

@Composable
private fun listed(names: List<String>): String =
    if (names.size < 2) names.joinToString() else stringResource(R.string.data_list_end, names.dropLast(1).joinToString(), names.last())

@Composable
private fun SaverTopic.shortName(): String = stringResource(
    when (this) {
        SaverTopic.COVERS -> R.string.data_short_covers
        SaverTopic.STREAMS -> R.string.data_short_streams
        SaverTopic.PRELOADING -> R.string.data_short_preloading
        SaverTopic.COMMENTS -> R.string.data_short_comments
        SaverTopic.LOOKUPS -> R.string.data_short_lookups
        SaverTopic.SYNC -> R.string.data_short_sync
        SaverTopic.UPDATES -> R.string.data_short_updates
    },
)
