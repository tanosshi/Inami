package com.tanos.inami.ambience

import kotlin.random.Random

/**
 * Picks the clip order. Clips of one recording are cut back to back, so the following clip continues the sound
 * naturally; after a recording's last clip the next pick is random, another recording first, never a recent one.
 */
internal class AmbienceSequencer(
    private val clips: List<AmbienceClip>,
    private val random: Random = Random.Default,
) {
    private val recent = ArrayDeque<Int>()

    fun first(): Int = remember(random.nextInt(clips.size))

    fun next(current: Int): Int {
        if (clips.size == 1) return 0
        val following = current + 1
        if (following < clips.size && clips[following].recording == clips[current].recording) {
            return remember(following)
        }
        val fresh = clips.indices.filter { it != current && it !in recent }
        val otherRecording = fresh.filter { clips[it].recording != clips[current].recording }
        val pool = otherRecording.ifEmpty { fresh }.ifEmpty { clips.indices.filter { it != current } }
        return remember(pool[random.nextInt(pool.size)])
    }

    private fun remember(index: Int): Int {
        recent.addLast(index)
        while (recent.size > RECENT_LIMIT.coerceAtMost(clips.size - 1)) recent.removeFirst()
        return index
    }

    private companion object {
        const val RECENT_LIMIT = 3
    }
}
