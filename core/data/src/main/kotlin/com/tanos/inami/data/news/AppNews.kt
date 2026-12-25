package com.tanos.inami.data.news

import android.content.Context
import androidx.core.content.edit
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.compareVersions
import com.tanos.inami.model.ReleaseNotes
import com.tanos.inami.model.SaverTopic
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Remembers which version the person has read about and which newer one they were told about. Kept out of settings and
 * backups: a restored phone would otherwise show old news.
 */
@Singleton
class AppNews internal constructor(
    context: Context,
    private val installed: InstalledRelease,
    private val updates: AppUpdateRepository?,
    private val settings: SettingsRepository,
    scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val now: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        installed: InstalledRelease,
        updates: Optional<AppUpdateRepository>,
        settings: SettingsRepository,
        @ApplicationScope scope: CoroutineScope,
        @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
    ) : this(context, installed, updates.orElse(null), settings, scope, ioDispatcher, System::currentTimeMillis)

    private val prefs by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val json = Json { ignoreUnknownKeys = true }
    private val checking = Mutex()
    private val _update = MutableStateFlow<AppUpdateCheck.Available?>(null)

    /** The newest version found so far, as long as it isn't installed yet. */
    val update: StateFlow<AppUpdateCheck.Available?> = _update.asStateFlow()

    init {
        scope.launch(ioDispatcher) { savedUpdate()?.let { saved -> _update.compareAndSet(null, saved) } }
    }

    /** Someone setting Inami up has nothing to catch up on. */
    suspend fun startFresh() = withContext(ioDispatcher) {
        prefs.edit {
            putInt(KEY_READ, installed.versionCode)
            putLong(KEY_FRESH_AT, now())
        }
    }

    /** Notes of every version installed since the last visit, newest first. Empty for a new phone or without notes. */
    suspend fun unreadNotes(): List<ReleaseNotes> = withContext(ioDispatcher) {
        val current = installed.versionCode
        val read = prefs.getInt(KEY_READ, UNKNOWN)
        when {
            read == current -> emptyList()
            read == UNKNOWN && !installed.replacedAnOlderOne() -> {
                startFresh()
                emptyList()
            }
            else -> {
                val since = if (read == UNKNOWN) current - 1 else read
                installed.notes().filter { (code, _) -> code > since }.map { (_, notes) -> notes }
                    .also { if (it.isEmpty()) markNotesRead() }
            }
        }
    }

    suspend fun markNotesRead() = withContext(ioDispatcher) { prefs.edit { putInt(KEY_READ, installed.versionCode) } }

    suspend fun allNotes(): List<ReleaseNotes> = withContext(ioDispatcher) { installed.notes().map { (_, notes) -> notes } }

    /** Asks for the newest version because the person wants to know. */
    suspend fun check(): Result<AppUpdateCheck> = checking.withLock {
        updates?.checkForUpdate()?.onSuccess { found -> withContext(ioDispatcher) { remember(found) } }
            ?: Result.success(AppUpdateCheck.NoReleases)
    }

    /** At most once a day and without a word when it fails; the switch in About, offline mode and Data saver stop it. */
    suspend fun checkQuietly() {
        if (updates == null) return
        val current = settings.observeSettings().first()
        if (!current.automaticUpdateCheck || current.networking.isOffline || current.networking.holdsBack(SaverTopic.UPDATES)) return
        val last = withContext(ioDispatcher) { prefs.getLong(KEY_CHECKED_AT, 0L) }
        if (now() - last in 0 until CHECK_EVERY) return
        check()
    }

    /** The version to tell the person about in this opening, or null when they know, said no, or only just installed Inami. */
    suspend fun updateToOffer(): AppUpdateCheck.Available? = withContext(ioDispatcher) {
        val found = _update.value ?: savedUpdate() ?: return@withContext null
        val time = now()
        val told = prefs.getString(KEY_TOLD, null) == found.version
        found.takeUnless {
            !settings.observeSettings().first().automaticUpdateCheck ||
                time - prefs.getLong(KEY_FRESH_AT, 0L) in 0 until QUIET_AFTER_INSTALL ||
                prefs.getString(KEY_SKIPPED, null) == found.version ||
                told && time < prefs.getLong(KEY_TELL_AGAIN_AT, 0L) ||
                told && found.notes?.important == null && prefs.getInt(KEY_TOLD_TIMES, 0) >= MAX_TIMES
        }
    }

    /** Called when the sheet appears, so leaving it in any way counts as "Later". */
    suspend fun markOffered(update: AppUpdateCheck.Available) = withContext(ioDispatcher) {
        val again = prefs.getString(KEY_TOLD, null) == update.version
        prefs.edit {
            putString(KEY_TOLD, update.version)
            putInt(KEY_TOLD_TIMES, if (again) prefs.getInt(KEY_TOLD_TIMES, 0) + 1 else 1)
            putLong(KEY_TELL_AGAIN_AT, now() + if (update.notes?.important != null) IMPORTANT_AGAIN_AFTER else AGAIN_AFTER)
        }
    }

    suspend fun skip(update: AppUpdateCheck.Available) = withContext(ioDispatcher) {
        prefs.edit { putString(KEY_SKIPPED, update.version) }
    }

    private fun remember(found: AppUpdateCheck) {
        val available = found as? AppUpdateCheck.Available
        _update.value = available
        prefs.edit {
            putLong(KEY_CHECKED_AT, now())
            putString(KEY_FOUND, available?.let { json.encodeToString(AppUpdateCheck.Available.serializer(), it) })
        }
    }

    private fun savedUpdate(): AppUpdateCheck.Available? = prefs.getString(KEY_FOUND, null)
        ?.let { saved -> runCatching { json.decodeFromString(AppUpdateCheck.Available.serializer(), saved) }.getOrNull() }
        ?.takeIf { compareVersions(it.version, installed.version) > 0 }

    companion object {
        /** Named in backup_rules.xml and data_extraction_rules.xml. */
        const val PREFERENCES = "app_news"

        private const val UNKNOWN = -1
        private const val MAX_TIMES = 2
        private const val KEY_READ = "read_version_code"
        private const val KEY_FRESH_AT = "fresh_at"
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_FOUND = "found"
        private const val KEY_TOLD = "told_version"
        private const val KEY_TOLD_TIMES = "told_times"
        private const val KEY_TELL_AGAIN_AT = "tell_again_at"
        private const val KEY_SKIPPED = "skipped_version"
        private val CHECK_EVERY = 1.days.inWholeMilliseconds
        private val AGAIN_AFTER = 7.days.inWholeMilliseconds
        private val IMPORTANT_AGAIN_AFTER = 1.days.inWholeMilliseconds
        private val QUIET_AFTER_INSTALL = 1.minutes.inWholeMilliseconds
    }
}
