package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.player.PlayerLookPreviewHost
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.withPlayerLook
import kotlin.math.min

private val FrameCornerMax = 32.dp
private const val FRAME_CORNER_SHARE = 0.1f
private const val ZoomFill = 1f
private val ZoomCorner = 20.dp

@Composable
internal fun PreviewFrame(
    look: PlayerLookSnapshot,
    settings: AppSettings,
    title: String,
    artist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    playing: Boolean,
    outline: PlayerLookSection?,
    zoom: Boolean,
    onTarget: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
    frameFallback: Boolean = false,
    highlight: PlayerPreviewTarget? = null,
    frameRing: Boolean = false,
    ringToken: Int = 0,
) {
    val frame = playerReferenceSize()
    val frameWidth = frame.width
    val frameHeight = frame.height
    var regions by remember { mutableStateOf<Map<PlayerPreviewTarget, Rect>>(emptyMap()) }
    var frameOrigin by remember { mutableStateOf(Offset.Zero) }
    // scaled report from the zoomed player cannot feed back into the scale itself.
    var frameRect by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val motion = InamiMotion.current
    val frameWpx = with(density) { frameWidth.toPx() }
    val frameHpx = with(density) { frameHeight.toPx() }

    var regionFit by remember { mutableStateOf(0f) }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = min(maxWidth.value / frameWidth.value, maxHeight.value / frameHeight.value)
        val part = outline?.target()?.let { regions[it] }
        val zoomed = zoom && part != null && regionFit > 0f && part.width > 0f && part.height > 0f
        val safeFit = if (regionFit > 0f) regionFit else fit
        val zoomScale = if (zoomed) {
            val contentW = part.width / safeFit
            val contentH = part.height / safeFit
            val scale = min(
                with(density) { maxWidth.toPx() } / contentW,
                with(density) { maxHeight.toPx() } / contentH,
            ) * ZoomFill
            if (safeFit > 0f && scale.isFinite() && scale > 0f) scale else fit
        } else {
            0f
        }
        val shiftX = if (zoomed) {
            zoomScale * (frameWpx / 2f - (part.center.x - frameRect.left) / safeFit)
        } else {
            0f
        }
        val shiftY = if (zoomed) {
            zoomScale * (frameHpx / 2f - (part.center.y - frameRect.top) / safeFit)
        } else {
            0f
        }
        // Smaller frames get smaller corners, or they cut into the buttons at the top and the bottom.
        val frameShape = RoundedCornerShape((minOf(frameWidth, frameHeight) * fit * FRAME_CORNER_SHARE).coerceAtMost(FrameCornerMax))
        Box(
            modifier = if (zoomed) {
                Modifier
                    .fillMaxSize()
                    .clip(cardShape(ZoomCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            } else {
                Modifier
                    .requiredSize(frameWidth * fit, frameHeight * fit)
                    .onGloballyPositioned { coordinates ->
                        frameRect = coordinates.boundsInWindow()
                        regionFit = fit
                    }
                    .clip(frameShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, MaterialTheme.colorScheme.outline, frameShape)
            },
            contentAlignment = Alignment.Center,
        ) {
            if (look.uiPreset == UiPreset.DEFAULT) {
                Box(
                    modifier = Modifier
                        .requiredSize(frameWidth, frameHeight)
                        .graphicsLayer {
                            scaleX = if (zoomed) zoomScale else fit
                            scaleY = scaleX
                            translationX = shiftX
                            translationY = shiftY
                        },
                ) {
                    PlayerLookPreviewHost(
                        look = look,
                        title = title,
                        artist = artist,
                        artworkUri = artworkUri,
                        palette = palette,
                        playing = playing,
                        onTarget = { target -> onTarget(target.toSection()) },
                        availableHeightDp = frameHeight.value,
                        landscape = frame.isLandscape,
                        onRegion = { target, rect ->
                            if (!zoomed && regions[target] != rect) regions = regions + (target to rect)
                        },
                        animationSpeed = settings.animationSpeed,
                        ambienceInPlayer = settings.ambience.showInPlayer,
                        progressBarStateStyles = settings.progressBarStateStyles,
                    )
                }
            } else {
                // The vendor stand-in is laid out at the same reference size as the real player, then scaled,
                // so its text never wraps or truncates inside a small preview.
                Box(
                    modifier = Modifier
                        .requiredSize(frameWidth, frameHeight)
                        .graphicsLayer {
                            scaleX = fit
                            scaleY = fit
                        },
                ) {
                    VendorPlayerPreview(
                        settings = settings.withPlayerLook(look),
                        songTitle = title,
                        songArtist = artist,
                        artworkUri = artworkUri,
                        palette = palette,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        val ringPad = with(density) { 4.dp.toPx() }
        val simpleRing = when {
            frameRing && frameRect.width > 0f -> {
                val room = with(density) { 3.dp.toPx() }
                Rect(
                    frameRect.left + room,
                    frameRect.top + room,
                    frameRect.right - room,
                    frameRect.bottom - room,
                )
            }
            highlight != null -> regions[highlight]?.takeIf { it.width > 0f && it.height > 0f }?.let { r ->
                Rect(
                    left = maxOf(r.left - ringPad, frameRect.left + ringPad),
                    top = maxOf(r.top - ringPad, frameRect.top + ringPad),
                    right = minOf(r.right + ringPad, frameRect.right - ringPad),
                    bottom = minOf(r.bottom + ringPad, frameRect.bottom - ringPad),
                )
            }
            else -> null
        }
        val ringCorner = with(density) { (if (frameRing) 30.dp else 14.dp).toPx() }
        val ringDraw = remember { Animatable(0f) }
        LaunchedEffect(ringToken, simpleRing != null) {
            if (simpleRing != null) {
                ringDraw.snapTo(0f)
                ringDraw.animateTo(1f, motion.spatial())
            } else {
                ringDraw.snapTo(0f)
            }
        }
        if (simpleRing != null) {
            val tint = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coordinates ->
                        frameOrigin = coordinates.boundsInWindow().topLeft
                    },
            ) {
                val grow = (1f - ringDraw.value) * with(density) { 12.dp.toPx() }
                val box = Rect(
                    simpleRing.left - grow,
                    simpleRing.top - grow,
                    simpleRing.right + grow,
                    simpleRing.bottom + grow,
                )
                drawRoundRect(
                    color = tint.copy(alpha = 0.06f * ringDraw.value),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(ringCorner),
                )
                drawRoundRect(
                    color = tint.copy(alpha = ringDraw.value),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(ringCorner),
                    style = Stroke(width = with(density) { 2.5.dp.toPx() }),
                )
            }
        }
        // sits just inside the phone edge instead of being clamped away at it.
        val edgeCover = outline == PlayerLookSection.COVER &&
            look.playerStyle.coverStyle == PlayerCoverStyle.FULL_BLEED &&
            frameRect.width > 0f && frameRect.height > 0f
        val edgeRing = if (edgeCover) {
            val room = with(LocalDensity.current) { 6.dp.toPx() }
            Rect(
                left = frameRect.left + room,
                top = frameRect.top + room,
                right = frameRect.right - room,
                bottom = frameRect.bottom - room,
            )
        } else {
            null
        }
        // empty, so the simple editor asks for a geometric fallback that always shows the cover area.
        val fallback = if (frameFallback && !zoomed &&
            frameRect.width > 0f && frameRect.height > 0f
        ) {
            val w = frameRect.width
            val h = frameRect.height
            fun band(from: Float, to: Float) = Rect(
                left = frameRect.left + w * 0.04f,
                top = frameRect.top + h * from,
                right = frameRect.right - w * 0.04f,
                bottom = frameRect.top + h * to,
            )
            when (outline) {
                PlayerLookSection.COVER -> if (look.playerStyle.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                    band(0.01f, 0.99f)
                } else {
                    band(0.05f, 0.48f)
                }
                PlayerLookSection.TOP_BAR -> band(0.02f, 0.12f)
                PlayerLookSection.DETAILS -> band(0.56f, 0.75f)
                PlayerLookSection.PROGRESS -> band(0.74f, 0.82f)
                else -> null
            }
        } else {
            null
        }
        val outlined = if (simpleRing != null) {
            null
        } else {
            fallback ?: if (zoomed) null else outline?.target()?.let { regions[it] } ?: edgeRing
        }
        if (outlined != null) {
            val corner = with(LocalDensity.current) { 16.dp.toPx() }
            val stroke = with(LocalDensity.current) { 2.dp.toPx() }
            val inset = with(LocalDensity.current) { 4.dp.toPx() }
            val edge = with(LocalDensity.current) { 4.dp.toPx() }
            val half = with(LocalDensity.current) { HalfInset.toPx() }
            val detailBottom = with(LocalDensity.current) { DetailBottomInset.toPx() }
            val padded = if (outline == PlayerLookSection.DETAILS) {
                Rect(
                    left = outlined.left - half,
                    top = outlined.top + half,
                    right = outlined.right + half,
                    bottom = outlined.bottom - detailBottom,
                )
            } else {
                outlined.inflate(inset)
            }
            // The outline keeps its breathing room, but never grows past the frame it belongs to.
            val box = Rect(
                left = maxOf(padded.left, frameRect.left + stroke + edge),
                top = maxOf(padded.top, frameRect.top + stroke + edge),
                right = minOf(padded.right, frameRect.right - stroke - edge),
                bottom = minOf(padded.bottom, frameRect.bottom - stroke - edge),
            )
            val tint = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coordinates -> frameOrigin = coordinates.boundsInWindow().topLeft },
            ) {
                drawRoundRect(
                    color = tint.copy(alpha = 0.07f),
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(corner),
                )
                drawRoundRect(
                    color = tint,
                    topLeft = box.topLeft - frameOrigin,
                    size = box.size,
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = stroke),
                )
            }
        }
    }
}

private fun PlayerLookSection.target(): PlayerPreviewTarget? = when (this) {
    PlayerLookSection.TOP_BAR -> PlayerPreviewTarget.TOP_BAR
    PlayerLookSection.COVER -> PlayerPreviewTarget.COVER
    PlayerLookSection.DETAILS -> PlayerPreviewTarget.DETAILS
    PlayerLookSection.PROGRESS -> PlayerPreviewTarget.PROGRESS
    PlayerLookSection.CONTROLS -> PlayerPreviewTarget.CONTROLS
    PlayerLookSection.BOTTOM -> PlayerPreviewTarget.BOTTOM
    PlayerLookSection.ACTIONS, PlayerLookSection.OPTIONS -> null
}
