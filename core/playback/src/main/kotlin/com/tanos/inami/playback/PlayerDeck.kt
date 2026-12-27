package com.tanos.inami.playback

import androidx.media3.common.util.UnstableApi

/** Which of the two players the app is showing. Only that one reports, holds audio focus and may use a USB DAC. */
class PlayerRole internal constructor(
    val label: String,
    @Volatile var isPrimary: Boolean,
) {
    private val onPromoted = mutableListOf<() -> Unit>()

    /** What a player skipped telling while it was in the background has to be made up for. */
    internal fun whenPromoted(action: () -> Unit) {
        onPromoted += action
    }

    internal fun promote() {
        isPrimary = true
        onPromoted.forEach { it() }
    }
}

/**
 * The two players a crossfade needs. The one that fades in stays and becomes the player; the other one waits for the
 * next fade. The second is only built once a crossfade comes up.
 */
@UnstableApi
internal class PlayerDeck(
    private val create: (PlayerRole) -> InamiPlayer,
    private val setUp: (InamiPlayer) -> Unit,
) {
    var active: InamiPlayer = create(PlayerRole("A", isPrimary = true))
        private set
    var spare: InamiPlayer? = null
        private set

    /** Stays the same whichever player is active. */
    val player = SwitchablePlayer(active.exoPlayer)

    val all: List<InamiPlayer> get() = listOfNotNull(active, spare)

    var handleAudioFocus = true
        set(value) {
            field = value
            active.exoPlayer.setAudioAttributes(MusicAudioAttributes, value)
        }

    fun requireSpare(): InamiPlayer = spare ?: run {
        val label = if (active.role.label == "A") "B" else "A"
        create(PlayerRole(label, isPrimary = false)).also {
            spare = it
            setUp(it)
        }
    }

    fun promoteSpare() {
        val next = spare ?: return
        val previous = active
        active = next
        spare = previous
        previous.role.isPrimary = false
        next.role.promote()
        player.switchTo(next.exoPlayer)
        // The new one asks first, so there is no moment without audio focus.
        next.exoPlayer.setAudioAttributes(MusicAudioAttributes, handleAudioFocus)
        next.exoPlayer.setHandleAudioBecomingNoisy(true)
        previous.exoPlayer.setAudioAttributes(MusicAudioAttributes, false)
        previous.exoPlayer.setHandleAudioBecomingNoisy(false)
    }

    fun releaseSpare() {
        spare?.release()
        spare = null
    }

    fun release() {
        releaseSpare()
        active.release()
    }
}
