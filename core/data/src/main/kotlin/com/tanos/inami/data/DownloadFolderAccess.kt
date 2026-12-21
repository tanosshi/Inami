package com.tanos.inami.data

import android.net.Uri
import android.provider.DocumentsContract
import com.tanos.inami.common.UserFacingException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class DownloadFolderProblem(val reason: String, val message: String) {
    NOT_CHOSEN(
        reason = "No download folder is chosen.",
        message = "Choose a download folder in Downloads first.",
    ),

    /** Android ties folder access to one install, so a restored backup or a reinstall loses it. */
    NO_ACCESS(
        reason = "Inami lost access to the download folder.",
        message = "Inami lost access to the download folder. Choose it again in Downloads.",
    ),
    MISSING(
        reason = "The download folder can't be found.",
        message = "The download folder can't be found. Choose another one in Downloads.",
    ),
}

class DownloadFolderException(val problem: DownloadFolderProblem) : UserFacingException(problem.message)

/** Whether songs can be saved into the chosen download folder. Ask before a download starts, not after it finished. */
interface DownloadFolderAccess {
    /** As of the last check; null while the folder works. */
    val problem: StateFlow<DownloadFolderProblem?>

    /** The folder became usable, so downloads that wait for it can go on. */
    val restored: Flow<Unit>

    suspend fun check(): DownloadFolderProblem?

    /** [preferred] when it can be written to, else the chosen folder, else null. */
    suspend fun usableFolder(preferred: String? = null): String?

    /** Saves the folder the user just picked and keeps access to it. */
    suspend fun choose(treeUri: String)

    /** Takes over the folder of a backup, unless that would replace a working folder with one Inami can't open. */
    suspend fun restoreFromBackup(treeUri: String?)
}

/** Opens the folder picker at [treeUri], so getting access back takes one tap. */
fun downloadFolderPickerStart(treeUri: String?): Uri? = treeUri?.takeIf(String::isNotBlank)?.let {
    runCatching {
        val tree = Uri.parse(it)
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }.getOrNull()
}

/** Something that reads a picked folder on its own and needs Inami to keep access to it. */
interface FolderGrantHolder {
    suspend fun holdsFolder(treeUri: String): Boolean
}
