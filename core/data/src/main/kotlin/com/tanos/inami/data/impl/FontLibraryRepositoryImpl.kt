package com.tanos.inami.data.impl

import android.content.Context
import android.graphics.fonts.FontStyle
import android.graphics.fonts.SystemFonts
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.FontImportResult
import com.tanos.inami.data.FontLibraryRepository
import com.tanos.inami.data.fonts.FontFileInfo
import com.tanos.inami.data.fonts.FontFileKind
import com.tanos.inami.data.fonts.GoogleFontsLink
import com.tanos.inami.data.fonts.sniff
import com.tanos.inami.model.CustomFont
import com.tanos.inami.model.CustomFontFace
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class FontLibraryRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : FontLibraryRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val libraryDir get() = File(context.filesDir, "fonts")
    private val stagingRoot get() = File(context.cacheDir, "font-import")
    private val _importedFonts = MutableStateFlow<List<CustomFont>>(emptyList())
    override val importedFonts: StateFlow<List<CustomFont>> = _importedFonts.asStateFlow()

    @Volatile
    private var systemFontCache: List<CustomFont>? = null

    override suspend fun refresh() = withContext(ioDispatcher) {
        _importedFonts.value = readLibrary()
    }

    override suspend fun importFiles(uris: List<Uri>): FontImportResult = stage { staging ->
        uris.forEachIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            val name = displayName(uri) ?: "font-${index + 1}"
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open $name")
            input.use { stream -> stageStream(stream, name, staging) }
        }
    }

    override suspend fun importFromLink(link: String): FontImportResult {
        val url = link.trim().let { if ("://" in it) it else "https://$it" }.toHttpUrlOrNull()
            ?: return FontImportResult.Failed("That doesn't look like a link")
        val families = GoogleFontsLink.families(url)
        return stage { staging ->
            if (families != null) {
                if (families.isEmpty()) throw ImportProblem("Open a font's page on Google Fonts and copy that link")
                families.forEach { family -> stageGoogleFamily(family, staging) }
            } else {
                download(url.toString()) { stream, contentType ->
                    if (contentType?.startsWith("text/html") == true) {
                        throw ImportProblem("That link opens a web page, not a font. Use a direct download link or a Google Fonts link.")
                    }
                    stageStream(stream, url.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() } ?: "font", staging)
                }
            }
        }
    }

    override suspend fun keep(candidate: CustomFont): CustomFont = withContext(ioDispatcher) {
        mutex.withLock {
            val existing = readLibrary().firstOrNull { it.name.equals(candidate.name, ignoreCase = true) }
            val id = existing?.id ?: candidate.id
            val target = File(libraryDir, id)
            target.deleteRecursively()
            target.mkdirs()
            val faces = candidate.faces.map { face ->
                val source = File(face.path)
                val destination = uniqueFile(target, source.name)
                if (!source.renameTo(destination)) {
                    source.copyTo(destination, overwrite = true)
                }
                face.copy(path = destination.absolutePath)
            }
            val kept = candidate.copy(id = id, faces = faces, system = false)
            File(target, MANIFEST).writeText(json.encodeToString(CustomFont.serializer(), kept))
            stagingRoot.deleteRecursively()
            _importedFonts.value = readLibrary()
            kept
        }
    }

    override suspend fun discardPending() = withContext(ioDispatcher) {
        mutex.withLock { stagingRoot.deleteRecursively() }
        Unit
    }

    override suspend fun systemFonts(): List<CustomFont> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        systemFontCache?.let { return it }
        return withContext(ioDispatcher) {
            val faces = SystemFonts.getAvailableFonts()
                .asSequence()
                .filter { it.ttcIndex == 0 }
                .mapNotNull { font ->
                    val file = font.file ?: return@mapNotNull null
                    val info = FontFileInfo.read(file) ?: return@mapNotNull null
                    info.family to CustomFontFace(
                        path = file.absolutePath,
                        weight = font.style.weight,
                        italic = font.style.slant == FontStyle.FONT_SLANT_ITALIC,
                        variable = info.variable,
                    )
                }
                .filterNot { (family, _) -> isHiddenSystemFamily(family) }
                .toList()
            faces.groupBy({ it.first }, { it.second })
                .map { (family, list) ->
                    CustomFont(
                        id = "system:$family",
                        name = family,
                        faces = list.distinctBy { Triple(it.path, it.weight, it.italic) },
                        system = true,
                    )
                }
                .sortedBy { it.name.lowercase() }
                .also { systemFontCache = it }
        }
    }

    override suspend fun delete(font: CustomFont) = withContext(ioDispatcher) {
        if (font.system) return@withContext
        mutex.withLock {
            File(libraryDir, font.id).takeIf { it.parentFile == libraryDir }?.deleteRecursively()
            _importedFonts.value = readLibrary()
        }
    }

    private suspend fun stage(block: suspend (File) -> Unit): FontImportResult =
        withContext(ioDispatcher) {
            mutex.withLock {
                stagingRoot.deleteRecursively()
                val staging = File(stagingRoot, UUID.randomUUID().toString()).apply { mkdirs() }
                try {
                    block(staging)
                    val candidates = group(staging)
                    when (candidates.size) {
                        0 -> {
                            stagingRoot.deleteRecursively()
                            FontImportResult.Failed(
                                if (staging.list().isNullOrEmpty()) {
                                    "No TTF or OTF fonts found. Web fonts (WOFF) and font collections (TTC) can't be used."
                                } else {
                                    "These files aren't fonts Inami can read"
                                },
                            )
                        }
                        else -> FontImportResult.Choose(candidates)
                    }
                } catch (error: Throwable) {
                    stagingRoot.deleteRecursively()
                    if (error is CancellationException) throw error
                    FontImportResult.Failed(
                        when (error) {
                            is ImportProblem -> error.message.orEmpty()
                            is IOException -> "Couldn't get the font: ${error.message ?: "network or file error"}"
                            else -> "Couldn't import the font"
                        },
                    )
                }
            }
        }.let { result ->
            if (result is FontImportResult.Choose && result.candidates.size == 1) {
                FontImportResult.Added(keep(result.candidates.single()))
            } else {
                result
            }
        }

    private fun stageStream(input: InputStream, name: String, staging: File) {
        val buffered = input.buffered()
        buffered.mark(8)
        val head = ByteArray(4)
        val read = buffered.readNBytesCompat(head)
        buffered.reset()
        when (sniff(head.copyOf(read))) {
            FontFileKind.ZIP -> unzipFonts(buffered, staging)
            FontFileKind.SFNT -> writeLimited(buffered, uniqueFile(staging, fontFileName(name)))
            FontFileKind.WEB_FONT -> throw ImportProblem("$name is a web font (WOFF). Inami needs TTF or OTF.")
            FontFileKind.COLLECTION -> throw ImportProblem("$name is a font collection (TTC), which can't be used. Pick a TTF or OTF.")
            FontFileKind.UNKNOWN -> throw ImportProblem("$name isn't a TTF, OTF or ZIP file")
        }
    }

    private fun unzipFonts(input: InputStream, staging: File) {
        var total = 0L
        var count = 0
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val base = entry.name.substringAfterLast('/')
                if (base.startsWith(".") || entry.name.contains("__MACOSX")) continue
                if (!base.substringAfterLast('.', "").lowercase().let { it == "ttf" || it == "otf" }) continue
                if (++count > MAX_ZIP_FONTS) throw ImportProblem("That archive holds too many fonts")
                val file = uniqueFile(staging, fontFileName(base))
                total += writeLimited(zip, file)
                if (total > MAX_TOTAL_BYTES) throw ImportProblem("That archive is too large")
                if (FontFileInfo.read(file) == null) file.delete()
            }
        }
    }

    private fun writeLimited(input: InputStream, file: File): Long {
        var written = 0L
        file.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                written += n
                if (written > MAX_FILE_BYTES) {
                    out.close()
                    file.delete()
                    throw ImportProblem("${file.name} is too large for a font")
                }
                out.write(buffer, 0, n)
            }
        }
        return written
    }

    private fun stageGoogleFamily(family: String, staging: File) {
        val listing = download(GoogleFontsLink.listUrl(family)) { stream, _ ->
            stream.bufferedReader().readText()
        }
        val refs = runCatching {
            json.parseToJsonElement(GoogleFontsLink.stripXssiPrefix(listing))
                .jsonObject["manifest"]!!.jsonObject["fileRefs"]!!.jsonArray
                .map { it.jsonObject["filename"]!!.jsonPrimitive.content to it.jsonObject["url"]!!.jsonPrimitive.content }
        }.getOrNull().orEmpty()
        val picked = GoogleFontsLink.pickFiles(family, refs)
        if (picked.isEmpty()) throw ImportProblem("Google Fonts has no family called \"$family\"")
        picked.forEach { (fileName, fileUrl) ->
            val host = fileUrl.toHttpUrlOrNull()?.host.orEmpty()
            if (!host.endsWith(".gstatic.com")) return@forEach
            download(fileUrl) { stream, _ -> writeLimited(stream, uniqueFile(staging, fontFileName(fileName.substringAfterLast('/')))) }
        }
    }

    private fun <T> download(url: String, read: (InputStream, String?) -> T): T {
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) throw ImportProblem("Nothing was found at that link")
            if (!response.isSuccessful) throw IOException("the server answered ${response.code}")
            val body = response.body ?: throw IOException("the server sent nothing")
            if (body.contentLength() > MAX_TOTAL_BYTES) throw ImportProblem("That download is too large")
            return read(body.byteStream(), body.contentType()?.let { "${it.type}/${it.subtype}" })
        }
    }

    private fun group(staging: File): List<CustomFont> =
        staging.listFiles().orEmpty()
            .mapNotNull { file -> FontFileInfo.read(file)?.let { it to file } }
            .groupBy({ it.first.family }, { (info, file) -> CustomFontFace(file.absolutePath, info.weight, info.italic, info.variable) })
            .map { (family, faces) ->
                CustomFont(
                    id = UUID.randomUUID().toString(),
                    name = family,
                    faces = faces.sortedWith(compareBy({ it.italic }, { it.weight })),
                )
            }
            .sortedBy { it.name.lowercase() }

    private fun readLibrary(): List<CustomFont> =
        libraryDir.listFiles().orEmpty()
            .mapNotNull { dir ->
                val manifest = File(dir, MANIFEST)
                runCatching { json.decodeFromString(CustomFont.serializer(), manifest.readText()) }.getOrNull()
                    ?.takeIf { font -> font.faces.any { File(it.path).exists() } }
            }
            .sortedBy { it.name.lowercase() }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private class ImportProblem(message: String) : IOException(message)

    private companion object {
        const val MANIFEST = "font.json"
        const val MAX_FILE_BYTES = 40L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 150L * 1024 * 1024
        const val MAX_ZIP_FONTS = 300

        fun fontFileName(name: String): String {
            val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "font" }
            val extension = clean.substringAfterLast('.', "").lowercase()
            return if (extension == "ttf" || extension == "otf") clean else "$clean.ttf"
        }

        fun uniqueFile(dir: File, name: String): File {
            var candidate = File(dir, name)
            var n = 1
            while (candidate.exists()) {
                candidate = File(dir, "${name.substringBeforeLast('.')}-${n++}.${name.substringAfterLast('.')}")
            }
            return candidate
        }

        // Script-specific Noto fallbacks, emoji and symbol fonts aren't useful as an app font and would bury the real choices.
        fun isHiddenSystemFamily(family: String): Boolean {
            val name = family.lowercase()
            if (name.contains("emoji") || name.contains("symbol") || name.contains("fallback")) return true
            if (name.startsWith("noto ")) return name !in setOf("noto sans", "noto serif", "noto sans mono", "noto serif display")
            return false
        }

        fun InputStream.readNBytesCompat(target: ByteArray): Int {
            var total = 0
            while (total < target.size) {
                val n = read(target, total, target.size - total)
                if (n < 0) break
                total += n
            }
            return total
        }
    }
}
