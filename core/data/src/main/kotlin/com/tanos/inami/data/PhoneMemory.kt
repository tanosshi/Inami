package com.tanos.inami.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext

/** Questions Inami asks by itself, each of them once. */
enum class PhoneQuestion { GALAXY_BUDS, USB_DAC, COVERS }

/** Things that are true for this phone only, so they stay out of settings, backup files and Android's own backup. */
@Singleton
class PhoneMemory @Inject constructor(
    @ApplicationContext context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val writes = MutableStateFlow(0)

    /** When a backup file was last written from here; null when there was none. */
    val lastBackupAtMs: Flow<Long?> = remembered { getLong(LAST_BACKUP, 0L).takeIf { it > 0L } }

    /** When a scan last went through the music on this phone; null when that was before Inami kept track. */
    val lastScanAtMs: Flow<Long?> = remembered { getLong(LAST_SCAN, 0L).takeIf { it > 0L } }

    val galaxyBudsSeen: Flow<Boolean> = remembered { getBoolean(GALAXY_BUDS, false) }

    val backupReminder: Flow<Boolean> = remembered { getBoolean(BACKUP_REMINDER, false) }

    /** The latest backup sent online from here, also after it expired. */
    val onlineCopy: Flow<OnlineCopy?> =
        remembered { getString(ONLINE_COPY, null)?.let { link -> OnlineCopy(link, getLong(ONLINE_COPY_EXPIRES, 0L)) } }

    val asked: Flow<Set<PhoneQuestion>> =
        remembered { PhoneQuestion.entries.filterTo(mutableSetOf()) { getBoolean(ASKED + it.name, false) } }

    /** Remembers the first call as the moment Inami was first used. */
    suspend fun firstUsedAtMs(): Long = withContext(ioDispatcher) {
        prefs.getLong(FIRST_USED, 0L).takeIf { it > 0L }
            ?: System.currentTimeMillis().also { now -> prefs.edit { putLong(FIRST_USED, now) } }
    }

    fun markAsked(question: PhoneQuestion) = write { putBoolean(ASKED + question.name, true) }

    fun wroteBackup(atMs: Long = System.currentTimeMillis()) = write { putLong(LAST_BACKUP, atMs) }

    fun sentOnlineCopy(copy: OnlineCopy) = write {
        putString(ONLINE_COPY, copy.link)
        putLong(ONLINE_COPY_EXPIRES, copy.expiresAtMs)
    }

    fun scannedLibrary(atMs: Long = System.currentTimeMillis()) = write { putLong(LAST_SCAN, atMs) }

    fun remindOfBackups(on: Boolean) = write { putBoolean(BACKUP_REMINDER, on) }

    fun sawGalaxyBuds() = write { putBoolean(GALAXY_BUDS, true) }

    private fun write(change: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = change)
        writes.update { it + 1 }
    }

    private fun <T> remembered(read: SharedPreferences.() -> T): Flow<T> =
        writes.map { prefs.read() }.distinctUntilChanged().flowOn(ioDispatcher)

    private companion object {
        const val PREFERENCES = "this_phone"
        const val LAST_BACKUP = "last_backup_at"
        const val ONLINE_COPY = "online_copy"
        const val ONLINE_COPY_EXPIRES = "online_copy_expires_at"
        const val LAST_SCAN = "last_scan_at"
        const val BACKUP_REMINDER = "backup_reminder"
        const val GALAXY_BUDS = "galaxy_buds_seen"
        const val ASKED = "asked_"
        const val FIRST_USED = "first_used_at"
    }
}
