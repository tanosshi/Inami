package com.tanos.inami.data.autoeq

/** One selectable measurement in AutoEq's catalogue: a headphone model measured on a specific rig. */
data class AutoEqDevice(
    val label: String,
    val path: String,
    val profileFile: String,
    val form: String,
    val source: String,
    val normalized: String,
)

/**
 * AutoEq's published measurement catalogue and its parametric profiles. The catalogue is the results
 * tree autoeq.app serves, so every listed device resolves to a profile that actually exists.
 */
interface AutoEqRepository {
    suspend fun devices(): List<AutoEqDevice>
    suspend fun profile(device: AutoEqDevice): String
}
