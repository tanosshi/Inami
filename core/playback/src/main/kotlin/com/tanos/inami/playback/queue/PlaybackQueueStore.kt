package com.tanos.inami.playback.queue

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the last queue and position on disk so playback survives process death. Writes run on the
 * application scope, so a save issued while the service is being destroyed still lands; only the
 * newest pending value of each file is written.
 */
@Singleton
class PlaybackQueueStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory by lazy { File(context.noBackupFilesDir, DIRECTORY).apply { mkdirs() } }
    private val queueFile by lazy { AtomicFile(File(directory, QUEUE_FILE)) }
    private val positionFile by lazy { AtomicFile(File(directory, POSITION_FILE)) }
    private val ioLock = Mutex()
    private val pendingQueue = AtomicReference<SavedQueue?>()
    private val pendingPosition = AtomicReference<SavedPosition?>()

    fun saveQueue(queue: SavedQueue) {
        pendingQueue.set(queue)
        flush()
    }

    fun savePosition(position: SavedPosition) {
        pendingPosition.set(position)
        flush()
    }

    fun clear() {
        pendingQueue.set(null)
        pendingPosition.set(null)
        appScope.launch(ioDispatcher) {
            ioLock.withLock {
                queueFile.delete()
                positionFile.delete()
            }
        }
    }

    suspend fun load(): Pair<SavedQueue, SavedPosition?>? = withContext(ioDispatcher) {
        ioLock.withLock {
            val queue = read(queueFile, SavedQueueCodec::readQueue) ?: return@withLock null
            queue to read(positionFile, SavedQueueCodec::readPosition)?.takeIf { it.revision == queue.revision }
        }
    }

    private fun flush() {
        appScope.launch(ioDispatcher) {
            ioLock.withLock {
                pendingQueue.getAndSet(null)?.let { queue -> write(queueFile) { SavedQueueCodec.writeQueue(it, queue) } }
                pendingPosition.getAndSet(null)?.let { position ->
                    write(positionFile) { SavedQueueCodec.writePosition(it, position) }
                }
            }
        }
    }

    private fun write(file: AtomicFile, block: (DataOutputStream) -> Unit) {
        val stream = try {
            file.startWrite()
        } catch (failure: IOException) {
            Log.w(TAG, "queue save failed to open ${file.baseFile.name}", failure)
            return
        }
        try {
            val out = DataOutputStream(BufferedOutputStream(stream))
            block(out)
            out.flush()
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            Log.w(TAG, "queue save failed for ${file.baseFile.name}", failure)
        }
    }

    private fun <T> read(file: AtomicFile, block: (DataInputStream) -> T?): T? {
        return try {
            DataInputStream(BufferedInputStream(file.openRead())).use(block)
        } catch (_: FileNotFoundException) {
            null
        } catch (failure: Exception) {
            Log.w(TAG, "discarding unreadable ${file.baseFile.name}", failure)
            null
        }
    }

    private companion object {
        const val TAG = "PlaybackQueueStore"
        const val DIRECTORY = "playback"
        const val QUEUE_FILE = "queue.bin"
        const val POSITION_FILE = "queue_position.bin"
    }
}
