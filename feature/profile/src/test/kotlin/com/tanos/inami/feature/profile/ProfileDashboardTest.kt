package com.tanos.inami.feature.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileDashboardTest {
    @Test
    fun `logged in profile defaults to Last fm`() {
        assertEquals(ProfileMode.LAST_FM, initialProfileMode(isLastFmLoggedIn = true))
    }

    @Test
    fun `logged out profile defaults to Inami`() {
        assertEquals(ProfileMode.INAMI, initialProfileMode(isLastFmLoggedIn = false))
    }
}
