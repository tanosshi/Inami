package com.tanos.inami.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.compareVersions
import com.tanos.inami.data.news.InstalledRelease
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient

/** For builds people download from GitHub. Android checks the signature again and always asks before it installs. */
@Singleton
class AppUpdateInstallerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val installed: InstalledRelease,
    okHttpClient: OkHttpClient,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AppUpdateInstaller {
    private val download = UpdateDownload(okHttpClient.newBuilder().callTimeout(0, TimeUnit.SECONDS).build())
    private val folder by lazy { File(context.cacheDir, "app-update") }
    private val packages get() = context.packageManager.packageInstaller

    private val _state = MutableStateFlow<UpdateInstall>(UpdateInstall.Idle)
    override val state: StateFlow<UpdateInstall> = _state.asStateFlow()

    private val questions = Channel<Intent>(Channel.CONFLATED)
    override val confirmations: Flow<Intent> = questions.receiveAsFlow()

    private val lock = Any()
    private var job: Job? = null

    @Volatile
    private var session: Session? = null

    private class Session(val id: Int, val version: String, val file: File)

    init {
        // The file of the version that is running now has done its job.
        synchronized(lock) {
            job = scope.launch(ioDispatcher) {
                folder.listFiles()?.filter { compareVersions(it.versionName, installed.version) <= 0 }?.forEach(File::delete)
            }
        }
    }

    private val answers = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val current = session ?: return
            if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) == current.id) onAnswer(current, intent)
        }
    }

    override fun install(update: AppUpdateCheck.Available) {
        val source = update.file ?: return
        synchronized(lock) {
            if (_state.value.isBusy) return
            val previous = job
            _state.value = UpdateInstall.Downloading(update.version, 0L, source.sizeBytes)
            job = scope.launch(ioDispatcher) {
                previous?.cancelAndJoin()
                try {
                    val file = fileOf(update.version)
                    runInterruptible {
                        makeRoom(file, source.sizeBytes)
                        var shown = -1L
                        download.fetch(source, file) { bytes, total ->
                            val step = if (total > 0) bytes * PROGRESS_STEPS / total else bytes / UNKNOWN_SIZE_STEP
                            if (step != shown) {
                                shown = step
                                _state.update {
                                    if (it is UpdateInstall.Downloading) UpdateInstall.Downloading(update.version, bytes, total) else it
                                }
                            }
                        }
                    }
                    ensureActive()
                    _state.update { if (it is UpdateInstall.Downloading) UpdateInstall.Preparing(update.version) else it }
                    runInterruptible {
                        check(file)
                        handOver(update.version, file)
                    }
                } catch (error: Exception) {
                    // A cancelled download ends in an ordinary IOException.
                    ensureActive()
                    _state.value = UpdateInstall.Failed(update.version, error.toUserMessage("The download stopped. Try again to continue it."))
                }
            }
        }
    }

    override fun cancel() = synchronized(lock) {
        if (!_state.value.isBusy) return
        job?.cancel()
        _state.value = UpdateInstall.Idle
    }

    private fun fileOf(version: String) = File(folder, version.replace(UNSAFE, "_") + APK)

    private val File.versionName get() = name.removeSuffix(UpdateDownload.PART).removeSuffix(APK)

    /** The update is stored twice for a moment: here and in Android's own copy. */
    private fun makeRoom(file: File, size: Long) {
        folder.mkdirs()
        folder.listFiles()?.filter { it.versionName != file.versionName }?.forEach(File::delete)
        val have = file.length() + File(file.path + UpdateDownload.PART).length()
        val needed = size * 2 - have
        if (folder.usableSpace < needed) {
            throw UserFacingException("Not enough space. The update needs ${Formatter.formatShortFileSize(context, needed)} free.")
        }
    }

    private fun check(file: File) {
        val problem = UpdatePackage.problem(context, file) ?: return
        file.delete()
        throw UserFacingException(problem)
    }

    private fun handOver(version: String, file: File) {
        session = null
        packages.mySessions.forEach { old -> runCatching { packages.abandonSession(old.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
        }
        val id = packages.createSession(params)
        try {
            packages.openSession(id).use { open ->
                open.openWrite(file.name, 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output, COPY_BUFFER) }
                    open.fsync(output)
                }
                if (Thread.interrupted()) throw InterruptedException()
                listen(Session(id, version, file))
                open.commit(answerTo(id))
            }
        } catch (error: Exception) {
            stopListening()
            runCatching { packages.abandonSession(id) }
            throw error
        }
    }

    private fun answerTo(id: Int) = PendingIntent.getBroadcast(
        context,
        id,
        Intent(ACTION).setPackage(context.packageName),
        // Android writes its answer into the intent.
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    ).intentSender

    private fun listen(next: Session) {
        stopListening()
        session = next
        ContextCompat.registerReceiver(context, answers, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun stopListening() {
        session = null
        runCatching { context.unregisterReceiver(answers) }
    }

    private fun onAnswer(current: Session, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Cancelled in the moment Android took over.
            if (_state.value != UpdateInstall.Preparing(current.version)) return
            val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            _state.value = UpdateInstall.Ready(current.version)
            question?.let(questions::trySend)
            return
        }
        stopListening()
        // An answer to an old question must not cover a download that has started since.
        if (_state.value.isBusy && _state.value != UpdateInstall.Preparing(current.version)) return
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateInstall.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateInstall.Ready(current.version)
            else -> UpdateInstall.Failed(current.version, reason(status))
        }
        if (status == PackageInstaller.STATUS_FAILURE_INVALID) scope.launch(ioDispatcher) { current.file.delete() }
    }

    private fun reason(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android or a security app blocked the installation."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough space to install the update."
        PackageInstaller.STATUS_FAILURE_CONFLICT -> UpdatePackage.OTHER_KEY
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This update doesn't fit this phone."
        PackageInstaller.STATUS_FAILURE_INVALID -> UpdatePackage.DAMAGED
        else -> "Android couldn't install the update."
    }

    private companion object {
        const val ACTION = "com.tanos.inami.action.UPDATE_ANSWER"
        const val APK = ".apk"
        const val PROGRESS_STEPS = 100L
        const val UNKNOWN_SIZE_STEP = 1_000_000L
        const val COPY_BUFFER = 256 * 1024
        val UNSAFE = Regex("[^A-Za-z0-9.-]")
    }
}
