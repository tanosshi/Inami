package com.tanos.inami.ambience

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.tanos.inami.model.AmbienceSound
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Launcher shortcuts for the last few Ambience sounds, most recent first. Each opens the quick panel already playing,
 * which also lets Android start the playback service from a cold process.
 */
@Singleton
class AmbienceShortcuts @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** Rain waits on the launcher from the first start on, so the sounds can be found before one was ever played. */
    fun offerFirst() {
        runCatching {
            if (published().isEmpty()) ShortcutManagerCompat.addDynamicShortcuts(context, listOf(shortcut(0, AmbienceSound.RAIN)))
        }
    }

    internal fun record(sound: AmbienceSound) {
        runCatching {
            val current = published()
            if (current.firstOrNull() != sound) {
                val recent = (listOf(sound) + current).distinct().take(MAX_SHORTCUTS)
                val dropped = current.filterNot(recent::contains).map(::idOf)
                if (dropped.isNotEmpty()) ShortcutManagerCompat.removeDynamicShortcuts(context, dropped)
                ShortcutManagerCompat.addDynamicShortcuts(context, recent.mapIndexed(::shortcut))
            }
            ShortcutManagerCompat.reportShortcutUsed(context, idOf(sound))
        }
    }

    private fun published(): List<AmbienceSound> =
        ShortcutManagerCompat.getDynamicShortcuts(context)
            .filter { it.id.startsWith(ID_PREFIX) }
            .sortedBy(ShortcutInfoCompat::getRank)
            .mapNotNull { info -> AmbienceSound.entries.firstOrNull { idOf(it) == info.id } }

    private fun shortcut(rank: Int, sound: AmbienceSound): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, idOf(sound))
            .setShortLabel(sound.label)
            .setLongLabel("${sound.label} ambience")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_ambience))
            .setIntent(AmbienceIntents.playSoundIntent(context, sound))
            .setRank(FIRST_RANK + rank)
            .build()

    private fun idOf(sound: AmbienceSound) = ID_PREFIX + sound.name

    private companion object {
        const val ID_PREFIX = "ambience_"
        /** Launchers show four; search and shuffle come first. */
        const val MAX_SHORTCUTS = 2
        const val FIRST_RANK = 2
    }
}
