package com.tanos.inami.data

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Test

class DesktopExtractorProcessTest {
    @Test fun cancellationKillsAChildWithBlockedOutput() = runBlocking {
        val directory = Files.createTempDirectory("inami-extractor-test")
        val source = directory.resolve("StalledExtractor.java")
        Files.writeString(source, """
            class StalledExtractor {
                public static void main(String[] args) throws Exception {
                    System.out.println(ProcessHandle.current().pid());
                    System.out.flush();
                    Thread.sleep(30000);
                }
            }
        """.trimIndent())
        val pid = CompletableDeferred<Long>()
        val java = Path.of(System.getProperty("java.home"), "bin", if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java")
        val job = launch { runDesktopExtractor(listOf(java.toString(), source.toString())) { pid.complete(it.toLong()) } }
        try {
            val child = withTimeout(15_000) { pid.await() }
            withTimeout(3_000) { job.cancelAndJoin() }
            withTimeout(3_000) { while (ProcessHandle.of(child).map { it.isAlive }.orElse(false)) delay(20) }
            assertFalse(ProcessHandle.of(child).map { it.isAlive }.orElse(false))
        } finally {
            job.cancelAndJoin()
            Files.deleteIfExists(source)
            Files.deleteIfExists(directory)
        }
    }
}
