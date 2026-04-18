package com.example.myapplication.data

data class RemoteBackupConfig(
    val host: String = "",
    val port: String = "",
    val username: String = "",
    val password: String = "",
    val remoteDirectory: String = "",
    val fileName: String = PasswordManagerDbHelper.DATABASE_NAME,
    val webDavUseHttps: Boolean = true
) {
    fun resolvedFileName(): String {
        return fileName.trim().ifEmpty { PasswordManagerDbHelper.DATABASE_NAME }
    }

    fun resolvedPort(): Int {
        return port.trim().toIntOrNull() ?: if (webDavUseHttps) 443 else 80
    }
}

data class RemoteDirectoryItem(
    val name: String,
    val path: String
)

sealed class RemoteDirectoryResult {
    data class Success(
        val currentPath: String,
        val directories: List<RemoteDirectoryItem>
    ) : RemoteDirectoryResult()

    data class Error(val message: String) : RemoteDirectoryResult()
}

sealed class DatabaseImportValidation {
    data class Success(
        val uriString: String,
        val fileName: String,
        val fileSizeBytes: Long,
        val message: String
    ) : DatabaseImportValidation()

    data class Error(val message: String) : DatabaseImportValidation()
}

sealed class BackupOperationResult {
    data class Success(val message: String) : BackupOperationResult()
    data class Error(val message: String) : BackupOperationResult()
}
