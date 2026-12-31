package com.tanos.inami.data.scan

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.impl.FavoritesRepositoryImpl
import com.tanos.inami.data.internal.BackupSongMatcher
import com.tanos.inami.data.internal.MediaStoreChangeTracker
import com.tanos.inami.database.AwaySongs
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongAddress
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.bringSongsBack
import com.tanos.inami.database.putPhoneSongsAway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps playlists, likes and plays with their songs when Android copies Inami's data to another phone, where the
 * same files have other numbers. See [AwaySongs]. Songs in picked folders keep theirs, which come from their address.
 */
@Singleton
internal class PhoneChange @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: InamiDatabase,
    private val favorites: FavoritesRepositoryImpl,
    private val changes: MediaStoreChangeTracker,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    // Travels with the database, unlike PhoneMemory.
    private val prefs by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val songDao get() = database.songDao()
    private val lock = Mutex()

    @Volatile
    private var settled = false

    /** Has to be done before a scan or anything else compares the library with the files on this phone. */
    suspend fun settle() {
        if (settled) return
        withContext(ioDispatcher) {
            lock.withLock {
                if (!settled) putAwayAfterMove()
                settled = true
            }
        }
    }

    private suspend fun putAwayAfterMove() {
        val phone = phoneMark() ?: return
        val known = prefs.getString(KEY_PHONE, null)
        val unfinished = prefs.getLong(KEY_UNFINISHED, 0L)
        if (known == phone && unfinished == 0L) return
        val cameFromElsewhere = if (known == null) isFirstStartAfterInstall() else known != phone
        if (unfinished > 0L || cameFromElsewhere && songDao.highestId(1, AwaySongs.FIRST_ID) != null) {
            val start = unfinished.takeIf { it > 0L } ?: freeRange()
            // Both steps skip what has moved, so the next start can finish them with the same numbers.
            prefs.edit(commit = true) { putLong(KEY_UNFINISHED, start) }
            database.putPhoneSongsAway(start)
            favorites.renumber { if (AwaySongs.isPhoneFile(it)) it + start else it }
            changes.forget()
            Log.i(TAG, "The library comes from another phone; its songs wait for the first scan")
        }
        prefs.edit(commit = true) {
            putString(KEY_PHONE, phone)
            remove(KEY_UNFINISHED)
        }
    }

    /** Finds the songs that are away among the files of a scan. Only files the library doesn't have yet count. */
    suspend fun recognize(items: List<RawScanItem>) {
        val away = songDao.getByUriRange(AwaySongs.URI_LOW, AwaySongs.URI_HIGH)
        if (away.isEmpty()) return
        val known = items.map { it.id }.chunked(QUERY_SIZE).flatMapTo(HashSet()) { ids -> songDao.getByIds(ids).map { it.id } }
        val files = items.filter { it.id !in known }.sortedBy { it.id < 0 }.map(RawScanItem::toEntity)
        if (files.isEmpty()) return
        // Songs in the recycling bin come last: a copy that is still in use goes first.
        val places = placesOf(away.sortedBy { it.dateDeletedSec != null }, files)
        if (places.isEmpty()) return
        // Likes first: when the app closes in between, the next scan finds the same places again.
        favorites.renumber { places[it]?.id ?: it }
        database.bringSongsBack(places)
        Log.i(TAG, "Found ${places.size} of ${away.size} songs from the other phone")
    }

    private fun placesOf(away: List<SongEntity>, files: List<SongEntity>): Map<Long, SongAddress> {
        val places = HashMap<Long, SongAddress>()
        val taken = HashSet<Long>()
        fun place(song: SongEntity, file: SongEntity) {
            if (taken.add(file.id)) places[song.id] = SongAddress(file.id, file.mediaUri)
        }
        // A copied file has the same name and size, which also tells apart the many called "01 - Intro.flac".
        val exact = files.filter { it.sizeBytes > 0 }.groupBy(::fileKey)
        away.forEach { song -> exact[fileKey(song)]?.firstOrNull { it.id !in taken }?.let { place(song, it) } }

        val rest = away.filter { it.id !in places }
        val left = files.filter { it.id !in taken }.associateBy { it.id }
        val matcher = BackupSongMatcher(left.values.toList(), rest.map { BackupSongMatcher.refOf(it) })
        rest.forEach { song -> matcher.resolve(song.mediaUri)?.let { left[it] }?.let { place(song, it) } }
        return places
    }

    private fun fileKey(song: SongEntity) = song.displayName.lowercase() to song.sizeBytes

    private suspend fun freeRange(): Long {
        val highest = songDao.highestId(AwaySongs.FIRST_ID, AwaySongs.END_ID) ?: return AwaySongs.FIRST_ID
        val used = (highest - AwaySongs.FIRST_ID) / AwaySongs.PHONE_RANGE
        return AwaySongs.FIRST_ID + (used + 1) * AwaySongs.PHONE_RANGE
    }

    /** Only a mark to compare with; Android gives every app and phone another number. */
    @SuppressLint("HardwareIds")
    private fun phoneMark(): String? = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf(String::isNotBlank)
        ?.let { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()) }
        ?.joinToString("") { "%02x".format(it) }

    /** Versions that didn't leave a mark: songs in an app that was installed just now came with Android's copy. */
    private fun isFirstStartAfterInstall(): Boolean = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }
    }.getOrDefault(false)

    private companion object {
        const val TAG = "PhoneChange"
        const val PREFERENCES = "library_phone"
        const val KEY_PHONE = "phone"
        const val KEY_UNFINISHED = "unfinished_start"
        const val QUERY_SIZE = 500
    }
}
