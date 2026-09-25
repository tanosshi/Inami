package com.tanos.inami.remote.backend

import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class FileRemoteArtworkStoreTest {
    private val directory = Files.createTempDirectory("inami-artwork-files-")
    private val store = FileRemoteArtworkStore(directory, retryDelaysMs = listOf(100, 200, 400))
    private val name = RemoteArtworkRepository.fileName("phone", RemoteArtworkRef("song", "1", "r1"), RemoteArtworkSize.SMALL)

    @After fun cleanup() { directory.toFile().deleteRecursively() }

    @Test fun anImageStillOpenElsewhereIsReplacedAndDeletedOnceItIsReleased() = runBlocking<Unit> {
        store.write(name, byteArrayOf(1))
        // java.io keeps Windows from deleting or replacing the file while it is open, like an image viewer.
        val holder = RandomAccessFile(directory.resolve(name).toFile(), "r")
        val release = async(Dispatchers.IO) { delay(150); holder.close() }
        store.write(name, byteArrayOf(2, 3))
        release.await()
        assertArrayEquals(byteArrayOf(2, 3), Files.readAllBytes(directory.resolve(name)))

        val again = RandomAccessFile(directory.resolve(name).toFile(), "r")
        val releaseAgain = async(Dispatchers.IO) { delay(150); again.close() }
        store.delete(name)
        releaseAgain.await()
        assertFalse(store.exists(name))
    }

    @Test fun aDeleteThatStaysBlockedLeavesTheFileInsteadOfFailing() = runBlocking<Unit> {
        val quick = FileRemoteArtworkStore(directory, retryDelaysMs = listOf(10))
        quick.write(name, byteArrayOf(1))
        RandomAccessFile(directory.resolve(name).toFile(), "r").use { quick.delete(name) }
        // On Windows the file survives for the next cleanup; elsewhere it is simply gone. Either way no exception.
        quick.delete(name)
        assertFalse(quick.exists(name))
    }
}
