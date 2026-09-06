package com.tanos.inami.data

/** Owns the two native players used for playback and gapless/crossfade preparation. */
internal class DesktopPlayerPool<T : Any>(
    private val createPlayer: () -> T,
    private val releasePlayer: (T) -> Unit,
    private val releaseFactory: () -> Unit = {},
) : AutoCloseable {
    @Volatile var activePlayer: T? = createPlayer()
        private set
    @Volatile var standbyPlayer: T? = null
        private set
    private var closed = false

    @Synchronized
    fun swapPlayers() {
        if (closed) return
        val previous = activePlayer
        activePlayer = standbyPlayer
        standbyPlayer = previous
    }

    @Synchronized
    fun getOrCreateStandby(): T? {
        if (closed) return null
        if (standbyPlayer == null) {
            standbyPlayer = createPlayer()
        }
        return standbyPlayer
    }

    @Synchronized
    fun releaseStandby() {
        val previous = standbyPlayer
        standbyPlayer = null
        previous?.let(releasePlayer)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        val active = activePlayer
        val standby = standbyPlayer
        // Callbacks must see detached players while native stop/release is in progress.
        activePlayer = null
        standbyPlayer = null
        try {
            try {
                standby?.let(releasePlayer)
            } finally {
                active?.let(releasePlayer)
            }
        } finally {
            releaseFactory()
        }
    }
}
