package com.tanos.inami.playback.session

import androidx.annotation.DrawableRes
import com.tanos.inami.model.NotificationSmallIcon
import com.tanos.inami.playback.R

@DrawableRes
fun NotificationSmallIcon.smallIconRes(): Int = when (this) {
    NotificationSmallIcon.APP -> com.tanos.inami.common.R.drawable.ic_notification_app
    NotificationSmallIcon.HEADPHONES -> R.drawable.ic_notification_headphones
    NotificationSmallIcon.EQUALIZER -> R.drawable.ic_notification_equalizer
    NotificationSmallIcon.ALBUM -> R.drawable.ic_notification_album
    NotificationSmallIcon.PLAY -> R.drawable.ic_notification_play
}
