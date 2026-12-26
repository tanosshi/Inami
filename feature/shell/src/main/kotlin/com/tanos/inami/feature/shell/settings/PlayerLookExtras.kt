@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.designsystem.health.thumbIcon
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.UiPreset
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private data class ExtraRow(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val on: Boolean,
    val group: String,
    val feature: FeatureId? = null,
    val startsAmbience: Boolean = false,
    val flip: (PlayerLookSnapshot) -> PlayerLookSnapshot,
)

@Composable
internal fun ExtrasTopic(
    look: PlayerLookSnapshot,
    compact: Boolean,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onOpenAdvanced: () -> Unit,
    ambience: AmbienceViewModel = hiltViewModel(),
) {
    val ambienceInPlayer by ambience.inPlayer.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val hasComments = LocalProviders.current.supports(ProviderCapability.COMMENTS)
    val rows = remember(look, hasComments, ambienceInPlayer) { extraRows(look, ambienceInPlayer).filter { hasComments || it.feature != FeatureId.COMMENTS } }
    val groups = remember(rows) { rows.groupBy { it.group }.toList() }
    val rowHeight = if (compact) 52.dp else 60.dp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(TileGroupGap),
    ) {
        groups.forEach { (group, options) ->
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                Text(
                    group,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                options.forEachIndexed { index, row ->
                    SegmentedListItem(
                        checked = row.on,
                        onCheckedChange = {
                            haptic.toggleSwitch()
                            health.toggle(row.feature, !row.on) {
                                if (row.startsAmbience && !row.on) ambience.setInPlayer(true)
                                onEdit(row.flip)
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = options.size),
                        modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
                        leadingContent = { Icon(row.icon, contentDescription = null) },
                        supportingContent = {
                            Text(
                                row.description,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = row.on,
                                onCheckedChange = null,
                                thumbContent = if (row.on) {
                                    {
                                        Icon(
                                            row.feature?.let { rememberFeatureStatus(it).value }.thumbIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    }
                    if (row.feature != null && row.on) {
                        FeatureLine(
                            row.feature,
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, cardShapes.extraSmall),
                        )
                    }
                }
            }
        }
        AdvancedHint(onOpenAdvanced)
    }
}

private fun extraRows(look: PlayerLookSnapshot, ambienceInPlayer: Boolean): List<ExtraRow> {
    val inPlayer = "In the player"
    val comments = ExtraRow(
        "Comments",
        "A button beside the track",
        Icons.AutoMirrored.Rounded.Comment,
        look.playerCommentButtonEnabled,
        inPlayer,
        FeatureId.COMMENTS,
    ) { snapshot ->
        val turningOn = !snapshot.playerCommentButtonEnabled
        snapshot.copy(
            playerCommentButtonEnabled = turningOn,
            playerCommentsPosition = if (turningOn && snapshot.playerCommentsPosition == PlayerActionPosition.HIDDEN) {
                PlayerActionPosition.TRACK_INFO
            } else {
                snapshot.playerCommentsPosition
            },
        )
    }
    val like = ExtraRow(
        "Like",
        "The heart by the title",
        Icons.Rounded.FavoriteBorder,
        look.playerShowLike,
        inPlayer,
    ) { it.copy(playerShowLike = !it.playerShowLike) }
    if (look.uiPreset != UiPreset.DEFAULT) {
        val edges = "At the edges"
        return buildList {
            add(comments.copy(flip = { it.copy(playerCommentButtonEnabled = !it.playerCommentButtonEnabled) }))
            add(like)
            add(
                ExtraRow("Shuffle", "Shuffle in the transport", Icons.Rounded.Shuffle, look.playerShowShuffle,
                    inPlayer) { it.copy(playerShowShuffle = !it.playerShowShuffle) },
            )
            add(
                ExtraRow("Repeat", "Repeat in the transport", Icons.Rounded.Repeat, look.playerShowRepeat,
                    edges) { it.copy(playerShowRepeat = !it.playerShowRepeat) },
            )
            if (look.uiPreset == UiPreset.CLASSIC) {
                add(
                    ExtraRow("Share", "Share in the bottom row", Icons.Rounded.Share, look.playerShowShare,
                        edges) { it.copy(playerShowShare = !it.playerShowShare) },
                )
            } else {
                add(
                    ExtraRow("Lyrics", "The lyrics button", Icons.Rounded.Lyrics, look.playerShowLyrics,
                        edges) { it.copy(playerShowLyrics = !it.playerShowLyrics) },
                )
            }
        }
    }
    val lyricsFirst = look.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF || look.playerAlwaysShowLyrics
    val around = "Around the player"
    val ambienceShown = ambienceInPlayer && look.playerAmbiencePosition != PlayerActionPosition.HIDDEN
    return buildList {
        add(comments)
        if (lyricsFirst) {
            add(like.copy(description = "The heart in the top bar"))
        } else if (look.playerStyle.expressive.layout != ExpressiveLayout.LOUD_LYRICS) {
            add(
                ExtraRow("Lyric line", "The singing line under the title", Icons.Rounded.Lyrics,
                    look.playerShowOneLineLyric, inPlayer) {
                    it.copy(playerShowOneLineLyric = !it.playerShowOneLineLyric)
                },
            )
        }
        if (!lyricsFirst && look.coverCanTurn) {
            add(
                ExtraRow("Rotate the cover", "Turns like a record while playing", Icons.Rounded.Album,
                    look.playerStyle.coverSpin.enabled, inPlayer) {
                    it.withCoverSpin { spin -> spin.copy(enabled = !spin.enabled) }
                },
            )
        }
        add(
            ExtraRow("Volume slider", "A slider under the seek bar", Icons.AutoMirrored.Rounded.VolumeUp,
                look.playerStyle.showVolumeSlider, inPlayer) {
                it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = !it.playerStyle.showVolumeSlider))
            },
        )
        add(
            ExtraRow("Ambient sound", "Rain and noise in the player", Icons.Rounded.Waves,
                ambienceShown, around, startsAmbience = true) {
                it.copy(
                    playerAmbiencePosition = when {
                        ambienceShown -> PlayerActionPosition.HIDDEN
                        it.playerAmbiencePosition == PlayerActionPosition.HIDDEN -> PlayerActionPosition.TOP_BAR
                        else -> it.playerAmbiencePosition
                    },
                )
            },
        )
        add(
            ExtraRow("Output device", "Where the music plays", Icons.Rounded.Speaker,
                look.playerStyle.showOutputDevice, around) {
                it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = !it.playerStyle.showOutputDevice))
            },
        )
    }
}
