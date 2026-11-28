package com.tanos.inami.playback.session

import android.app.PendingIntent
import android.content.Context
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList

/** Default Media3 notification, with a choosable small icon and button PendingIntents created once per session. */
@UnstableApi
internal class CachingNotificationProvider(
    private val context: Context,
    initialSmallIcon: Int = com.tanos.inami.model.NotificationSmallIcon.APP.smallIconRes(),
) : MediaNotification.Provider {
    @Volatile private var smallIconRes: Int = initialSmallIcon
    @Volatile private var delegate: DefaultMediaNotificationProvider? = null
    private var factory: CachingActionFactory? = null

    /** Takes effect on the next notification build; the service asks Media3 to refresh right after. */
    fun setSmallIcon(@DrawableRes iconRes: Int) {
        if (iconRes == smallIconRes) return
        smallIconRes = iconRes
        delegate = null
    }

    private fun delegate(): DefaultMediaNotificationProvider =
        delegate ?: DefaultMediaNotificationProvider.Builder(context)
            .build()
            .apply { setSmallIcon(smallIconRes) }
            .also { delegate = it }

    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val caching = factory?.takeIf { it.base === actionFactory }
            ?: CachingActionFactory(actionFactory, context).also { factory = it }
        return delegate().createNotification(mediaSession, mediaButtonPreferences, caching, onNotificationChangedCallback)
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        delegate().handleCustomCommand(session, action, extras)
}

@UnstableApi
private class CachingActionFactory(
    val base: MediaNotification.ActionFactory,
    private val context: Context,
) : MediaNotification.ActionFactory {
    private var session: MediaSession? = null
    private val mediaIntents = HashMap<Long, PendingIntent>()
    private val customIntents = HashMap<String, PendingIntent>()
    private var dismissalIntent: PendingIntent? = null

    private fun useSession(mediaSession: MediaSession) {
        if (mediaSession === session) return
        session = mediaSession
        mediaIntents.clear()
        customIntents.clear()
        dismissalIntent = null
    }

    override fun createMediaAction(
        mediaSession: MediaSession,
        icon: IconCompat,
        title: CharSequence,
        command: Int,
    ): NotificationCompat.Action =
        NotificationCompat.Action(icon, title, createMediaActionPendingIntent(mediaSession, command.toLong()))

    override fun createMediaActionPendingIntent(mediaSession: MediaSession, command: Long): PendingIntent {
        useSession(mediaSession)
        return mediaIntents.getOrPut(command) { base.createMediaActionPendingIntent(mediaSession, command) }
    }

    override fun createCustomAction(
        mediaSession: MediaSession,
        icon: IconCompat,
        title: CharSequence,
        customAction: String,
        extras: Bundle,
    ): NotificationCompat.Action {
        if (!extras.isEmpty) return base.createCustomAction(mediaSession, icon, title, customAction, extras)
        useSession(mediaSession)
        val intent = customIntents[customAction]
            ?: base.createCustomAction(mediaSession, icon, title, customAction, extras).actionIntent
                ?.also { customIntents[customAction] = it }
        return NotificationCompat.Action(icon, title, intent)
    }

    override fun createCustomActionFromCustomCommandButton(
        mediaSession: MediaSession,
        customCommandButton: CommandButton,
    ): NotificationCompat.Action {
        val command = customCommandButton.sessionCommand
        if (command == null || command.commandCode != SessionCommand.COMMAND_CODE_CUSTOM) {
            return base.createCustomActionFromCustomCommandButton(mediaSession, customCommandButton)
        }
        return createCustomAction(
            mediaSession,
            IconCompat.createWithResource(context, customCommandButton.iconResId),
            customCommandButton.displayName,
            command.customAction,
            command.customExtras,
        )
    }

    override fun createNotificationDismissalIntent(mediaSession: MediaSession): PendingIntent {
        useSession(mediaSession)
        return dismissalIntent ?: base.createNotificationDismissalIntent(mediaSession).also { dismissalIntent = it }
    }
}
