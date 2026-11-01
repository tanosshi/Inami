package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.BudSide
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.StoredQuaternion

enum class FitSource {
    /** Synced on the bud that's streaming. */
    SYNCED,

    /** The other bud's sync, mirrored. */
    MIRRORED,

    /** A sync from before sides were tracked; may belong to either bud. */
    UNSURE,

    /** Never synced: the reference Buds4 Pro fit. */
    DEFAULT,
}

/** The fit in use for the bud that's streaming ([side], when known). */
data class ResolvedFit(val budToHead: Quaternion, val source: FitSource, val side: BudSide?) {
    val synced: Boolean get() = source == FitSource.SYNCED
}

/**
 * Head data comes from whichever earbud is primary, and the buds hand that role back and forth. The
 * two sensors are mirror images: in the user's recordings gravity seen by the bud with the head
 * upright was (-0.23, -0.74, +0.63) on one bud and (-0.30, -0.75, -0.60) on the other, so the bud
 * frame flips Z between them, and the head mirrors left to right. A fit synced on one bud therefore
 * reads as a 50–60° nod and tilt on the other. Each bud keeps its own fit; until the user syncs on
 * the other bud, the mirrored fit stands in.
 */
object BudFits {
    private val HEAD_MIRROR = doubleArrayOf(-1.0, 1.0, 1.0)

    /** The other bud's fit, mirrored across the head's left/right plane and the bud's Z plane. */
    fun mirror(budToHead: Quaternion): Quaternion {
        fun column(axis: Vec3): Vec3 {
            val v = budToHead.rotate(axis)
            return Vec3(v.x * HEAD_MIRROR[0], v.y * HEAD_MIRROR[1], v.z * HEAD_MIRROR[2])
        }
        return Quaternion.fromBasis(column(Vec3.UNIT_X), column(Vec3.UNIT_Y), -column(Vec3.UNIT_Z))
    }

    /** Gravity in the bud frame for a world-frame bud orientation. */
    fun gravityInBud(orientation: Quaternion): Vec3 = orientation.conjugate().rotate(BudsWorldFrame.UP)

    /**
     * The fit for the bud streaming now. A side-less sync is matched to this bud by [gravityInBud]: of
     * the stored fit and its mirror, the one whose upright head best explains the current gravity wins,
     * since the wrong one is ~75° off while heads rarely sit more than 30° from upright.
     */
    fun resolve(settings: HeadGestureSettings, side: BudSide?, gravityInBud: Vec3? = null): ResolvedFit {
        val own = side?.let { settings.fits[it] }
        if (own != null) return ResolvedFit(own.toQuaternion(), FitSource.SYNCED, side)
        val other = side?.let { settings.fits[it.opposite] }
        if (other != null) return ResolvedFit(mirror(other.toQuaternion()), FitSource.MIRRORED, side)
        val legacy = settings.budToHead
        // A sync from before sides were tracked: right for one bud, unknown which; a re-sync settles it.
        if (legacy != null) {
            if (side == null) return ResolvedFit(legacy.toQuaternion(), FitSource.SYNCED, null)
            val stored = legacy.toQuaternion()
            val mirrored = mirror(stored)
            val pick = if (gravityInBud != null && uprightError(mirrored, gravityInBud) < uprightError(stored, gravityInBud)) mirrored else stored
            return ResolvedFit(pick, FitSource.UNSURE, side)
        }
        return ResolvedFit(HeadFrame.TYPICAL_BUD_TO_HEAD, FitSource.DEFAULT, side)
    }

    /** Stores a fresh sync for [side] (or as the side-less fit when the primary bud is unknown). */
    fun store(settings: HeadGestureSettings, side: BudSide?, budToHead: Quaternion): HeadGestureSettings {
        val stored = budToHead.toStored()
        return settings.copy(
            budToHead = stored,
            fits = if (side == null) settings.fits else settings.fits + (side to stored),
        )
    }

    private fun uprightError(fit: Quaternion, gravity: Vec3): Double = angleBetween(fit.conjugate().rotate(BudsWorldFrame.UP), gravity)

    val BudSide.opposite: BudSide get() = if (this == BudSide.LEFT) BudSide.RIGHT else BudSide.LEFT

    fun StoredQuaternion.toQuaternion(): Quaternion = Quaternion(x, y, z, w).normalized()

    fun Quaternion.toStored(): StoredQuaternion = StoredQuaternion(x, y, z, w)
}
