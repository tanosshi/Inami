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

interface LoginTransferRepository {
    suspend fun exportAll(): Result<String>
    suspend fun importAll(json: String): Result<LoginImportResult>
}
