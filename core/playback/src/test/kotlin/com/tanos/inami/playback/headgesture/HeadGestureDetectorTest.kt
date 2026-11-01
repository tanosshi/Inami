package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadGesturePresets
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.HeadMotion
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadGestureDetectorTest {

    private val right = HeadGestureDetector.template(HeadGesturePresets.DEFAULTS[0], sensitivity = 0.5f)
    private val left = HeadGestureDetector.template(HeadGesturePresets.DEFAULTS[1], sensitivity = 0.5f)

    @Test
    fun `two bumps fire once`() {
        assertEquals(listOf(right.id), run(listOf(right, left), bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 1_800L))))
    }

    @Test
    fun `one bump does not fire a double`() {
        assertEquals(emptyList<String>(), run(listOf(right), bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L))))
    }

    @Test
    fun `three bumps do not fire a double`() {
        assertEquals(emptyList<String>(), run(listOf(right), bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 1_800L, 2_600L))))
    }

    @Test
    fun `a held tilt does not fire`() {
        assertEquals(emptyList<String>(), run(listOf(right), bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L), lengthMs = 2_000L)))
    }

    @Test
    fun `a bump ninety degrees away does not fire`() {
        assertEquals(emptyList<String>(), run(listOf(right), bumps(HeadMotion.NOD, starts = listOf(1_000L, 1_800L))))
    }

    @Test
    fun `slow samples while still, then a gesture, still fire`() {
        val still = (0L..4_000L step 1_000L).map { TimedHead(it, Quaternion.IDENTITY) }
        val gesture = bumps(HeadMotion.TILT_RIGHT, starts = listOf(5_000L, 5_800L))
        assertEquals(listOf(right.id), run(listOf(right), still + gesture))
    }

    @Test
    fun `fires through tick with no further samples`() {
        val detector = HeadGestureDetector(listOf(right))
        val samples = bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 1_800L), restMs = 0L)
        samples.forEach { assertNull(detector.onSample(it.timeMs, it.head)) }
        val end = samples.last().timeMs
        assertNull(detector.tick(end + 100))
        assertEquals(right.id, detector.tick(end + 800))
    }

    @Test
    fun `single and double on one axis each fire on their own`() {
        val single = HeadGestureDetector.template(
            HeadGesturePreset("single", HeadMotion.TILT_RIGHT, repetitions = 1, action = HeadGestureAction.PLAY_PAUSE),
            sensitivity = 0.5f,
        )
        val templates = listOf(single, right)
        assertEquals(listOf("single"), run(templates, bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L))))
        assertEquals(listOf(right.id), run(templates, bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 1_800L))))
    }

    @Test
    fun `fixture default tilt presets catch the recorded takes without cross detections`() {
        val templates = listOf(right, left)
        val rightHits = HeadTrackingFixture.labelled("tilt_right_x2").map { runFixture(templates, it) }
        val leftHits = HeadTrackingFixture.labelled("tilt_left_x2").map { runFixture(templates, it) }
        assertTrue("right $rightHits", rightHits.count { it == listOf(right.id) } >= 4)
        assertTrue("left $leftHits", leftHits.count { it == listOf(left.id) } >= 4)
        assertTrue("cross right $rightHits", rightHits.none { left.id in it })
        assertTrue("cross left $leftHits", leftHits.none { right.id in it })
    }

    @Test
    fun `fixture nods and idle listening never fire the tilt presets`() {
        val templates = listOf(right, left)
        val quiet = (HeadTrackingFixture.labelled("nod_x2") + HeadTrackingFixture.labelled("idle")).flatMap { runFixture(templates, it) }
        assertEquals(emptyList<String>(), quiet)
    }

    @Test
    fun `fixture nods recorded through the coach become a working nod gesture`() {
        val nods = HeadTrackingFixture.labelled("nod_x2")
        val takes = nods.take(3).map { take ->
            HeadGestureCoach.analyze(GestureTake(toHead(take)), HeadMotion.NOD, repetitions = 2)
        }
        assertTrue("takes ${takes.map { it.verdict }}", takes.count { it.verdict == TakeVerdict.GOOD } >= 2)
        val preset = HeadGestureCoach.buildPreset(
            HeadGesturePreset("nod", HeadMotion.NOD, repetitions = 2),
            takes.filter { it.verdict == TakeVerdict.GOOD },
        )
        val nod = HeadGestureDetector.template(preset, sensitivity = 0.5f)
        val templates = listOf(right, left, nod)
        val hits = nods.map { runFixture(templates, it) }
        assertTrue("nod $hits", hits.count { it == listOf("nod") } >= 4)
        val idle = HeadTrackingFixture.labelled("idle").flatMap { runFixture(templates, it) }
        assertEquals(emptyList<String>(), idle)
    }

    @Test
    fun `coach flags small moves, wrong counts and wrong directions`() {
        val small = HeadGestureCoach.analyze(GestureTake(bumps(HeadMotion.TILT_RIGHT, listOf(500L, 1_300L), degrees = 8.0)), HeadMotion.TILT_RIGHT, 2)
        assertEquals(TakeVerdict.TOO_SMALL, small.verdict)
        val once = HeadGestureCoach.analyze(GestureTake(bumps(HeadMotion.TILT_RIGHT, listOf(500L))), HeadMotion.TILT_RIGHT, 2)
        assertEquals(TakeVerdict.WRONG_COUNT, once.verdict)
        val nod = HeadGestureCoach.analyze(GestureTake(bumps(HeadMotion.NOD, listOf(500L, 1_300L))), HeadMotion.TILT_RIGHT, 2)
        assertEquals(TakeVerdict.WRONG_DIRECTION, nod.verdict)
        val good = HeadGestureCoach.analyze(GestureTake(bumps(HeadMotion.TILT_RIGHT, listOf(500L, 1_300L))), HeadMotion.TILT_RIGHT, 2)
        assertEquals(TakeVerdict.GOOD, good.verdict)
        assertEquals(0.0, angleBetween(good.axis, Vec3(0.0, 0.0, -1.0)).toDegrees(), 1.0)
    }

    @Test
    fun `extra scans refine a built-in preset`() {
        val takes = listOf(TakeAnalysis(TakeVerdict.GOOD, Vec3(0.3, 0.0, -1.0).normalized(), 30.0, 2))
        val refined = HeadGestureCoach.buildPreset(HeadGesturePresets.DEFAULTS[0], takes, existing = HeadGesturePresets.DEFAULTS[0])
        assertEquals(1, refined.scans)
        assertEquals(32.0, refined.peakDegrees, 1e-9)
        assertEquals(HeadGestureAction.NEXT, refined.action)
    }

    @Test
    fun `snap check ignores slow moves but keeps quick flicks`() {
        val light = HeadGestureDetector.Template("light", Vec3(0.0, 0.0, -1.0), 2, triggerDegrees = 10.0, coneDegrees = 45.0)
        val snap = HeadGestureDetector.Params(snapSpeedDegrees = HeadGestureDetector.SNAP_SPEED_DEGREES)
        val slow = bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 2_100L), degrees = 20.0, lengthMs = 950L)
        val quick = bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 1_700L), degrees = 20.0, lengthMs = 450L)
        assertEquals(listOf("light"), run(listOf(light), slow))
        assertEquals(emptyList<String>(), run(listOf(light), slow, snap))
        assertEquals(listOf("light"), run(listOf(light), quick, snap))
    }

    @Test
    fun `a longer move time lets slow double tilts count`() {
        val slow = bumps(HeadMotion.TILT_RIGHT, starts = listOf(1_000L, 3_000L), lengthMs = 1_700L)
        val quick = HeadGestureTiming.params(HeadGestureSettings(moveTime = 0f))
        val unhurried = HeadGestureTiming.params(HeadGestureSettings(moveTime = 1f))
        assertEquals(emptyList<String>(), run(listOf(right), slow, quick))
        assertEquals(listOf(right.id), run(listOf(right), slow, unhurried))
        assertEquals(3_000L, unhurried.maxExcursionMs)
    }

    @Test
    fun `fixture tilts still pass with the snap check on`() {
        val snap = HeadGestureDetector.Params(snapSpeedDegrees = HeadGestureDetector.SNAP_SPEED_DEGREES)
        val templates = listOf(right, left)
        val rightHits = HeadTrackingFixture.labelled("tilt_right_x2").map { run(templates, toHead(it), snap) }
        val leftHits = HeadTrackingFixture.labelled("tilt_left_x2").map { run(templates, toHead(it), snap) }
        assertTrue("right $rightHits", rightHits.count { it == listOf(right.id) } >= 4)
        assertTrue("left $leftHits", leftHits.count { it == listOf(left.id) } >= 4)
        val idle = HeadTrackingFixture.labelled("idle").flatMap { run(templates, toHead(it), snap) }
        assertEquals(emptyList<String>(), idle)
    }

    private fun run(
        templates: List<HeadGestureDetector.Template>,
        samples: List<TimedHead>,
        params: HeadGestureDetector.Params = HeadGestureDetector.Params(),
    ): List<String> {
        val detector = HeadGestureDetector(templates, params)
        val fired = mutableListOf<String>()
        samples.forEach { detector.onSample(it.timeMs, it.head)?.let(fired::add) }
        var now = samples.last().timeMs
        repeat(40) {
            now += 100
            detector.tick(now)?.let(fired::add)
        }
        return fired
    }

    private fun runFixture(templates: List<HeadGestureDetector.Template>, take: HeadTrackingFixture.Take): List<String> =
        run(templates, toHead(take))

    private fun toHead(take: HeadTrackingFixture.Take): List<TimedHead> =
        take.samples.map { TimedHead(it.timeMs, HeadFrame.headOrientation(it.world, HeadFrame.TYPICAL_BUD_TO_HEAD)) }

    /** 11 samples/s: half-sine bumps of [degrees] about the motion's axis, each [lengthMs] long. */
    private fun bumps(
        motion: HeadMotion,
        starts: List<Long>,
        degrees: Double = 28.0,
        lengthMs: Long = 550L,
        restMs: Long = 1_500L,
    ): List<TimedHead> {
        val axis = Vec3(motion.axis.x, motion.axis.y, motion.axis.z)
        val end = starts.last() + lengthMs + restMs
        return (0L..end step 90L).map { t ->
            val active = starts.firstOrNull { t in it..(it + lengthMs) }
            val angle = if (active == null) 0.0 else degrees * sin(PI * (t - active) / lengthMs)
            TimedHead(t, Quaternion.fromAxisAngle(axis, angle.toRadians()))
        }
    }
}
