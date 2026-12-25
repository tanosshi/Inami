package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.AiMusicList

internal val AiMusicList.siteName: String
    get() = when (this) {
        AiMusicList.SPOT_AI -> "SpotAI"
        AiMusicList.AIMUSIC_BLOCKLIST -> "aimusic-blocklist"
        AiMusicList.SURASSHU -> "surasshu"
    }

internal val AiMusicList.siteUrl: String
    get() = when (this) {
        AiMusicList.SPOT_AI -> "https://spot-the-ai.com/list/"
        AiMusicList.AIMUSIC_BLOCKLIST -> "https://github.com/mankidev/aimusic-blocklist"
        AiMusicList.SURASSHU -> "https://surasshu.com"
    }
