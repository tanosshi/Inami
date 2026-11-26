package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.shell.uipresets.VendorPlayerTheme
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.ClassicPlayerControls
import com.tanos.inami.model.ClassicPlayerStyle
import com.tanos.inami.model.ClassicTrackButton
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset
import com.tanos.inami.designsystem.LocalHapticController

/** Visibility switches each vendor sheet honours; they share storage with the Inami player's actions. */
internal enum class VendorPlayerToggle(val title: String, val icon: ImageVector) {
    LIKE("Like", Icons.Filled.FavoriteBorder),
    SHUFFLE("Shuffle", Icons.Filled.Shuffle),
    REPEAT("Repeat", Icons.Filled.Repeat),
    LYRICS("Lyrics", Icons.Filled.Lyrics),
    QUEUE("Up next", Icons.AutoMirrored.Filled.QueueMusic),
    SHARE("Share", Icons.Filled.Share),
    DOWNLOAD("Download", Icons.Filled.Download),
    COMMENTS("Comments", Icons.AutoMirrored.Filled.Comment),
}

internal fun UiPreset.vendorToggles(): List<VendorPlayerToggle> = when (this) {
    UiPreset.CLASSIC -> listOf(
        VendorPlayerToggle.LIKE,
        VendorPlayerToggle.SHUFFLE,
        VendorPlayerToggle.REPEAT,
        VendorPlayerToggle.LYRICS,
        VendorPlayerToggle.QUEUE,
        VendorPlayerToggle.COMMENTS,
        VendorPlayerToggle.SHARE,
        VendorPlayerToggle.DOWNLOAD,
    )
    UiPreset.DISCOD -> listOf(
        VendorPlayerToggle.LIKE,
        VendorPlayerToggle.SHUFFLE,
        VendorPlayerToggle.REPEAT,
        VendorPlayerToggle.LYRICS,
        VendorPlayerToggle.QUEUE,
    )
    UiPreset.DEFAULT -> emptyList()
}

internal fun AppSettings.isShown(toggle: VendorPlayerToggle): Boolean = when (toggle) {
    VendorPlayerToggle.LIKE -> playerShowLike
    VendorPlayerToggle.SHUFFLE -> playerShowShuffle
    VendorPlayerToggle.REPEAT -> playerShowRepeat
    VendorPlayerToggle.LYRICS -> playerShowLyrics
    VendorPlayerToggle.QUEUE -> playerTopShowQueue
    VendorPlayerToggle.SHARE -> playerShowShare
    VendorPlayerToggle.DOWNLOAD -> playerShowDownload
    VendorPlayerToggle.COMMENTS -> playerCommentButtonEnabled
}

private fun UiPreset.displayName(): String = when (this) {
    UiPreset.CLASSIC -> "Classic"
    UiPreset.DISCOD -> "Minimalist"
    UiPreset.DEFAULT -> "Inami"
}

private fun UiPreset.hasAnimationSpeed(): Boolean = this == UiPreset.CLASSIC

@Composable
internal fun ColumnScope.VendorLookControls(
    settings: AppSettings,
    onOpenProgressStyles: () -> Unit,
    onToggle: (VendorPlayerToggle, Boolean) -> Unit,
    onAnimationSpeedChange: (AnimationSpeed) -> Unit,
    onShrinkCoverChange: (Boolean) -> Unit,
    onDragHandleChange: (Boolean) -> Unit,
    onClassicStyleChange: (ClassicPlayerStyle) -> Unit,
) {
    val haptic = LocalHapticController.current
    val vendor = settings.uiPreset
    Text(
        "${vendor.displayName()} uses its own layout. Your style returns with an Inami preset.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    if (vendor == UiPreset.CLASSIC) {
        ClassicStyleControls(settings, onClassicStyleChange)
    }
    LookGroup {
        vendor.vendorToggles().forEach { toggle ->
            LookSwitch(toggle.title, null, settings.isShown(toggle)) { onToggle(toggle, it) }
        }
        LookSwitch("Drag handle", DragHandleHint, settings.playerShowDragHandle, onDragHandleChange)
    }
    LookGroup {
        LookItem(interaction = Modifier.clickable(onClick = { haptic.quickClick(); onOpenProgressStyles() })) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Progress bar", style = MaterialTheme.typography.titleSmall)
                    Text(
                        settings.progressBarStyle.displayName(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(onClick = { haptic.quickClick(); onOpenProgressStyles() }, shapes = ButtonDefaults.shapes()) {
                    Text("Browse")
                    Spacer(Modifier.size(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (vendor.hasAnimationSpeed()) {
            LookChoice(
                title = "Animation speed",
                options = AnimationSpeed.entries,
                selected = settings.vendorAnimationSpeed,
                label = {
                    when (it) {
                        AnimationSpeed.NONE -> "Off"
                        AnimationSpeed.FAST -> "Fast"
                        AnimationSpeed.SLOW -> "Slow"
                    }
                },
                onSelect = onAnimationSpeedChange,
                supporting = "How song changes cross-fade in this player",
            )
        }
        if (vendor == UiPreset.DISCOD) {
            LookSwitch(
                "Shrink cover while paused",
                "Smaller artwork while paused",
                settings.discodShrinkCoverOnPause,
                onShrinkCoverChange,
            )
        }
    }
}

@Composable
private fun ClassicStyleControls(settings: AppSettings, onChange: (ClassicPlayerStyle) -> Unit) {
    val classic = settings.classicPlayerStyle
    LookGroup {
        LookChoice(
            title = "Colours",
            options = ClassicPlayerColors.entries,
            selected = classic.colors,
            label = ClassicPlayerColors::label,
            onSelect = { onChange(classic.copy(colors = it)) },
            supporting = "Album blurs the cover behind the player and tints the play button; Neutral stays grey",
        )
        LookChoice(
            title = "Controls",
            options = ClassicPlayerControls.entries,
            selected = classic.controls,
            label = ClassicPlayerControls::label,
            onSelect = { onChange(classic.copy(controls = it)) },
            supporting = "Grouped pairs shuffle and repeat with skip; Separate shows only skip buttons",
        )
        LookChoice(
            title = "Button by the title",
            options = ClassicTrackButton.entries,
            selected = classic.trackButton,
            label = ClassicTrackButton::label,
            onSelect = { onChange(classic.copy(trackButton = it)) },
        )
        LookSwitch(
            title = "Wave while paused",
            supporting = if (settings.progressBarStyle == ProgressBarStyle.WAVY) {
                "The progress wave stays when paused instead of going flat"
            } else {
                "Needs the Wavy progress bar"
            },
            checked = classic.waveWhilePaused,
            enabled = settings.progressBarStyle == ProgressBarStyle.WAVY,
            onCheckedChange = { onChange(classic.copy(waveWhilePaused = it)) },
        )
    }
}

@Composable
internal fun VendorPlayerPreview(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    modifier: Modifier = Modifier,
) {
    val vendor = settings.uiPreset
    VendorPlayerTheme(settings) {
        Surface(
            modifier = modifier.semantics { contentDescription = "${vendor.displayName()} player preview" },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
                    Text(
                        "Now playing",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Filled.MoreVert, contentDescription = null)
                }
                Spacer(Modifier.height(20.dp))
                val coverShape = RoundedCornerShape(
                    when (vendor) {
                        UiPreset.DISCOD -> 24.dp
                        UiPreset.CLASSIC -> 20.dp
                        else -> 8.dp
                    },
                )
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    shape = coverShape,
                )
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(songTitle, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            songArtist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalContentColor.current.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (vendor == UiPreset.CLASSIC) {
                        ClassicPreviewTrackButton(settings.classicPlayerStyle.trackButton)
                    } else {
                        PreviewAction(settings.playerShowLike, Icons.Filled.FavoriteBorder)
                    }
                }
                Spacer(Modifier.height(16.dp))
                VendorProgress(vendor)
                Spacer(Modifier.height(12.dp))
                if (vendor == UiPreset.CLASSIC) {
                    ClassicPreviewTransport(settings)
                } else Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PreviewAction(settings.playerShowShuffle, Icons.Filled.Shuffle)
                    Icon(Icons.Filled.SkipPrevious, contentDescription = null, modifier = Modifier.size(32.dp))
                    VendorPlayButton(vendor)
                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(32.dp))
                    PreviewAction(settings.playerShowRepeat && VendorPlayerToggle.REPEAT in vendor.vendorToggles(), Icons.Filled.Repeat)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                    BottomExtras.filter { it in vendor.vendorToggles() }.forEach { toggle ->
                        PreviewAction(settings.isShown(toggle), toggle.icon, size = 20.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicPreviewTrackButton(button: ClassicTrackButton) {
    val ink = LocalContentColor.current
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(ink.copy(alpha = 0.1f)),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(button, label = "classicPreviewButton") { current ->
            Icon(
                if (current == ClassicTrackButton.LIKE) Icons.Filled.FavoriteBorder else Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ClassicPreviewTransport(settings: AppSettings) {
    val style = settings.classicPlayerStyle
    val ink = LocalContentColor.current
    val (container, content) = when (style.colors) {
        ClassicPlayerColors.ALBUM -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ClassicPlayerColors.NEUTRAL -> ink to MaterialTheme.colorScheme.background
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val side = Modifier.height(40.dp).clip(CircleShape).background(ink.copy(alpha = 0.1f))
        Crossfade(style.controls, label = "classicPreviewControls") { controls ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (controls == ClassicPlayerControls.GROUPED) {
                    Row(side.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        PreviewAction(settings.playerShowShuffle, Icons.Filled.Shuffle, size = 18.dp)
                        Icon(Icons.Filled.SkipPrevious, null, Modifier.padding(horizontal = 8.dp).size(18.dp))
                    }
                } else {
                    Box(side.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.SkipPrevious, null, Modifier.size(20.dp))
                    }
                }
                Box(Modifier.size(56.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Pause, null, tint = content, modifier = Modifier.size(28.dp))
                }
                if (controls == ClassicPlayerControls.GROUPED) {
                    Row(side.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SkipNext, null, Modifier.padding(horizontal = 8.dp).size(18.dp))
                        PreviewAction(settings.playerShowRepeat, Icons.Filled.Repeat, size = 18.dp)
                    }
                } else {
                    Box(side.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.SkipNext, null, Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

private val BottomExtras = listOf(
    VendorPlayerToggle.LYRICS,
    VendorPlayerToggle.QUEUE,
    VendorPlayerToggle.COMMENTS,
    VendorPlayerToggle.SHARE,
    VendorPlayerToggle.DOWNLOAD,
)

@Composable
private fun PreviewAction(visible: Boolean, icon: ImageVector, size: Dp = 24.dp) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial()),
    ) {
        Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(size))
        }
    }
}

@Composable
private fun VendorProgress(vendor: UiPreset) {
    val ink = LocalContentColor.current
    val active = if (vendor == UiPreset.CLASSIC) MaterialTheme.colorScheme.primary else ink
    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.24f))) {
        Box(Modifier.fillMaxWidth(0.38f).height(4.dp).clip(CircleShape).background(active))
    }
}

@Composable
private fun VendorPlayButton(vendor: UiPreset) {
    if (vendor == UiPreset.DISCOD) {
        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(48.dp))
        return
    }
    val container = LocalContentColor.current
    val content = MaterialTheme.colorScheme.background
    Box(Modifier.size(60.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Pause, contentDescription = null, tint = content, modifier = Modifier.size(32.dp))
    }
}

@Composable
internal fun VendorPresetThumbnail(vendor: UiPreset, artworkUri: String?, modifier: Modifier = Modifier) {
    val scheme = remember(vendor) { vendor.brandScheme() }
    val ink = scheme.onBackground
    Column(modifier.background(scheme.background).padding(10.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ArtworkImage(
                model = artworkUri,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                shape = RoundedCornerShape(if (vendor == UiPreset.DISCOD) 12.dp else 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.width(52.dp).height(6.dp).clip(CircleShape).background(ink))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.55f)))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(ink.copy(alpha = 0.25f))) {
            val active = if (vendor == UiPreset.CLASSIC) scheme.primary else ink
            Box(Modifier.fillMaxWidth(0.4f).height(3.dp).background(active))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (vendor) {
                UiPreset.DISCOD -> Icon(Icons.Filled.Pause, null, tint = ink, modifier = Modifier.size(26.dp))
                else -> {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(ink), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Pause, null, tint = scheme.background, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private fun UiPreset.brandScheme(): ColorScheme {
    val id = when (this) {
        UiPreset.CLASSIC -> ThemePresetId.CLASSIC
        UiPreset.DISCOD -> ThemePresetId.DISCOD
        UiPreset.DEFAULT -> null
    }
    return (id?.let(ThemePresets.builtIns::get) ?: ThemePresets.default).scheme(dark = true)
}
