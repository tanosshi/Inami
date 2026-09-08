package com.tanos.inami.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Cancelling extraction must terminate the child even while its output reader is blocked. */
internal suspend fun runDesktopExtractor(command: List<String>, onLine: (String) -> Unit = {}): String =
    withContext(Dispatchers.IO) {
        coroutineScope {
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val reader = async(Dispatchers.IO) {
                buildString {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> appendLine(line); onLine(line) }
                    }
                }
            }
            try {
                val exitCode = runInterruptible(Dispatchers.IO) { process.waitFor() }
                val output = reader.await()
                check(exitCode == 0) { output.lineSequence().toList().takeLast(8).joinToString("\n") }
                output
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
    }
