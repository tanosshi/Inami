package com.tanos.inami.playback.headgesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadFrameTest {

    private val budToHead = Quaternion.fromAxisAngle(Vec3(0.3, -0.8, 0.5), 2.1)
    private val facing = HeadFrame.yawRotation(1.2)

    @Test
    fun `sync from a synthetic nod recovers the fit and heading`() {
        val neutral = facing * budToHead
        val nodPeak = facing * HeadFrame.compose(HeadAngles(0.0, 25.0, 0.0)) * budToHead
        val synced = assertSynced(HeadFrame.syncFromNod(neutral, nodPeak))
        assertEquals(0.0, HeadFrame.fitChangeDegrees(budToHead, synced), 1e-6)
        assertEquals(1.2, HeadFrame.heading(HeadFrame.headOrientation(neutral, synced)), 1e-9)
    }

    @Test
    fun `synced head frame maps forward and up`() {
        val neutral = facing * budToHead
        val synced = assertSynced(
            HeadFrame.syncFromNod(neutral, facing * HeadFrame.compose(HeadAngles(0.0, 20.0, 0.0)) * budToHead),
        )
        val head = HeadFrame.headOrientation(neutral, synced)
        assertVec(BudsWorldFrame.UP, head.rotate(Vec3.UNIT_Y))
        assertVec(facing.rotate(Vec3(0.0, 0.0, -1.0)), head.rotate(Vec3(0.0, 0.0, -1.0)))
    }

    @Test
    fun `a turn is not accepted as a nod`() {
        val neutral = facing * budToHead
        assertNull(HeadFrame.syncFromNod(neutral, facing * HeadFrame.compose(HeadAngles(25.0, 0.0, 0.0)) * budToHead))
    }

    @Test
    fun `decomposition round-trips and signs mean right, chin-down and right`() {
        val angles = HeadAngles(turn = 20.0, nod = 15.0, tilt = -10.0)
        val back = HeadFrame.decompose(HeadFrame.compose(angles))
        assertEquals(angles.turn, back.turn, 1e-9)
        assertEquals(angles.nod, back.nod, 1e-9)
        assertEquals(angles.tilt, back.tilt, 1e-9)

        val forward = Vec3(0.0, 0.0, -1.0)
        assertTrue(HeadFrame.compose(HeadAngles(30.0, 0.0, 0.0)).rotate(forward).x > 0.4)
        assertTrue(HeadFrame.compose(HeadAngles(0.0, 30.0, 0.0)).rotate(forward).y < -0.4)
        assertTrue(HeadFrame.compose(HeadAngles(0.0, 0.0, 30.0)).rotate(Vec3.UNIT_Y).x > 0.4)
    }

    @Test
    fun `template axis round-trips through the head frame`() {
        val axis = Vec3(0.4, -0.2, 0.89).normalized()
        val head = HeadFrame.budAxisToHead(axis, budToHead)
        assertVec(axis, HeadFrame.headAxisToBud(head, budToHead))
    }

    @Test
    fun `re-seated buds keep the gesture in the head frame`() {
        val shifted = Quaternion.fromAxisAngle(Vec3.UNIT_X, 22.0.toRadians()) * budToHead
        assertEquals(22.0, HeadFrame.fitChangeDegrees(budToHead, shifted), 1e-6)
        val tiltAxisInHead = Vec3(0.0, 0.0, -1.0)
        val before = HeadFrame.headAxisToBud(tiltAxisInHead, budToHead)
        val after = HeadFrame.headAxisToBud(tiltAxisInHead, shifted)
        assertEquals(22.0, angleBetween(before, after).toDegrees(), 1e-6)
    }

    @Test
    fun `head sync settles, waits for a nod and finishes at 1 Hz stillness`() {
        val sync = HeadSync()
        val neutral = facing * budToHead
        sync.onSample(0, neutral)
        sync.tick(500)
        sync.onSample(1_000, neutral)
        assertTrue(sync.phase is HeadSync.Phase.WaitingForNod)
        var t = 1_000L
        for (degrees in listOf(5.0, 14.0, 24.0, 28.0, 20.0, 9.0, 3.0)) {
            t += 90
            sync.onSample(t, facing * HeadFrame.compose(HeadAngles(0.0, degrees, 0.0)) * budToHead)
        }
        val done = sync.phase as HeadSync.Phase.Done
        assertEquals(0.0, HeadFrame.fitChangeDegrees(budToHead, done.budToHead), 0.5)
        assertEquals(1.2, done.headingRadians, 1e-3)
    }

    @Test
    fun `fixture nod sync reads the recorded tilts as right and left`() {
        val nod = HeadTrackingFixture.labelled("nod_x2").first()
        val neutral = nod.samples.first().world
        val peak = nod.samples.maxBy { angleBetween(neutral, it.world) }.world
        val synced = assertSynced(HeadFrame.syncFromNod(neutral, peak))
        val heading = HeadFrame.heading(HeadFrame.headOrientation(neutral, synced))

        fun peakTilt(label: String): List<Double> = HeadTrackingFixture.labelled(label).map { take ->
            val start = HeadFrame.headOrientation(take.samples.first().world, synced)
            take.samples.map { sample ->
                val head = HeadFrame.headOrientation(sample.world, synced)
                val relative = HeadFrame.relativeToHeading(head, HeadFrame.heading(start))
                HeadFrame.decompose(relative).tilt
            }.maxBy { kotlin.math.abs(it) }
        }

        assertTrue(heading.isFinite())
        assertTrue(peakTilt("tilt_right_x2").all { it > 15.0 })
        assertTrue(peakTilt("tilt_left_x2").all { it < -15.0 })
    }

    @Test
    fun `fixture turns spin about up while nods stay level`() {
        fun elevation(axis: Vec3) = 90.0 - angleBetween(axis, BudsWorldFrame.UP).toDegrees().let { minOf(it, 180.0 - it) }
        fun biggestMove(take: HeadTrackingFixture.Take): Vec3 = take.samples.indices.mapNotNull { i ->
            val start = take.samples[i]
            val end = take.samples.firstOrNull { it.timeMs >= start.timeMs + 600 } ?: return@mapNotNull null
            (end.world * start.world.conjugate()).rotationVector()
        }.maxBy { it.length }

        assertTrue(elevation(biggestMove(HeadTrackingFixture.labelled("idle").single())) > 60.0)
        HeadTrackingFixture.labelled("nod_x2").forEach { take ->
            val neutral = take.samples.first().world
            val peak = take.samples.maxBy { angleBetween(neutral, it.world) }.world
            assertTrue(elevation((peak * neutral.conjugate()).rotationVector()) < 15.0)
        }
    }

    @Test
    fun `typical fit reads the fixture gestures before any sync`() {
        fun angles(label: String): List<List<HeadAngles>> = HeadTrackingFixture.labelled(label).map { take ->
            val fit = HeadFrame.TYPICAL_BUD_TO_HEAD
            val heading = HeadFrame.heading(HeadFrame.headOrientation(take.samples.first().world, fit))
            take.samples.map { HeadFrame.decompose(HeadFrame.relativeToHeading(HeadFrame.headOrientation(it.world, fit), heading)) }
        }
        angles("tilt_right_x2").forEach { take -> assertTrue(take.maxOf { it.tilt } > 20.0 && take.minOf { it.tilt } > -15.0) }
        angles("tilt_left_x2").forEach { take -> assertTrue(take.minOf { it.tilt } < -20.0 && take.maxOf { it.tilt } < 15.0) }
        angles("nod_x2").forEach { take ->
            assertTrue(take.maxOf { it.nod } > 20.0 && take.maxOf { kotlin.math.abs(it.tilt) } < 10.0)
        }
    }

    private fun assertSynced(result: Quaternion?): Quaternion {
        assertNotNull(result)
        return result!!
    }

    private fun assertVec(expected: Vec3, actual: Vec3) {
        assertEquals(expected.x, actual.x, 1e-6)
        assertEquals(expected.y, actual.y, 1e-6)
        assertEquals(expected.z, actual.z, 1e-6)
    }
}
