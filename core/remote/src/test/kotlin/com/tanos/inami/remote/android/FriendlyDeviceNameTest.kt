package com.tanos.inami.remote.android

import org.junit.Assert.assertEquals
import org.junit.Test

class FriendlyDeviceNameTest {

    @Test
    fun samsungModelCodesBecomeMarketingNames() {
        assertEquals("Samsung S24+", FriendlyDeviceName.of("samsung", "SM-S926B"))
        assertEquals("Samsung S24 Ultra", FriendlyDeviceName.of("samsung", "SM-S928U1"))
        assertEquals("Samsung Z Fold6", FriendlyDeviceName.of("samsung", "SM-F956B"))
    }

    @Test
    fun unknownCodesAndOtherMakersStayReadable() {
        assertEquals("Samsung SM-X999", FriendlyDeviceName.of("samsung", "SM-X999"))
        assertEquals("Google Pixel 9 Pro", FriendlyDeviceName.of("Google", "Pixel 9 Pro"))
        assertEquals("OnePlus 12", FriendlyDeviceName.of("OnePlus", "OnePlus 12"))
        assertEquals("Android", FriendlyDeviceName.of("", " "))
    }

    @Test
    fun rawNameMatchesTheOldDefault() {
        assertEquals("Samsung SM-S926B", FriendlyDeviceName.raw("samsung", "SM-S926B"))
    }
}
