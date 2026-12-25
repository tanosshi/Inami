package com.tanos.inami.data.onlinecopy

import android.content.Context
import android.net.Uri
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.OnlineCopy
import com.tanos.inami.data.OnlineCopyException
import com.tanos.inami.data.OnlineCopyLifetime
import com.tanos.inami.data.OnlineCopyProblem
import com.tanos.inami.data.OnlineCopyRepository
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.WrongPassphraseException
import com.tanos.inami.network.http.ConnectivityMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext

@Singleton
internal class OnlineCopyRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sync: SyncRepository,
    private val hosts: OnlineCopyHosts,
    private val phone: PhoneMemory,
    private val settings: SettingsRepository,
    private val connectivity: ConnectivityMonitor,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : OnlineCopyRepository {

    /** Kept while the password is being guessed, so a typo doesn't download everything again. */
    @Volatile
    private var downloaded: Downloaded? = null

    private val received get() = File(context.cacheDir, "received-copy.json")

    @OptIn(ExperimentalCoroutinesApi::class)
    override val sent: Flow<OnlineCopy?> = phone.onlineCopy.transformLatest { copy ->
        val left = (copy?.expiresAtMs ?: 0L) - System.currentTimeMillis()
        if (left > 0L) {
            emit(copy)
            delay(left)
        }
        emit(null)
    }

    override suspend fun send(
        selection: BackupExportSelection,
        password: CharArray,
        lifetime: OnlineCopyLifetime,
    ): OnlineCopy = explained {
        checkOnline()
        val backup = when (val result = sync.backupText(selection)) {
            is InamiResult.Success -> result.data
            is InamiResult.Error -> throw OnlineCopyException(OnlineCopyProblem.FAILED, result.throwable)
            InamiResult.Loading -> throw OnlineCopyException(OnlineCopyProblem.FAILED)
        }
        val locked = OnlineCopyFormat.lock(backup, password)
        if (locked.size > OnlineCopyHosts.MAX_COPY_BYTES) throw OnlineCopyException(OnlineCopyProblem.TOO_BIG)
        // Counted from before the upload, so the time shown is never later than the real one.
        val startedAtMs = System.currentTimeMillis()
        val uploaded = hosts.upload(locked, lifetime)
        OnlineCopy(uploaded.link, startedAtMs + TimeUnit.HOURS.toMillis(uploaded.hours.toLong())).also(phone::sentOnlineCopy)
    }

    override suspend fun receive(text: String, password: CharArray): String = explained {
        val link = OnlineCopyHosts.findLink(text) ?: throw OnlineCopyException(OnlineCopyProblem.NOT_A_LINK)
        val bytes = downloaded?.takeIf { it.link == link }?.bytes ?: run {
            checkOnline()
            hosts.download(link).also { downloaded = Downloaded(link, it) }
        }
        val backup = OnlineCopyFormat.unlock(bytes, password) ?: throw OnlineCopyException(OnlineCopyProblem.NOT_A_COPY)
        received.writeText(backup)
        downloaded = null
        Uri.fromFile(received).toString()
    }

    override suspend fun discardReceived() {
        downloaded = null
        withContext(ioDispatcher) { received.delete() }
    }

    private suspend fun checkOnline() {
        if (settings.observeSettings().first().networking.isOffline) throw OnlineCopyException(OnlineCopyProblem.OFFLINE_MODE)
        if (!connectivity.isConnected.value) throw OnlineCopyException(OnlineCopyProblem.NO_INTERNET)
    }

    private suspend fun <T> explained(block: suspend () -> T): T = withContext(ioDispatcher) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (explained: OnlineCopyException) {
            throw explained
        } catch (_: WrongPassphraseException) {
            throw OnlineCopyException(OnlineCopyProblem.WRONG_PASSWORD)
        } catch (error: IOException) {
            Log.w(TAG, "Online copy failed", error)
            throw OnlineCopyException(if (connectivity.isConnected.value) OnlineCopyProblem.SERVICES_DOWN else OnlineCopyProblem.NO_INTERNET, error)
        } catch (error: Exception) {
            Log.w(TAG, "Online copy failed", error)
            throw OnlineCopyException(OnlineCopyProblem.FAILED, error)
        }
    }

    private class Downloaded(val link: String, val bytes: ByteArray)

    private companion object {
        const val TAG = "InamiOnlineCopy"
    }
}
