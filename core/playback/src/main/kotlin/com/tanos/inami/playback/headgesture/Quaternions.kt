package com.tanos.inami.playback.headgesture

import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Double, val y: Double, val z: Double) {
    val length: Double get() = sqrt(x * x + y * y + z * z)

    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scale: Double) = Vec3(x * scale, y * scale, z * scale)
    operator fun unaryMinus() = Vec3(-x, -y, -z)

    infix fun dot(other: Vec3): Double = x * other.x + y * other.y + z * other.z

    infix fun cross(other: Vec3) = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x,
    )

    fun normalized(): Vec3 {
        val l = length
        return if (l < EPSILON) ZERO else Vec3(x / l, y / l, z / l)
    }

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
        val UNIT_X = Vec3(1.0, 0.0, 0.0)
        val UNIT_Y = Vec3(0.0, 1.0, 0.0)
        val UNIT_Z = Vec3(0.0, 0.0, 1.0)
    }
}

/** Unit quaternion (x, y, z, w), Hamilton convention: `a * b` applies `b` first, then `a`. */
data class Quaternion(val x: Double, val y: Double, val z: Double, val w: Double) {
    val norm: Double get() = sqrt(x * x + y * y + z * z + w * w)

    operator fun times(o: Quaternion) = Quaternion(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    fun conjugate() = Quaternion(-x, -y, -z, w)

    fun normalized(): Quaternion {
        val n = norm
        return if (n < EPSILON) IDENTITY else Quaternion(x / n, y / n, z / n, w / n)
    }

    /** Same rotation with `w ≥ 0`, so the rotation angle stays within [0, π]. */
    fun canonical(): Quaternion = if (w < 0) Quaternion(-x, -y, -z, -w) else this

    /** Axis × angle (radians) of the shortest equivalent rotation. */
    fun rotationVector(): Vec3 {
        val q = canonical()
        val s = sqrt(q.x * q.x + q.y * q.y + q.z * q.z)
        if (s < EPSILON) return Vec3(q.x * 2, q.y * 2, q.z * 2)
        val angle = 2 * atan2(s, q.w)
        return Vec3(q.x / s * angle, q.y / s * angle, q.z / s * angle)
    }

    /** Rotation angle in radians, 0..π. */
    fun angle(): Double = rotationVector().length

    fun rotate(v: Vec3): Vec3 {
        val tx = 2 * (y * v.z - z * v.y)
        val ty = 2 * (z * v.x - x * v.z)
        val tz = 2 * (x * v.y - y * v.x)
        return Vec3(
            v.x + w * tx + (y * tz - z * ty),
            v.y + w * ty + (z * tx - x * tz),
            v.z + w * tz + (x * ty - y * tx),
        )
    }

    infix fun dot(o: Quaternion): Double = x * o.x + y * o.y + z * o.z + w * o.w

    companion object {
        val IDENTITY = Quaternion(0.0, 0.0, 0.0, 1.0)

        fun fromAxisAngle(axis: Vec3, radians: Double): Quaternion {
            val unit = axis.normalized()
            val half = radians / 2
            val s = sin(half)
            return Quaternion(unit.x * s, unit.y * s, unit.z * s, cos(half))
        }

        fun fromRotationVector(v: Vec3): Quaternion {
            val angle = v.length
            return if (angle < EPSILON) IDENTITY else fromAxisAngle(v, angle)
        }

        /** Rotation whose columns are the given orthonormal, right-handed basis vectors. */
        fun fromBasis(xAxis: Vec3, yAxis: Vec3, zAxis: Vec3): Quaternion {
            val m00 = xAxis.x; val m10 = xAxis.y; val m20 = xAxis.z
            val m01 = yAxis.x; val m11 = yAxis.y; val m21 = yAxis.z
            val m02 = zAxis.x; val m12 = zAxis.y; val m22 = zAxis.z
            val trace = m00 + m11 + m22
            val q = when {
                trace > 0 -> {
                    val s = sqrt(trace + 1.0) * 2
                    Quaternion((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25 * s)
                }
                m00 > m11 && m00 > m22 -> {
                    val s = sqrt(1.0 + m00 - m11 - m22) * 2
                    Quaternion(0.25 * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
                }
                m11 > m22 -> {
                    val s = sqrt(1.0 + m11 - m00 - m22) * 2
                    Quaternion((m01 + m10) / s, 0.25 * s, (m12 + m21) / s, (m02 - m20) / s)
                }
                else -> {
                    val s = sqrt(1.0 + m22 - m00 - m11) * 2
                    Quaternion((m02 + m20) / s, (m12 + m21) / s, 0.25 * s, (m10 - m01) / s)
                }
            }
            return q.normalized()
        }

        /** Spherical interpolation along the shorter arc. */
        fun slerp(a: Quaternion, b: Quaternion, t: Double): Quaternion {
            var d = a dot b
            val target = if (d < 0) { d = -d; Quaternion(-b.x, -b.y, -b.z, -b.w) } else b
            if (d > 0.9995) {
                return Quaternion(
                    a.x + (target.x - a.x) * t,
                    a.y + (target.y - a.y) * t,
                    a.z + (target.z - a.z) * t,
                    a.w + (target.w - a.w) * t,
                ).normalized()
            }
            val theta = acos(d.coerceIn(-1.0, 1.0))
            val s = sin(theta)
            val wa = sin((1 - t) * theta) / s
            val wb = sin(t * theta) / s
            return Quaternion(
                a.x * wa + target.x * wb,
                a.y * wa + target.y * wb,
                a.z * wa + target.z * wb,
                a.w * wa + target.w * wb,
            )
        }
    }
}

/** Angle between two vectors in radians; 0 if either is zero. */
fun angleBetween(a: Vec3, b: Vec3): Double {
    val la = a.length
    val lb = b.length
    if (la < EPSILON || lb < EPSILON) return 0.0
    return acos(((a dot b) / (la * lb)).coerceIn(-1.0, 1.0))
}

/** Angle in radians of the rotation taking [a] to [b]. */
fun angleBetween(a: Quaternion, b: Quaternion): Double = (a.conjugate() * b).angle()

fun Double.toDegrees(): Double = Math.toDegrees(this)
fun Double.toRadians(): Double = Math.toRadians(this)

private const val EPSILON = 1e-9
