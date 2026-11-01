package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.BudSide
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.playback.headgesture.BudFits.toStored
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudFitsTest {

    private fun uprightGravityInBud(fit: Quaternion): Vec3 = fit.conjugate().rotate(BudsWorldFrame.UP)

    @Test
    fun `mirrored fit predicts the other bud's gravity from the phone log`() {
        // Upright gravity in the bud frame: PC recording (one bud) and the phone log of 2026-11-01 (the other bud).
        val recorded = Vec3(-0.23, -0.74, 0.63)
        val otherBud = Vec3(-0.30, -0.75, -0.60)
        val fit = HeadFrame.TYPICAL_BUD_TO_HEAD
        assertTrue(angleBetween(uprightGravityInBud(fit), recorded).toDegrees() < 10)
        assertTrue(angleBetween(uprightGravityInBud(BudFits.mirror(fit)), otherBud).toDegrees() < 10)
        assertTrue(angleBetween(uprightGravityInBud(fit), otherBud).toDegrees() > 60)
    }

    @Test
    fun `a sync from before sides were tracked is matched to the streaming bud by gravity`() {
        val settings = HeadGestureSettings(budToHead = HeadFrame.TYPICAL_BUD_TO_HEAD.toStored())
        val onOtherBud = BudFits.resolve(settings, BudSide.RIGHT, gravityInBud = Vec3(-0.30, -0.75, -0.60))
        val onSameBud = BudFits.resolve(settings, BudSide.RIGHT, gravityInBud = Vec3(-0.23, -0.74, 0.63))
        assertEquals(0.0, angleBetween(onOtherBud.budToHead, BudFits.mirror(HeadFrame.TYPICAL_BUD_TO_HEAD)).toDegrees(), 1e-6)
        assertEquals(0.0, angleBetween(onSameBud.budToHead, HeadFrame.TYPICAL_BUD_TO_HEAD).toDegrees(), 1e-6)
        assertEquals(FitSource.UNSURE, onOtherBud.source)
    }

    @Test
    fun `mirroring twice gives the fit back`() {
        val fit = Quaternion.fromAxisAngle(Vec3(0.3, -0.8, 0.5), 2.1)
        assertEquals(0.0, angleBetween(fit, BudFits.mirror(BudFits.mirror(fit))).toDegrees(), 1e-6)
    }

    @Test
    fun `each bud keeps its own sync and the other falls back to the mirror`() {
        val left = Quaternion.fromAxisAngle(Vec3(0.1, 0.9, 0.2), 1.3)
        val settings = BudFits.store(HeadGestureSettings(), BudSide.LEFT, left)
        val onLeft = BudFits.resolve(settings, BudSide.LEFT)
        val onRight = BudFits.resolve(settings, BudSide.RIGHT)
        assertTrue(onLeft.synced)
        assertFalse(onRight.synced)
        assertEquals(0.0, angleBetween(onRight.budToHead, BudFits.mirror(left)).toDegrees(), 1e-6)
        assertEquals(left.toStored(), settings.budToHead)
    }
}
