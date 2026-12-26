package com.tanos.inami.playback

import android.app.ActivityManager.RunningAppProcessInfo
import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayOnHeadphonesTest {
    private fun may(
        paused: Boolean = true,
        mode: Int = AudioManager.MODE_NORMAL,
        otherSound: Boolean = false,
        importance: Int = RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE,
    ) = mayPlayOnConnect(paused, mode, otherSound, importance)

    @Test
    fun `goes on with a paused song`() {
        assertTrue(may())
        assertTrue(may(importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND))
    }

    @Test
    fun `stays quiet when it would disturb or cannot last`() {
        assertFalse(may(paused = false))
        assertFalse(may(mode = AudioManager.MODE_IN_CALL))
        assertFalse(may(mode = AudioManager.MODE_RINGTONE))
        assertFalse(may(otherSound = true))
        assertFalse(may(importance = RunningAppProcessInfo.IMPORTANCE_CACHED))
    }
}
