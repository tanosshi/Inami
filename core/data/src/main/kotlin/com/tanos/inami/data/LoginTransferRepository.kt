package com.tanos.inami.data

data class LoginImportResult(
    val imported: List<String>,
    val rejected: List<String>,
) {
    val message: String
        get() = buildString {
            if (imported.isNotEmpty()) append("Imported: " + imported.joinToString())
            if (rejected.isNotEmpty()) {
                if (isNotEmpty()) append(". ")
                append("Rejected: " + rejected.joinToString())
            }
            if (isEmpty()) append("No login sessions were present")
        }
}

class WrongPassphraseException : IllegalArgumentException("Wrong passphrase")

interface LoginTransferRepository {
    /** Encrypted with [passphrase]; the plain JSON never leaves memory. */
    suspend fun exportAll(passphrase: CharArray): Result<String>

    fun requiresPassphrase(text: String): Boolean

    /** [passphrase] is required for encrypted files; legacy plain files import without one. */
    suspend fun importAll(text: String, passphrase: CharArray?): Result<LoginImportResult>

    companion object {
        const val MIN_PASSPHRASE_LENGTH = 8
    }
}
