package com.tanos.inami.feature.player

import kotlin.math.max

internal enum class PlayerMetadataDensity {
    NORMAL,
    COMPACT,
    TIGHT,
}

internal data class PlayerAdaptiveLayout(
    val density: PlayerMetadataDensity,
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
    artworkHeightDp: Float? = null,
): PlayerMetadataDensity {
    // A squeezed cover is the clearest sign the metadata has outgrown the pane, whatever the window height says.
    val art = artworkHeightDp?.takeIf { it.isFinite() && it > 0f }
    val tightArt = if (currentDensity == PlayerMetadataDensity.TIGHT) TightArtworkDp + ArtworkHysteresisDp else TightArtworkDp
    val compactArt = if (currentDensity == PlayerMetadataDensity.NORMAL) CompactArtworkDp else CompactArtworkDp + ArtworkHysteresisDp
    val gap = measuredGapDp?.takeIf { it.isFinite() }
    val tightHeight = if (isLandscape) 380f else 520f
    val compactHeight = if (isLandscape) 480f else 600f
    val tightGap = if (currentDensity == PlayerMetadataDensity.TIGHT) 20f else 12f
    val compactGap = if (currentDensity == PlayerMetadataDensity.NORMAL) 18f else 20f
    val tightHeightExit = if (currentDensity == PlayerMetadataDensity.TIGHT) tightHeight + 32f else tightHeight
    val compactHeightExit = if (currentDensity == PlayerMetadataDensity.NORMAL) compactHeight else compactHeight + 32f

    return when {
        gap != null && gap < tightGap -> PlayerMetadataDensity.TIGHT
        art != null && art < tightArt -> PlayerMetadataDensity.TIGHT
        availableHeightDp < tightHeightExit -> PlayerMetadataDensity.TIGHT
        fontScale >= 1.3f -> PlayerMetadataDensity.TIGHT
        titleLineCount > 1 -> PlayerMetadataDensity.COMPACT
        gap != null && gap < compactGap -> PlayerMetadataDensity.COMPACT
        art != null && art < compactArt -> PlayerMetadataDensity.COMPACT
        availableHeightDp < compactHeightExit -> PlayerMetadataDensity.COMPACT
        fontScale >= 1.15f -> PlayerMetadataDensity.COMPACT
        else -> PlayerMetadataDensity.NORMAL
    }
}

private const val TightArtworkDp = 140f
private const val CompactArtworkDp = 200f

// Wider than a title line plus a lyric line, so compacting cannot free enough room to flip straight back.
private const val ArtworkHysteresisDp = 80f

internal fun resolvePlayerAdaptiveLayout(
    density: PlayerMetadataDensity,
    baseLyricsFontSizeSp: Float,
    baseLyricsLineHeightSp: Float,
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
    return PlayerAdaptiveLayout(
        density = density,
        lyricsFontSizeSp = fontSize,
        lyricsLineHeightSp = lineHeight,
        lyricsMaxLines = if (density == PlayerMetadataDensity.TIGHT) 1 else 2,
    )
}
