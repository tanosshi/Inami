package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Head gestures with Galaxy Buds: the chosen buds and how they sit in the user's ears. */
@Serializable
data class HeadGestureSettings(
    val enabled: Boolean = false,
    val budsAddress: String? = null,
    val budsName: String? = null,
    /** The bud's orientation in the head frame from the last sync, i.e. the fit. */
    val budToHead: StoredQuaternion? = null,
    val syncedAtMs: Long? = null,
    /** 0 = Relaxed (smaller moves count) … 1 = Precise (needs a clear move). */
    val sensitivity: Float = 0.5f,
    val connectionWarningDismissed: Boolean = false,
)

@Serializable
data class StoredQuaternion(val x: Double, val y: Double, val z: Double, val w: Double)
