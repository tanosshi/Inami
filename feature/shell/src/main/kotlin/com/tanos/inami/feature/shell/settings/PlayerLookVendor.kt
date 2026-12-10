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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion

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
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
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
                Spacer(Modifier.height(12.dp))
                val coverShape = RoundedCornerShape(
                    when (vendor) {
                        UiPreset.DISCOD -> 24.dp
                        UiPreset.CLASSIC -> 20.dp
                        else -> 8.dp
                    },
                )
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = minOf(maxWidth, maxHeight)
                    ArtworkImage(
                        model = artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(side),
                        shape = coverShape,
                    )
                }
                Spacer(Modifier.height(12.dp))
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
                        Box(Modifier.reportPlayerRegion(PlayerPreviewTarget.LIKE)) {
                            ClassicPreviewTrackButton(settings.classicPlayerStyle.trackButton)
                        }
                    } else {
                        PreviewAction(settings.playerShowLike, Icons.Filled.FavoriteBorder, target = PlayerPreviewTarget.LIKE)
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
                    PreviewAction(settings.playerShowShuffle, Icons.Filled.Shuffle, target = PlayerPreviewTarget.SHUFFLE)
                    Icon(Icons.Filled.SkipPrevious, contentDescription = null, modifier = Modifier.size(32.dp))
                    VendorPlayButton(vendor)
                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(32.dp))
                    PreviewAction(
                        settings.playerShowRepeat && VendorPlayerToggle.REPEAT in vendor.vendorToggles(),
                        Icons.Filled.Repeat,
                        target = PlayerPreviewTarget.REPEAT,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                    BottomExtras.filter { it in vendor.vendorToggles() }.forEach { toggle ->
                        PreviewAction(settings.isShown(toggle), toggle.icon, size = 20.dp, target = toggle.region())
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
private fun PreviewAction(
    visible: Boolean,
    icon: ImageVector,
    size: Dp = 24.dp,
    target: PlayerPreviewTarget? = null,
) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial()),
    ) {
        Box(
            Modifier
                .then(if (target == null) Modifier else Modifier.reportPlayerRegion(target))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(size))
        }
    }
}

private fun VendorPlayerToggle.region(): PlayerPreviewTarget = when (this) {
    VendorPlayerToggle.LYRICS -> PlayerPreviewTarget.VENDOR_LYRICS
    VendorPlayerToggle.QUEUE -> PlayerPreviewTarget.QUEUE
    VendorPlayerToggle.COMMENTS -> PlayerPreviewTarget.COMMENT
    VendorPlayerToggle.SHARE -> PlayerPreviewTarget.SHARE
    VendorPlayerToggle.LIKE -> PlayerPreviewTarget.LIKE
    VendorPlayerToggle.SHUFFLE -> PlayerPreviewTarget.SHUFFLE
    VendorPlayerToggle.REPEAT -> PlayerPreviewTarget.REPEAT
    VendorPlayerToggle.DOWNLOAD -> PlayerPreviewTarget.ACTIONS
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

private fun UiPreset.brandScheme(): ColorScheme {
    val id = when (this) {
        UiPreset.CLASSIC -> ThemePresetId.CLASSIC
        UiPreset.DISCOD -> ThemePresetId.DISCOD
        UiPreset.DEFAULT -> null
    }
    return (id?.let(ThemePresets.builtIns::get) ?: ThemePresets.default).scheme(dark = true)
}
