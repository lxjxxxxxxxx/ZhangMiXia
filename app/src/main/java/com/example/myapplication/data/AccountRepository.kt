package com.example.myapplication.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Node
import org.w3c.dom.NodeList

class AccountRepository(context: Context) {

    private val appContext = context.applicationContext
    private var dbHelper = PasswordManagerDbHelper(appContext)
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val databaseMutex = Mutex()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _remoteBackupConfig = MutableStateFlow(RemoteBackupConfig())
    val remoteBackupConfig: StateFlow<RemoteBackupConfig> = _remoteBackupConfig.asStateFlow()

    init {
        repositoryScope.launch {
            databaseMutex.withLock {
                emitAllLocked()
                refreshRemoteBackupConfigLocked()
            }
        }
    }

    suspend fun addAccount(account: Account) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.insertAccount(account)
                refreshAccountsLocked()
            }
        }
    }

    suspend fun updateAccount(account: Account) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.updateAccount(account.copy(updatedAt = System.currentTimeMillis()))
                refreshAccountsLocked()
            }
        }
    }

    suspend fun deleteAccount(accountId: String) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.deleteAccount(accountId)
                refreshAccountsLocked()
            }
        }
    }

    suspend fun getAccountById(accountId: String): Account? {
        return withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.getAccountById(accountId)
            }
        }
    }

    suspend fun addCategory(category: Category) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.insertCategory(category)
                refreshCategoriesLocked()
            }
        }
    }

    suspend fun updateCategory(category: Category) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.updateCategory(category)
                refreshCategoriesLocked()
            }
        }
    }

    suspend fun deleteCategory(categoryId: String): Int {
        return withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                val migratedCount = dbHelper.deleteCategoryAndMigrateAccounts(categoryId)
                emitAllLocked()
                migratedCount
            }
        }
    }

    suspend fun updateRemoteBackupConfig(config: RemoteBackupConfig) {
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                dbHelper.updateRemoteBackupConfig(
                    config.copy(
                        host = config.host.trim(),
                        port = config.port.trim(),
                        remoteDirectory = normalizeRemoteDirectory(config.remoteDirectory),
                        fileName = config.resolvedFileName()
                    )
                )
                refreshRemoteBackupConfigLocked()
            }
        }
    }

    suspend fun fetchWebDavDirectories(
        remoteDirectory: String,
        config: RemoteBackupConfig
    ): RemoteDirectoryResult {
        val configError = validateWebDavConfig(config)
        if (configError != null) {
            return RemoteDirectoryResult.Error(configError)
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val normalizedPath = normalizeRemoteDirectory(remoteDirectory)
                val baseUrl = buildWebDavBaseUrl(config)
                val encodedPath = buildEncodedDirectoryPath(normalizedPath)
                val targetUrl = if (encodedPath.isBlank()) "$baseUrl/" else "$baseUrl/$encodedPath/"
                val requestBody = """
                    <d:propfind xmlns:d="DAV:">
                      <d:prop>
                        <d:displayname />
                        <d:resourcetype />
                      </d:prop>
                    </d:propfind>
                """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

                val request = Request.Builder()
                    .url(targetUrl)
                    .method("PROPFIND", requestBody)
                    .header("Depth", "1")
                    .applyAuthorization(config)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("拉取远程目录失败，HTTP ${response.code}")
                    }

                    val body = response.body?.string().orEmpty()
                    RemoteDirectoryResult.Success(
                        currentPath = normalizedPath,
                        directories = parseWebDavDirectories(body, normalizedPath)
                    )
                }
            }.getOrElse { error ->
                RemoteDirectoryResult.Error(error.message ?: "拉取远程目录失败")
            }
        }
    }

    suspend fun exportDatabase(uri: Uri): BackupOperationResult {
        return withContext(Dispatchers.IO) {
            val snapshot = databaseMutex.withLock { createDatabaseSnapshotLocked() }

            try {
                appContext.contentResolver.openOutputStream(uri)?.use { output ->
                    snapshot.inputStream().use { input -> input.copyTo(output) }
                } ?: return@withContext BackupOperationResult.Error("无法打开导出目标位置")

                BackupOperationResult.Success("数据库已导出到本地文件")
            } catch (e: Exception) {
                BackupOperationResult.Error(e.message ?: "数据库导出失败")
            } finally {
                snapshot.delete()
            }
        }
    }

    suspend fun validateImportDatabase(uri: Uri): DatabaseImportValidation {
        return withContext(Dispatchers.IO) {
            val tempFile = copyUriToTempFile(uri)
                ?: return@withContext DatabaseImportValidation.Error("无法读取所选文件")

            try {
                validateDatabaseFile(tempFile, uri)
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun importDatabase(uri: Uri, confirmationText: String): BackupOperationResult {
        if (confirmationText != IMPORT_CONFIRMATION_TEXT) {
            return BackupOperationResult.Error("请输入“$IMPORT_CONFIRMATION_TEXT”后再执行覆盖")
        }

        return withContext(Dispatchers.IO) {
            val tempFile = copyUriToTempFile(uri)
                ?: return@withContext BackupOperationResult.Error("无法读取所选文件")

            try {
                when (val validation = validateDatabaseFile(tempFile, uri)) {
                    is DatabaseImportValidation.Error -> BackupOperationResult.Error(validation.message)
                    is DatabaseImportValidation.Success -> {
                        databaseMutex.withLock {
                            replaceDatabaseLocked(tempFile)
                            emitAllLocked()
                        }
                        BackupOperationResult.Success("数据库已成功导入并覆盖旧数据")
                    }
                }
            } catch (e: Exception) {
                BackupOperationResult.Error(e.message ?: "数据库导入失败")
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun uploadDatabaseBackup(
        config: RemoteBackupConfig = remoteBackupConfig.value
    ): BackupOperationResult {
        val configError = validateWebDavConfig(config)
        if (configError != null) {
            return BackupOperationResult.Error(configError)
        }

        return withContext(Dispatchers.IO) {
            val snapshot = databaseMutex.withLock { createDatabaseSnapshotLocked() }

            try {
                uploadWithWebDav(config, snapshot)
                BackupOperationResult.Success("远程备份上传成功")
            } catch (e: Exception) {
                BackupOperationResult.Error(e.message ?: "远程备份上传失败")
            } finally {
                snapshot.delete()
            }
        }
    }

    private fun emitAllLocked() {
        refreshCategoriesLocked()
        refreshAccountsLocked()
    }

    private fun refreshAccountsLocked() {
        _accounts.value = dbHelper.getAllAccounts()
    }

    private fun refreshCategoriesLocked() {
        _categories.value = dbHelper.getAllCategories()
    }

    private fun refreshRemoteBackupConfigLocked() {
        _remoteBackupConfig.value = dbHelper.getRemoteBackupConfig()
    }

    private fun createDatabaseSnapshotLocked(): File {
        ensureDatabaseExistsLocked()
        val databaseFile = databaseFile()
        val snapshotFile = File.createTempFile("password-manager-export-", ".db", appContext.cacheDir)

        dbHelper.close()
        try {
            databaseFile.inputStream().use { input ->
                snapshotFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } finally {
            reopenDatabaseLocked()
        }

        return snapshotFile
    }

    private fun replaceDatabaseLocked(importFile: File) {
        val databaseFile = databaseFile()
        val databaseDir = databaseFile.parentFile ?: error("数据库目录不可用")
        if (!databaseDir.exists() && !databaseDir.mkdirs()) {
            error("无法准备数据库目录")
        }

        val backupFile = File(databaseDir, "${databaseFile.name}.bak")
        val replacementFile = File(databaseDir, "${databaseFile.name}.incoming")

        if (backupFile.exists()) backupFile.delete()
        if (replacementFile.exists()) replacementFile.delete()

        dbHelper.close()
        try {
            deleteDatabaseSidecars(databaseFile)

            if (databaseFile.exists()) {
                databaseFile.copyTo(backupFile, overwrite = true)
            }

            importFile.copyTo(replacementFile, overwrite = true)

            if (databaseFile.exists() && !databaseFile.delete()) {
                error("无法替换现有数据库文件")
            }

            if (!replacementFile.renameTo(databaseFile)) {
                replacementFile.copyTo(databaseFile, overwrite = true)
                replacementFile.delete()
            }
        } catch (e: Exception) {
            if (!databaseFile.exists() && backupFile.exists()) {
                backupFile.copyTo(databaseFile, overwrite = true)
            }
            throw e
        } finally {
            replacementFile.delete()
            backupFile.delete()
            reopenDatabaseLocked()
        }
    }

    private fun ensureDatabaseExistsLocked() {
        dbHelper.writableDatabase
    }

    private fun reopenDatabaseLocked() {
        dbHelper.close()
        dbHelper = PasswordManagerDbHelper(appContext)
    }

    private fun databaseFile(): File {
        return appContext.getDatabasePath(PasswordManagerDbHelper.DATABASE_NAME)
    }

    private fun deleteDatabaseSidecars(databaseFile: File) {
        val parent = databaseFile.parentFile ?: return
        listOf(
            File(parent, "${databaseFile.name}-wal"),
            File(parent, "${databaseFile.name}-shm"),
            File(parent, "${databaseFile.name}-journal")
        ).forEach { sidecar ->
            if (sidecar.exists()) {
                sidecar.delete()
            }
        }
    }

    private fun copyUriToTempFile(uri: Uri): File? {
        return try {
            val tempFile = File.createTempFile("password-manager-import-", ".db", appContext.cacheDir)
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            tempFile
        } catch (_: Exception) {
            null
        }
    }

    private fun validateDatabaseFile(file: File, sourceUri: Uri): DatabaseImportValidation {
        if (file.length() <= SQLITE_HEADER.size) {
            return DatabaseImportValidation.Error("所选文件过小，不是有效的 SQLite 数据库")
        }

        val headerBytes = ByteArray(SQLITE_HEADER.size)
        file.inputStream().use { input ->
            val bytesRead = input.read(headerBytes)
            if (bytesRead != SQLITE_HEADER.size || !headerBytes.contentEquals(SQLITE_HEADER)) {
                return DatabaseImportValidation.Error("所选文件不是 SQLite 数据库")
            }
        }

        val database = try {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        } catch (_: Exception) {
            return DatabaseImportValidation.Error("所选文件无法作为 SQLite 数据库打开")
        }

        database.use { db ->
            val integrity = db.rawQuery("PRAGMA integrity_check(1)", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else "failed"
            }
            if (!integrity.equals("ok", ignoreCase = true)) {
                return DatabaseImportValidation.Error("所选数据库未通过 SQLite 完整性校验")
            }

            val tableNames = db.rawQuery(
                """
                SELECT name
                FROM sqlite_master
                WHERE type = 'table'
                  AND name NOT LIKE 'sqlite_%'
                  AND name != 'android_metadata'
                ORDER BY name
                """.trimIndent(),
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(cursor.getString(0))
                    }
                }
            }

            if (tableNames != EXPECTED_TABLE_NAMES) {
                return DatabaseImportValidation.Error("数据库中的表与当前应用要求不完全匹配")
            }

            val unexpectedObjects = db.rawQuery(
                """
                SELECT name
                FROM sqlite_master
                WHERE type IN ('view', 'trigger')
                  AND name NOT LIKE 'sqlite_%'
                ORDER BY name
                """.trimIndent(),
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(cursor.getString(0))
                    }
                }
            }

            if (unexpectedObjects.isNotEmpty()) {
                return DatabaseImportValidation.Error("数据库包含不允许的视图或触发器")
            }

            EXPECTED_SCHEMA.forEach { (tableName, expectedColumns) ->
                val actualColumns = db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(
                                ColumnSchema(
                                    name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
                                    type = cursor.getString(cursor.getColumnIndexOrThrow("type")),
                                    notNull = cursor.getInt(cursor.getColumnIndexOrThrow("notnull")) == 1,
                                    defaultValue = cursor.getString(cursor.getColumnIndexOrThrow("dflt_value")),
                                    primaryKeyPosition = cursor.getInt(cursor.getColumnIndexOrThrow("pk"))
                                )
                            )
                        }
                    }
                }

                if (actualColumns != expectedColumns) {
                    return DatabaseImportValidation.Error("数据表“$tableName”的字段结构不完全匹配")
                }
            }

            val foreignKeys = db.rawQuery(
                "PRAGMA foreign_key_list(${PasswordManagerDbHelper.TABLE_ACCOUNTS})",
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            ForeignKeySchema(
                                table = cursor.getString(cursor.getColumnIndexOrThrow("table")),
                                from = cursor.getString(cursor.getColumnIndexOrThrow("from")),
                                to = cursor.getString(cursor.getColumnIndexOrThrow("to")),
                                onUpdate = cursor.getString(cursor.getColumnIndexOrThrow("on_update")),
                                onDelete = cursor.getString(cursor.getColumnIndexOrThrow("on_delete")),
                                match = cursor.getString(cursor.getColumnIndexOrThrow("match"))
                            )
                        )
                    }
                }
            }

            if (foreignKeys != EXPECTED_ACCOUNT_FOREIGN_KEYS) {
                return DatabaseImportValidation.Error("外键定义与当前应用要求不完全匹配")
            }
        }

        return DatabaseImportValidation.Success(
            uriString = sourceUri.toString(),
            fileName = resolveFileName(sourceUri),
            fileSizeBytes = file.length(),
            message = "文件已通过头信息、完整性、表结构、字段定义和外键校验"
        )
    }

    private fun resolveFileName(uri: Uri): String {
        val displayName = appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else {
                null
            }
        }

        return displayName ?: uri.lastPathSegment ?: "import.db"
    }

    private fun validateWebDavConfig(config: RemoteBackupConfig): String? {
        if (config.host.trim().isEmpty()) return "请填写 WebDAV 主机地址"
        if (config.resolvedFileName().contains('/')) return "远程文件名不能包含路径分隔符"
        if (config.port.trim().isNotEmpty() && config.port.trim().toIntOrNull() == null) {
            return "端口必须是数字"
        }
        if (config.resolvedPort() !in 1..65535) {
            return "端口必须在 1 到 65535 之间"
        }
        return null
    }

    private fun uploadWithWebDav(config: RemoteBackupConfig, snapshot: File) {
        val baseUrl = buildWebDavBaseUrl(config)
        val directory = normalizeRemoteDirectory(config.remoteDirectory)

        ensureWebDavDirectories(baseUrl, directory, config)

        val remotePath = buildEncodedRemoteFilePath(directory, config.resolvedFileName())
        val request = Request.Builder()
            .url("$baseUrl/$remotePath")
            .put(snapshot.asRequestBody("application/octet-stream".toMediaType()))
            .applyAuthorization(config)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("WebDAV 上传失败，HTTP ${response.code}")
            }
        }
    }

    private fun ensureWebDavDirectories(
        baseUrl: String,
        remoteDirectory: String,
        config: RemoteBackupConfig
    ) {
        if (remoteDirectory.isBlank()) return

        val segments = remoteDirectory.split('/').filter { it.isNotBlank() }
        var currentPath = ""
        for (segment in segments) {
            currentPath = if (currentPath.isEmpty()) {
                encodePathSegment(segment)
            } else {
                "$currentPath/${encodePathSegment(segment)}"
            }

            val request = Request.Builder()
                .url("$baseUrl/$currentPath")
                .method("MKCOL", null)
                .applyAuthorization(config)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val accepted = response.isSuccessful || response.code in setOf(301, 302, 405)
                if (!accepted) {
                    error("创建 WebDAV 目录失败，HTTP ${response.code}")
                }
            }
        }
    }

    private fun parseWebDavDirectories(xml: String, currentPath: String): List<RemoteDirectoryItem> {
        if (xml.isBlank()) return emptyList()

        val builderFactory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val builder = builderFactory.newDocumentBuilder()
        val document = builder.parse(xml.byteInputStream())
        val responses = document.getElementsByTagNameNS("DAV:", "response")
        val currentNormalized = normalizeRemoteDirectory(currentPath)
        val results = mutableListOf<RemoteDirectoryItem>()

        for (index in 0 until responses.length) {
            val responseNode = responses.item(index)
            val hrefNode = responseNode.childNodes.asSequence()
                .firstOrNull { it.localName == "href" }
                ?: continue
            val href = hrefNode.textContent.orEmpty()
            val decodedPath = decodeWebDavHrefPath(href)
            val normalizedPath = normalizeRemoteDirectory(decodedPath)
            if (normalizedPath == currentNormalized) continue

            val propStatNode = responseNode.childNodes.asSequence()
                .firstOrNull { it.localName == "propstat" }
            val propNode = propStatNode?.childNodes?.asSequence()
                ?.firstOrNull { it.localName == "prop" }
            val resourceTypeNode = propNode?.childNodes?.asSequence()
                ?.firstOrNull { it.localName == "resourcetype" }
            val isCollection = resourceTypeNode?.childNodes?.asSequence()
                ?.any { it.localName == "collection" } == true
            if (!isCollection) continue

            val name = normalizedPath.substringAfterLast('/').ifBlank { "/" }
            results += RemoteDirectoryItem(name = name, path = normalizedPath)
        }

        return results
            .distinctBy { it.path }
            .sortedBy { it.name.lowercase() }
    }

    private fun decodeWebDavHrefPath(href: String): String {
        val withoutQuery = href.substringBefore('?').substringBefore('#')
        val withoutScheme = withoutQuery.substringAfter("://", withoutQuery)
        val pathStart = withoutScheme.indexOf('/')
        if (pathStart == -1) return ""
        return URLDecoder.decode(
            withoutScheme.substring(pathStart).trim('/'),
            Charsets.UTF_8.name()
        )
    }

    private fun buildWebDavBaseUrl(config: RemoteBackupConfig): String {
        val scheme = if (config.webDavUseHttps) "https" else "http"
        val host = config.host.trim().trimEnd('/')
        val port = config.resolvedPort()
        val defaultPort = if (config.webDavUseHttps) 443 else 80

        return buildString {
            append(scheme)
            append("://")
            append(host)
            if (port != defaultPort) {
                append(":")
                append(port)
            }
        }
    }

    private fun buildEncodedRemoteFilePath(remoteDirectory: String, fileName: String): String {
        val encodedDirectory = buildEncodedDirectoryPath(remoteDirectory)
        val encodedFileName = encodePathSegment(fileName)
        return if (encodedDirectory.isBlank()) {
            encodedFileName
        } else {
            "$encodedDirectory/$encodedFileName"
        }
    }

    private fun buildEncodedDirectoryPath(remoteDirectory: String): String {
        return normalizeRemoteDirectory(remoteDirectory)
            .split('/')
            .filter { it.isNotBlank() }
            .joinToString("/") { encodePathSegment(it) }
    }

    private fun encodePathSegment(value: String): String {
        return URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    }

    private fun normalizeRemoteDirectory(remoteDirectory: String): String {
        return remoteDirectory.trim().trim('/').replace("\\", "/")
    }

    private fun basicAuthHeader(username: String, password: String): String? {
        if (username.isBlank()) return null
        val raw = "$username:$password"
        val encoded = Base64.getEncoder().encodeToString(raw.toByteArray())
        return "Basic $encoded"
    }

    private fun Request.Builder.applyAuthorization(config: RemoteBackupConfig): Request.Builder {
        val credentials = basicAuthHeader(config.username, config.password)
        if (credentials != null) {
            header("Authorization", credentials)
        }
        return this
    }

    private fun NodeList.asSequence(): Sequence<Node> = sequence {
        for (index in 0 until length) {
            yield(item(index))
        }
    }

    private data class ColumnSchema(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKeyPosition: Int
    )

    private data class ForeignKeySchema(
        val table: String,
        val from: String,
        val to: String,
        val onUpdate: String,
        val onDelete: String,
        val match: String
    )

    companion object {
        const val IMPORT_CONFIRMATION_TEXT = "确认覆盖"

        private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray()

        private val EXPECTED_TABLE_NAMES = listOf(
            PasswordManagerDbHelper.TABLE_ACCOUNTS,
            PasswordManagerDbHelper.TABLE_CATEGORIES,
            PasswordManagerDbHelper.TABLE_REMOTE_BACKUP_CONFIG
        )

        private val EXPECTED_SCHEMA = mapOf(
            PasswordManagerDbHelper.TABLE_ACCOUNTS to listOf(
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_ID, "TEXT", false, null, 1),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_TITLE, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_USERNAME, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_PASSWORD, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_WEBSITE, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_NOTES, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_CATEGORY_ID, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_CREATED_AT, "INTEGER", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_ACCOUNT_UPDATED_AT, "INTEGER", true, null, 0)
            ),
            PasswordManagerDbHelper.TABLE_CATEGORIES to listOf(
                ColumnSchema(PasswordManagerDbHelper.COLUMN_CATEGORY_ID, "TEXT", false, null, 1),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_CATEGORY_NAME, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_CATEGORY_IS_DEFAULT, "INTEGER", true, "0", 0)
            ),
            PasswordManagerDbHelper.TABLE_REMOTE_BACKUP_CONFIG to listOf(
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_CONFIG_ID, "INTEGER", false, null, 1),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_HOST, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_PORT, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_USERNAME, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_PASSWORD, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_DIRECTORY, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_FILE_NAME, "TEXT", true, null, 0),
                ColumnSchema(PasswordManagerDbHelper.COLUMN_REMOTE_WEBDAV_USE_HTTPS, "INTEGER", true, "1", 0)
            )
        )

        private val EXPECTED_ACCOUNT_FOREIGN_KEYS = listOf(
            ForeignKeySchema(
                table = PasswordManagerDbHelper.TABLE_CATEGORIES,
                from = PasswordManagerDbHelper.COLUMN_ACCOUNT_CATEGORY_ID,
                to = PasswordManagerDbHelper.COLUMN_CATEGORY_ID,
                onUpdate = "NO ACTION",
                onDelete = "NO ACTION",
                match = "NONE"
            )
        )
    }
}
