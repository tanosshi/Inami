package com.tanos.inami.database

/**
 * Version of the audio index definition. Bump it whenever a measurement (loudness, tempo, impact, brightness, density)
 * is computed differently: every song then counts as unmeasured again and is analysed once more, in the background.
 * A change that does not alter the numbers never needs a new database version.
 */
object AudioIndexVersion {
    const val CURRENT = 2
}
