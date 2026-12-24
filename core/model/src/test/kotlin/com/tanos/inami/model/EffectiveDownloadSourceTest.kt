package com.tanos.inami.model

import com.tanos.inami.model.StreamLikeDownloadSource.SOULSEEK
import com.tanos.inami.model.StreamLikeDownloadSource.YOUTUBE_MUSIC
import org.junit.Assert.assertEquals
import org.junit.Test

class EffectiveDownloadSourceTest {
    @Test
    fun `a saved source steps aside only while its service is off`() {
        fun effective(saved: StreamLikeDownloadSource, soulseek: Boolean, youTube: Boolean) =
            AppSettings(streamLikeDownloadSource = saved, soulseekSearchEnabled = soulseek, streamingEnabled = youTube).effectiveDownloadSource

        assertEquals(SOULSEEK, effective(SOULSEEK, soulseek = true, youTube = true))
        assertEquals(YOUTUBE_MUSIC, effective(SOULSEEK, soulseek = false, youTube = true))
        assertEquals(YOUTUBE_MUSIC, effective(YOUTUBE_MUSIC, soulseek = true, youTube = true))
        assertEquals(SOULSEEK, effective(YOUTUBE_MUSIC, soulseek = true, youTube = false))
        assertEquals(YOUTUBE_MUSIC, effective(YOUTUBE_MUSIC, soulseek = false, youTube = false))
    }
}
