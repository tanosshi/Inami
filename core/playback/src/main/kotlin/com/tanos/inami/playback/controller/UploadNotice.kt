package com.tanos.inami.playback.controller

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.playback.queue.MediaItemMapper

/** Says once per start of a song that its upload differs, also when its link is replaced while it plays. */
@UnstableApi
internal class UploadNotice {
    private var saidForMediaId: String? = null

    fun next(item: MediaItem): String? {
        if (item.mediaId == saidForMediaId) return null
        val notice = MediaItemMapper.noticeOf(item)
        saidForMediaId = item.mediaId.takeIf { notice != null }
        return notice
    }
}
