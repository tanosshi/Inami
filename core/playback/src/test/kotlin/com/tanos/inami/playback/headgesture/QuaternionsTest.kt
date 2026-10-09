package com.tanos.inami.playback.headgesture

import org.junit.Assert.assertEquals
import org.junit.Test

class QuaternionsTest {

    @Test
    fun `rotation vector round-trips`() {
        val vector = Vec3(0.3, -0.5, 0.2)
        val back = Quaternion.fromRotationVector(vector).rotationVector()
        assertVec(vector, back)
    }

    @Test
    fun `negative w canonicalizes to the short rotation`() {
        val q = Quaternion.fromAxisAngle(Vec3.UNIT_Z, 0.4.toRadians())
        val flipped = Quaternion(-q.x, -q.y, -q.z, -q.w)
        assertVec(q.rotationVector(), flipped.rotationVector())
        assertEquals(0.4, flipped.angle().toDegrees(), 1e-9)
    }

    @Test
    fun `angle between rotations and vectors`() {
        val a = Quaternion.fromAxisAngle(Vec3.UNIT_X, 10.0.toRadians())
        val b = Quaternion.fromAxisAngle(Vec3.UNIT_X, 35.0.toRadians())
        assertEquals(25.0, angleBetween(a, b).toDegrees(), 1e-9)
        assertEquals(90.0, angleBetween(Vec3.UNIT_X, Vec3.UNIT_Y).toDegrees(), 1e-9)
        assertEquals(180.0, angleBetween(Vec3.UNIT_X, -Vec3.UNIT_X).toDegrees(), 1e-9)
    }

    @Test
    fun `multiply composes and conjugate inverts`() {
        val a = Quaternion.fromAxisAngle(Vec3(1.0, 2.0, 3.0), 0.7)
        val b = Quaternion.fromAxisAngle(Vec3(-2.0, 0.5, 1.0), 1.1)
        val v = Vec3(0.4, -1.2, 2.0)
        assertVec(a.rotate(b.rotate(v)), (a * b).rotate(v))
        assertVec(v, (a.conjugate() * a).rotate(v))
    }

    @Test
    fun `basis round-trips through a quaternion`() {
        val q = Quaternion.fromAxisAngle(Vec3(0.2, 1.0, -0.4), 2.5)
        val rebuilt = Quaternion.fromBasis(q.rotate(Vec3.UNIT_X), q.rotate(Vec3.UNIT_Y), q.rotate(Vec3.UNIT_Z))
        assertEquals(0.0, angleBetween(q, rebuilt), 1e-9)
    }

    @Test
    fun `slerp halfway halves the angle`() {
        val target = Quaternion.fromAxisAngle(Vec3.UNIT_Y, 60.0.toRadians())
        assertEquals(30.0, Quaternion.slerp(Quaternion.IDENTITY, target, 0.5).angle().toDegrees(), 1e-9)
    }

    private fun assertVec(expected: Vec3, actual: Vec3) {
        assertEquals(expected.x, actual.x, 1e-9)
        assertEquals(expected.y, actual.y, 1e-9)
        assertEquals(expected.z, actual.z, 1e-9)
    }
}
