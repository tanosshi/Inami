package com.tanos.inami.provider.soulseek.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Uploaders name very different songs alike ("01 - Intro.flac"), so nothing here relies on a name being free. */
internal object SoulseekFiles {
    private const val LEFTOVER_AGE_MS = 24 * 60 * 60_000L

    /** Runs [use] with a folder in [root] that no other transfer writes into, and deletes the folder afterwards. */
    inline fun <T> withOwnFolder(root: File, use: (File) -> T): T {
        deleteLeftovers(root)
        val folder = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        try {
            return use(folder)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Moves [file] into [directory] as [name], or "name (2)" when another song has that name. A copy it already has is kept. */
    fun moveInto(directory: File, file: File, name: String): File {
        directory.mkdirs()
        var number = 1
        while (true) {
            val target = File(directory, numbered(name, number++))
            if (target.createNewFile()) {
                try {
                    Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (error: Exception) {
                    target.delete()
                    throw error
                }
                return target
            }
            if (target.isFile && target.holdsSameAs(file)) return target
        }
    }

    /** A folder without files belongs to a download that still waits for its turn. */
    fun deleteLeftovers(root: File, now: Long = System.currentTimeMillis()) {
        root.listFiles().orEmpty().forEach { entry ->
            val newest = entry.walk().filter(File::isFile).maxOfOrNull(File::lastModified) ?: return@forEach
            if (now - newest > LEFTOVER_AGE_MS) entry.deleteRecursively()
        }
    }

    private fun numbered(name: String, number: Int): String {
        if (number == 1) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return "${name.substring(0, dot)} ($number)${name.substring(dot)}"
    }

    private fun File.holdsSameAs(other: File): Boolean {
        if (length() != other.length()) return false
        inputStream().buffered().use { mine ->
            other.inputStream().buffered().use { theirs ->
                while (true) {
                    val byte = mine.read()
                    if (byte != theirs.read()) return false
                    if (byte < 0) return true
                }
            }
        }
    }
}
