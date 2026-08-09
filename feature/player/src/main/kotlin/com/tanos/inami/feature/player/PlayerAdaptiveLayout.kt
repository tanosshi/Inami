package com.tanos.inami.feature.player

import com.tanos.inami.model.AnimationSpeed
import kotlin.math.max

internal enum class PlayerMetadataDensity {
    NORMAL,
    COMPACT,
    TIGHT,
}

internal data class PlayerAdaptiveLayout(
    val density: PlayerMetadataDensity,
    val artworkOffsetDp: Float,
    val artworkScale: Float,
    val lyricsFontSizeSp: Float,
    val lyricsLineHeightSp: Float,
    val lyricsMaxLines: Int,
)

internal fun resolvePlayerMetadataDensity(
    currentDensity: PlayerMetadataDensity,
    titleLineCount: Int,
    measuredGapDp: Float?,
    availableHeightDp: Float,
    fontScale: Float,
    isLandscape: Boolean,
): PlayerMetadataDensity {
    val gap = measuredGapDp?.takeIf { it.isFinite() }
    val tightHeight = if (isLandscape) 380f else 520f
    val compactHeight = if (isLandscape) 480f else 600f
    val tightGap = if (currentDensity == PlayerMetadataDensity.TIGHT) 20f else 12f
    val compactGap = if (currentDensity == PlayerMetadataDensity.NORMAL) 18f else 20f
    val tightHeightExit = if (currentDensity == PlayerMetadataDensity.TIGHT) tightHeight + 32f else tightHeight
    val compactHeightExit = if (currentDensity == PlayerMetadataDensity.NORMAL) compactHeight else compactHeight + 32f

    return when {
        gap != null && gap < tightGap -> PlayerMetadataDensity.TIGHT
        availableHeightDp < tightHeightExit -> PlayerMetadataDensity.TIGHT
        fontScale >= 1.3f -> PlayerMetadataDensity.TIGHT
        titleLineCount > 1 -> PlayerMetadataDensity.COMPACT
        gap != null && gap < compactGap -> PlayerMetadataDensity.COMPACT
        availableHeightDp < compactHeightExit -> PlayerMetadataDensity.COMPACT
        fontScale >= 1.15f -> PlayerMetadataDensity.COMPACT
        else -> PlayerMetadataDensity.NORMAL
    }
}

internal fun resolvePlayerAdaptiveLayout(
    density: PlayerMetadataDensity,
    baseLyricsFontSizeSp: Float,
    baseLyricsLineHeightSp: Float,
    measuredGapDp: Float?,
): PlayerAdaptiveLayout {
    val fontReduction = when (density) {
        PlayerMetadataDensity.NORMAL -> 0f
        PlayerMetadataDensity.COMPACT -> 2f
        PlayerMetadataDensity.TIGHT -> 4f
    }
    val lineReduction = when (density) {
        PlayerMetadataDensity.NORMAL -> 0f
        PlayerMetadataDensity.COMPACT -> 2f
        PlayerMetadataDensity.TIGHT -> 4f
    }
    val fontSize = max(14f, baseLyricsFontSizeSp - fontReduction)
    val lineHeight = max(fontSize + 2f, baseLyricsLineHeightSp - lineReduction)
    val artworkOffset = when (density) {
        PlayerMetadataDensity.NORMAL -> 0f
        PlayerMetadataDensity.COMPACT -> -10f
        PlayerMetadataDensity.TIGHT -> -17f
    }.coerceAtLeast(-20f)
    val needsArtworkFallback = density == PlayerMetadataDensity.TIGHT &&
        fontSize <= 14f &&
        measuredGapDp?.let { it.isFinite() && it < 10f } == true

    return PlayerAdaptiveLayout(
        density = density,
        artworkOffsetDp = artworkOffset,
        artworkScale = if (needsArtworkFallback) 0.95f else 1f,
        lyricsFontSizeSp = fontSize,
        lyricsLineHeightSp = lineHeight,
        lyricsMaxLines = if (density == PlayerMetadataDensity.TIGHT) 1 else 2,
    )
}

internal fun AnimationSpeed.playerAdaptiveDurationMillis(baseDurationMillis: Int = 170): Int = when (this) {
    AnimationSpeed.NONE -> 0
    AnimationSpeed.FAST -> baseDurationMillis
    AnimationSpeed.SLOW -> baseDurationMillis * 2
}
