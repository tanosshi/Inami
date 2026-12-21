package com.tanos.inami.data.impl

import kotlinx.coroutines.channels.BufferOverflow
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.FolderGrantHolder
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.SettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class FolderInspector @Inject constructor(@ApplicationContext private val context: Context) {
    fun problemWith(treeUri: String?): DownloadFolderProblem? {
        if (treeUri.isNullOrBlank()) return DownloadFolderProblem.NOT_CHOSEN
        return try {
            val folder = DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) ?: return DownloadFolderProblem.NO_ACCESS
            when {
                context.checkCallingOrSelfUriPermission(folder.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) !=
                    PackageManager.PERMISSION_GRANTED -> DownloadFolderProblem.NO_ACCESS
                !folder.canWrite() -> DownloadFolderProblem.MISSING
                else -> null
            }
        } catch (error: Exception) {
            Log.w(TAG, "The download folder could not be checked", error)
            DownloadFolderProblem.NO_ACCESS
        }
    }

    fun keepAccess(treeUri: String) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { Log.w(TAG, "Access to the download folder could not be kept", it) }
    }

    private companion object {
        const val TAG = "DownloadFolder"
    }
}

@Singleton
internal class DownloadFolderAccessImpl @Inject constructor(
    private val inspector: FolderInspector,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : DownloadFolderAccess {
    private val _problem = MutableStateFlow<DownloadFolderProblem?>(null)
    override val problem: StateFlow<DownloadFolderProblem?> = _problem.asStateFlow()

    // Replayed, because the download queue may be created only after the folder was chosen.
    private val _restored = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val restored: Flow<Unit> = _restored.asSharedFlow()

    private val checking = Mutex()

    init {
        appScope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { it.downloadTreeUri }.distinctUntilChanged().collect { check() }
        }
    }

    override suspend fun check(): DownloadFolderProblem? = withContext(ioDispatcher) {
        checking.withLock {
            val now = inspector.problemWith(chosenFolder())
            val before = _problem.value
            _problem.value = now
            if (before != null && now == null) _restored.tryEmit(Unit)
            now
        }
    }

    override suspend fun usableFolder(preferred: String?): String? = withContext(ioDispatcher) {
        if (!preferred.isNullOrBlank() && inspector.problemWith(preferred) == null) {
            if (_problem.value != null) check()
            return@withContext preferred
        }
        if (check() == null) chosenFolder() else null
    }

    override suspend fun choose(treeUri: String) = withContext(ioDispatcher) {
        inspector.keepAccess(treeUri)
        settingsRepository.setDownloadTreeUri(treeUri)
        val alreadyFine = _problem.value == null
        // A folder that only refused single files never counted as a problem; picking one is still a fresh start.
        if (check() == null && alreadyFine) _restored.tryEmit(Unit)
    }

    override suspend fun restoreFromBackup(treeUri: String?) = withContext(ioDispatcher) {
        if (inspector.problemWith(treeUri) == null || inspector.problemWith(chosenFolder()) != null) {
            settingsRepository.setDownloadTreeUri(treeUri)
        }
    }

    private suspend fun chosenFolder(): String? = settingsRepository.observeSettings().first().downloadTreeUri
}

/** One picked folder can serve the library, downloads and sharing; Android's grant goes only when none is left. */
@Singleton
class FolderGrants @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val settingsStore: SettingsDataStore,
    private val holders: Set<@JvmSuppressWildcards FolderGrantHolder>,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** Call after the owner dropped [treeUri]. */
    suspend fun releaseIfUnused(treeUri: String) = withContext(ioDispatcher) {
        val used = settingsRepository.observeSettings().first().downloadTreeUri == treeUri ||
            treeUri in settingsStore.safTrees.first() ||
            holders.any { it.holdsFolder(treeUri) }
        if (used) return@withContext
        val uri = Uri.parse(treeUri)
        val grant = context.contentResolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return@withContext
        val flags = (if (grant.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
            (if (grant.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        try {
            context.contentResolver.releasePersistableUriPermission(uri, flags)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("FolderGrants", "Folder access could not be released", error)
        }
    }
}
