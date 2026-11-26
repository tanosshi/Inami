package com.tanos.inami.feature.player.style

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.AudioQuality
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.DEFAULT_HEADER_SCALE_PERCENT
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.foundation.layout.heightIn
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.Song
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import kotlin.math.roundToInt

@Stable
class SystemVolume(private val audioManager: AudioManager) {
    val max: Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    private val min: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
    } else {
        0
    }
    val fixed: Boolean = audioManager.isVolumeFixed
    var level by mutableStateOf(read())
        private set

    fun refresh() {
        level = read()
    }

    fun set(index: Int) {
        val clamped = index.coerceIn(min, max)
        if (clamped == level) return
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0) }
        level = read()
    }

    private fun read(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
}

@Composable
fun rememberSystemVolume(): SystemVolume {
    val context = LocalContext.current
    val volume = remember(context) { SystemVolume(context.getSystemService(AudioManager::class.java)) }
    DisposableEffect(volume) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = volume.refresh()
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(VolumeChangedAction),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        volume.refresh()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return volume
}

@Composable
fun PlayerVolumeBar(modifier: Modifier = Modifier) {
    val volume = rememberSystemVolume()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: (volume.level / volume.max.toFloat())
    val shown by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (dragFraction != null) motion.fastSpatial() else motion.spatial(),
        label = "volumeFraction",
    )
    val thickness by animateDpAsState(
        targetValue = if (dragFraction != null) 12.dp else 6.dp,
        animationSpec = motion.fastSpatial(),
        label = "volumeThickness",
    )
    val enabled = !volume.fixed
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val currentVolume by rememberUpdatedState(volume)
    var widthPx by remember { mutableFloatStateOf(1f) }
    fun commit(value: Float) {
        val index = (value * currentVolume.max).roundToInt()
        if (index != currentVolume.level && (index == 0 || index == currentVolume.max)) haptic.quickClick()
        currentVolume.set(index)
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VolumeStepIcon(Icons.AutoMirrored.Filled.VolumeDown, "Volume down", enabled) { volume.set(volume.level - 1) }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(32.dp)
                .semantics {
                    contentDescription = "Volume"
                    stateDescription = if (enabled) "${(fraction * 100).roundToInt()}%" else "Fixed by device"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f, volume.max - 1)
                    if (enabled) {
                        setProgress { target ->
                            volume.set((target * volume.max).roundToInt())
                            true
                        }
                    }
                }
                .then(
                    if (!enabled) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    commit((offset.x / size.width).coerceIn(0f, 1f))
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        widthPx = size.width.toFloat()
                                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = { dragFraction = null },
                                    onDragCancel = { dragFraction = null },
                                ) { change, amount ->
                                    change.consume()
                                    val next = ((dragFraction ?: 0f) + amount / widthPx).coerceIn(0f, 1f)
                                    dragFraction = next
                                    commit(next)
                                }
                            }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(thickness)) {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(color = ink.copy(alpha = if (enabled) 0.22f else 0.12f), cornerRadius = radius)
                drawRoundRect(
                    color = if (enabled) ink else muted,
                    topLeft = Offset.Zero,
                    size = Size(size.width * shown.coerceIn(0f, 1f), size.height),
                    cornerRadius = radius,
                )
            }
        }
        VolumeStepIcon(Icons.AutoMirrored.Filled.VolumeUp, "Volume up", enabled) { volume.set(volume.level + 1) }
    }
}

@Composable
private fun VolumeStepIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    PressScaleBox(onClick = onClick, enabled = enabled, label = label, modifier = Modifier.size(32.dp).clip(CircleShape)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The quality tag in whichever look the user picked. [widePill] marks slots sized for the full liquid-glass pill;
 * elsewhere a glass tag stays compact. Non-pill looks are centred within [modifier] by [alignment].
 */
@Composable
internal fun QualityTag(
    quality: AudioQuality?,
    style: PlayerStyle,
    position: QualityBadgePosition,
    modifier: Modifier = Modifier,
    widePill: Boolean = false,
    alignment: Alignment = Alignment.Center,
) {
    val look = style.resolvedQualityBadgeLook(position)
    if (look == QualityBadgeLook.GLASS && widePill) {
        GlassQualityPill(quality, style.qualityBadge, modifier)
        return
    }
    Box(modifier, contentAlignment = alignment) {
        when (look) {
            QualityBadgeLook.TEXT -> AppleQualityLabel(quality, style.qualityBadge)
            QualityBadgeLook.GLASS -> PlayerQualityBadge(quality, style.qualityBadge, glass = true)
            QualityBadgeLook.CHIP, QualityBadgeLook.MATCH_BUTTONS -> PlayerQualityBadge(quality, style.qualityBadge, glass = false)
        }
    }
}

@Composable
private fun PlayerQualityBadge(
    quality: AudioQuality?,
    badgeStyle: QualityBadgeStyle,
    glass: Boolean,
) {
    val label = quality?.label(badgeStyle)
    val motion = InamiMotion.current
    androidx.compose.animation.AnimatedVisibility(
        visible = label != null,
        enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.9f),
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.9f),
    ) {
        val shape = CircleShape
        val chipInk = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = ChipContentAlpha)
        AnimatedContent(
            targetState = label.orEmpty() to (quality?.lossless == true),
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            contentAlignment = Alignment.Center,
            label = "qualityBadge",
        ) { (text, lossless) ->
            Row(
                modifier = Modifier
                    .then(
                        if (glass) {
                            Modifier.glass(shape)
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = ChipFillAlpha), shape)
                        },
                    )
                    .heightIn(min = if (glass) 34.dp else 26.dp)
                    .padding(horizontal = if (glass) 14.dp else 10.dp, vertical = if (glass) 8.dp else 4.dp)
                    .semantics { contentDescription = "Audio quality: $text" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = when {
                        !lossless -> Icons.Filled.Audiotrack
                        badgeStyle == QualityBadgeStyle.DETAILED -> Icons.Filled.HighQuality
                        else -> Icons.Filled.GraphicEq
                    },
                    contentDescription = null,
                    modifier = Modifier.size(if (glass) 18.dp else 14.dp),
                    tint = if (glass) MaterialTheme.colorScheme.onSurface else chipInk,
                )
                Text(
                    text = text,
                    style = if (glass) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (glass) MaterialTheme.colorScheme.onSurface else chipInk,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val ChipFillAlpha = 0.08f
private const val ChipContentAlpha = 0.8f

internal fun AndroidOutputRoute.icon() = when (kind) {
    AndroidOutputKind.SPEAKER, AndroidOutputKind.OTHER -> PlayerGlyphs.AudioOutput
    AndroidOutputKind.BLUETOOTH, AndroidOutputKind.WIRED -> Icons.Filled.Headphones
    AndroidOutputKind.USB -> Icons.Filled.Usb
}

internal fun AndroidOutputRoute.caption(): String =
    if (kind == AndroidOutputKind.SPEAKER) "This phone" else name

internal fun Context.openOutputSwitcher() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }.getOrDefault(false)
    ) {
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val sent = runCatching {
            sendBroadcast(
                Intent(MediaOutputDialogAction)
                    .setPackage(SystemUiPackage)
                    .putExtra(MediaOutputPackageExtra, packageName),
            )
        }.isSuccess
        if (sent) return
    }
    runCatching {
        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
internal fun OutputDeviceCaption(route: AndroidOutputRoute, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = route.caption(),
        modifier = modifier,
        transitionSpec = InamiMotion.current.crossfade(),
        label = "outputCaption",
    ) { caption ->
        Text(
            text = caption,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

fun PlayerStyle.headerSized(base: TextStyle): TextStyle {
    if (headerScalePercent == DEFAULT_HEADER_SCALE_PERCENT) return base
    val scale = headerScalePercent / 100f
    return base.copy(
        fontSize = if (base.fontSize.isSpecified) base.fontSize * scale else base.fontSize,
        lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight,
    )
}

fun PlayerStyle.headerWeightOr(default: FontWeight): FontWeight =
    if (headerWeight in 1..9) FontWeight(headerWeight * 100) else default

/**
 * The header's copy of [song]: the Minimal Quick Filter's light clean-up of its names, so release suffixes and
 * upload labels stay out of the player's top bar.
 */
internal fun headerLabelSong(song: Song?, minimalQuickFilter: Boolean): Song? =
    if (song == null || !minimalQuickFilter) song else song.applyMinimalQuickFilter(true) ?: song

/** [headerLabelSong], computed once per song instead of on every header recomposition. */
@Composable
internal fun rememberHeaderSong(song: Song?, minimalQuickFilter: Boolean): Song? =
    remember(song, minimalQuickFilter) { headerLabelSong(song, minimalQuickFilter) }

@Composable
internal fun PlayerHeaderTitle(
    style: PlayerStyle,
    song: Song?,
    lyricsMode: Boolean = false,
    minimalQuickFilter: Boolean = false,
) {
    val header = style.header
    val labelSong = rememberHeaderSong(song, minimalQuickFilter)
    val source = labelSong?.album?.takeIf(String::isNotBlank) ?: labelSong?.artist.orEmpty()
    val ink = LocalContentColor.current
    when (header) {
        PlayerHeaderStyle.NONE -> Unit
        PlayerHeaderStyle.NOW_PLAYING -> AnimatedContent(
            targetState = lyricsMode,
            transitionSpec = InamiMotion.current.crossfade(),
            label = "headerMode",
        ) { lyrics ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (lyrics) "LYRICS" else "NOW PLAYING",
                    style = style.headerSized(MaterialTheme.typography.labelLarge),
                    fontWeight = style.headerWeightOr(FontWeight.ExtraBold),
                    letterSpacing = 1.8.sp,
                    color = ink,
                )
                val subtitle = if (lyrics && labelSong != null) "${labelSong.title} \u2022 ${labelSong.artist}" else source
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = style.headerSized(MaterialTheme.typography.bodyMedium),
                        color = ink.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        PlayerHeaderStyle.PLAYING_FROM -> Text(
            text = if (source.isEmpty()) "Playing from your library" else "Playing from $source",
            style = style.headerSized(MaterialTheme.typography.labelLarge),
            fontWeight = style.headerWeightOr(FontWeight.Medium),
            color = ink.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        PlayerHeaderStyle.NAME_ONLY -> Text(
            text = if (lyricsMode && labelSong != null) labelSong.title else source.ifEmpty { "Your library" },
            style = style.headerSized(MaterialTheme.typography.titleSmall),
            fontWeight = style.headerWeightOr(FontWeight.SemiBold),
            color = ink.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CompactLyricsHeader(
    song: Song,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.tanos.inami.designsystem.component.ArtworkImage(
            model = song.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            shape = MaterialTheme.shapes.small,
            crossfade = false,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

private const val VolumeChangedAction = "android.media.VOLUME_CHANGED_ACTION"
private const val MediaOutputDialogAction = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
private const val SystemUiPackage = "com.android.systemui"
private const val MediaOutputPackageExtra = "package_name"
