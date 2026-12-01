package com.tanos.inami.data.analysis

internal data class SliceTempo(val bpm: Float, val confidence: Float)

internal data class TempoConsensus(val bpm: Float, val confidence: Float)

/**
 * Chooses one tempo from the three index slices. Folding every slice into one octave turns a 180 BPM track into 90,
 * while trusting the most confident slice lets one 3:2 reading beat two agreeing slices. Slices are folded and
 * clustered; another octave overrides the most confident slice only when at least two slices corroborate it with 25%
 * more total confidence. A selected cluster with more than one slice also chooses its raw octave. Within that cluster,
 * a fast reading is kept when it outweighs the low and in-range readings separately; otherwise the folded value is used.
 */
internal fun consensusTempo(slices: List<SliceTempo>): TempoConsensus {
    val usable = slices.filter { it.bpm > 0f }
    if (usable.isEmpty()) return TempoConsensus(0f, 0f)
    val totalUsable = usable.sumOf { it.confidence.toDouble() }
    if (totalUsable <= 0.0) return TempoConsensus(0f, 0f)
    val selected = usable.maxByOrNull { it.confidence } ?: return TempoConsensus(0f, 0f)
    val clusters = clustersOf(usable)
    val best = clusters.maxByOrNull { cluster -> cluster.sumOf { it.confidence.toDouble() } }
        ?: return TempoConsensus(foldBpm(selected.bpm), selected.confidence)
    val bestWeight = best.sumOf { it.confidence.toDouble() }
    val totalWeight = totalUsable.coerceAtLeast(1e-6)
    val corroborated = best.size >= 2 && bestWeight >= selected.confidence * CORROBORATION_MARGIN
    if (!corroborated) {
        val selectedCluster = clusters.first { selected in it }
        val selectedWeight = selectedCluster.sumOf { it.confidence.toDouble() }
        val bpm = if (selectedCluster.size > 1) consensusBpm(selectedCluster) else foldBpm(selected.bpm)
        return TempoConsensus(bpm, selected.confidence * (selectedWeight / totalWeight).toFloat())
    }
    val meanConfidence = best.map { it.confidence }.average().toFloat()
    return TempoConsensus(consensusBpm(best), meanConfidence * (bestWeight / totalWeight).toFloat())
}

private fun clustersOf(slices: List<SliceTempo>): List<List<SliceTempo>> {
    val sorted = slices.sortedBy { foldBpm(it.bpm) }
    val clusters = ArrayList<MutableList<SliceTempo>>()
    for (slice in sorted) {
        val folded = foldBpm(slice.bpm)
        val last = clusters.lastOrNull()
        val anchor = last?.first()?.let { foldBpm(it.bpm) }
        if (last != null && anchor != null && folded <= anchor * (1f + CLUSTER_TOLERANCE)) {
            last += slice
        } else {
            clusters += mutableListOf(slice)
        }
    }
    return clusters
}

private fun consensusBpm(cluster: List<SliceTempo>): Float {
    var highWeight = 0.0
    var lowWeight = 0.0
    var totalWeight = 0.0
    var fastest = 0f
    for (slice in cluster) {
        val weight = slice.confidence.toDouble()
        totalWeight += weight
        when {
            slice.bpm >= HIGH_BPM -> {
                highWeight += weight
                if (slice.bpm > fastest) fastest = slice.bpm
            }
            slice.bpm < LOW_BPM -> lowWeight += weight
        }
    }
    val neutralWeight = totalWeight - highWeight - lowWeight
    if (fastest > 0f && highWeight >= lowWeight && highWeight >= neutralWeight) return fastest
    return weightedMedianBpm(cluster.map { foldBpm(it.bpm) to it.confidence })
}

private const val CLUSTER_TOLERANCE = 0.04f
private const val CORROBORATION_MARGIN = 1.25f
private const val LOW_BPM = 75f
private const val HIGH_BPM = 150f
