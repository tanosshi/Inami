package com.tanos.inami.data.analysis

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.SmartShuffleDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

interface SongLevelsRepository {
    suspend fun levels(songId: Long): FloatArray?
}

@Singleton
class SongLevelsRepositoryImpl @Inject constructor(
    private val dao: SmartShuffleDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SongLevelsRepository {
    override suspend fun levels(songId: Long): FloatArray? = withContext(ioDispatcher) {
        runCatching { dao.levels(songId) }.getOrNull()?.let(SongLevels::decode)
    }
}

object SongLevels {
    private const val MISSING: Int = 0xFF
    private const val STEPS_PER_DB = 2.0
    private const val MAX_STEP = 254
    private const val SILENCE_ENERGY = 1e-12

    /** Mean energy (mean square, full scale = 1) per window; a window that never decoded is null. */
    fun encode(windowEnergies: List<Double?>): ByteArray = ByteArray(windowEnergies.size) { index ->
        val energy = windowEnergies[index] ?: return@ByteArray MISSING.toByte()
        val decibels = 10.0 * log10(energy.coerceAtLeast(SILENCE_ENERGY))
        (-decibels * STEPS_PER_DB).roundToInt().coerceIn(0, MAX_STEP).toByte()
    }

    fun decode(bytes: ByteArray): FloatArray? {
        val steps = IntArray(bytes.size) { bytes[it].toInt() and 0xFF }
        val measured = steps.indices.filter { steps[it] != MISSING }
        if (measured.isEmpty()) return null
        return FloatArray(steps.size) { index ->
            val step = if (steps[index] != MISSING) {
                steps[index].toDouble()
            } else {
                val before = measured.lastOrNull { it < index }
                val after = measured.firstOrNull { it > index }
                when {
                    before == null -> steps[after!!].toDouble()
                    after == null -> steps[before].toDouble()
                    else -> {
                        val t = (index - before).toDouble() / (after - before)
                        steps[before] + (steps[after] - steps[before]) * t
                    }
                }
            }
            10.0.pow(-step / STEPS_PER_DB / 20.0).toFloat()
        }
    }
}
