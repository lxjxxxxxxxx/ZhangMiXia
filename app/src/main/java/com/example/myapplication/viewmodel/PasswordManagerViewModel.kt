package com.example.myapplication.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.Account
import com.example.myapplication.data.AccountRepository
import com.example.myapplication.data.BackupOperationResult
import com.example.myapplication.data.Category
import com.example.myapplication.data.DatabaseImportValidation
import com.example.myapplication.data.PasswordGenerator
import com.example.myapplication.data.RemoteBackupConfig
import com.example.myapplication.data.RemoteDirectoryItem
import com.example.myapplication.data.RemoteDirectoryResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class PasswordManagerViewModel(private val repository: AccountRepository) : ViewModel() {

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    private val _filteredAccounts = MutableStateFlow<List<Account>>(emptyList())
    val filteredAccounts: StateFlow<List<Account>> = _filteredAccounts.asStateFlow()

    private val _generatedPassword = MutableStateFlow("")
    val generatedPassword: StateFlow<String> = _generatedPassword.asStateFlow()

    private val _categoryOperationResult = MutableStateFlow<CategoryOperationResult?>(null)
    val categoryOperationResult: StateFlow<CategoryOperationResult?> = _categoryOperationResult.asStateFlow()

    val remoteBackupConfig: StateFlow<RemoteBackupConfig> = repository.remoteBackupConfig

    private val _backupUiState = MutableStateFlow(BackupUiState())
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.accounts.collect { list ->
                _accounts.value = list
                updateFilteredAccounts()
            }
        }
        viewModelScope.launch {
            repository.categories.collect { list ->
                _categories.value = list
                val selectedId = _selectedCategoryId.value
                if (selectedId != null && list.none { it.id == selectedId }) {
                    _selectedCategoryId.value = null
                }
                updateFilteredAccounts()
            }
        }
        viewModelScope.launch {
            searchQuery.collect {
                updateFilteredAccounts()
            }
        }
        viewModelScope.launch {
            selectedCategoryId.collect {
                updateFilteredAccounts()
            }
        }
    }

    private fun updateFilteredAccounts() {
        val query = _searchQuery.value.lowercase()
        val categoryId = _selectedCategoryId.value

        _filteredAccounts.value = _accounts.value.filter { account ->
            val matchesQuery = query.isEmpty() ||
                account.title.lowercase().contains(query) ||
                account.username.lowercase().contains(query) ||
                account.website.lowercase().contains(query)

            val matchesCategory = categoryId == null || account.categoryId == categoryId
            matchesQuery && matchesCategory
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCategory(categoryId: String?) {
        _selectedCategoryId.value = categoryId
    }

    fun addAccount(account: Account) {
        viewModelScope.launch {
            repository.addAccount(account)
        }
    }

    fun updateAccount(account: Account) {
        viewModelScope.launch {
            repository.updateAccount(account)
        }
    }

    fun deleteAccount(accountId: String) {
        viewModelScope.launch {
            repository.deleteAccount(accountId)
        }
    }

    fun addCategory(name: String) {
        viewModelScope.launch {
            repository.addCategory(Category.create(name))
            _categoryOperationResult.value = CategoryOperationResult.Success("分类已创建")
        }
    }

    fun updateCategory(category: Category) {
        viewModelScope.launch {
            repository.updateCategory(category)
            _categoryOperationResult.value = CategoryOperationResult.Success("分类已更新")
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            val migratedCount = repository.deleteCategory(categoryId)
            if (_selectedCategoryId.value == categoryId) {
                _selectedCategoryId.value = Category.DEFAULT_CATEGORY_ID
            }
            _categoryOperationResult.value = if (migratedCount > 0) {
                CategoryOperationResult.SuccessWithMigration(
                    "分类已删除，$migratedCount 个账号已迁移到默认分类"
                )
            } else {
                CategoryOperationResult.Success("分类已删除")
            }
        }
    }

    fun clearCategoryOperationResult() {
        _categoryOperationResult.value = null
    }

    fun generatePassword(options: PasswordGenerator.Options = PasswordGenerator.Options()): String {
        val password = PasswordGenerator.generate(options)
        _generatedPassword.value = password
        return password
    }

    fun exportDatabase(uri: Uri) {
        runBackupAction { repository.exportDatabase(uri) }
    }

    fun prepareImport(uri: Uri) {
        runBusySideEffect {
            when (val result = repository.validateImportDatabase(uri)) {
                is DatabaseImportValidation.Error -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        successMessage = null,
                        errorMessage = result.message,
                        pendingImport = null
                    )
                }

                is DatabaseImportValidation.Success -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        successMessage = "导入文件校验通过",
                        errorMessage = null,
                        pendingImport = PendingImport(
                            uriString = result.uriString,
                            fileName = result.fileName,
                            fileSizeBytes = result.fileSizeBytes,
                            validationMessage = result.message
                        )
                    )
                }
            }
        }
    }

    fun importDatabase(confirmationText: String) {
        val pendingImport = _backupUiState.value.pendingImport
        if (pendingImport == null) {
            _backupUiState.value = _backupUiState.value.copy(
                successMessage = null,
                errorMessage = "请先选择并校验要导入的数据库文件"
            )
            return
        }

        runBackupAction(clearImportOnSuccess = true) {
            repository.importDatabase(Uri.parse(pendingImport.uriString), confirmationText)
        }
    }

    fun clearPendingImport() {
        _backupUiState.value = _backupUiState.value.copy(pendingImport = null)
    }

    fun updateRemoteBackupConfig(config: RemoteBackupConfig) {
        viewModelScope.launch {
            repository.updateRemoteBackupConfig(config)
            _backupUiState.value = _backupUiState.value.copy(
                successMessage = "WebDAV 配置已保存",
                errorMessage = null
            )
        }
    }

    fun loadRemoteDirectories(path: String, config: RemoteBackupConfig) {
        runBusySideEffect {
            _backupUiState.value = _backupUiState.value.copy(
                remoteDirectoryPath = normalizePath(path),
                remoteDirectoryError = null
            )

            when (val result = repository.fetchWebDavDirectories(path, config)) {
                is RemoteDirectoryResult.Error -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        remoteDirectories = emptyList(),
                        remoteDirectoryPath = normalizePath(path),
                        remoteDirectoryError = result.message
                    )
                }

                is RemoteDirectoryResult.Success -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        remoteDirectories = result.directories,
                        remoteDirectoryPath = normalizePath(result.currentPath),
                        remoteDirectoryError = null
                    )
                }
            }
        }
    }

    fun selectRemoteDirectory(path: String) {
        _backupUiState.value = _backupUiState.value.copy(
            remoteDirectoryPath = normalizePath(path),
            remoteDirectoryError = null
        )
    }

    fun clearRemoteDirectoryBrowser() {
        _backupUiState.value = _backupUiState.value.copy(
            remoteDirectoryPath = "",
            remoteDirectories = emptyList(),
            remoteDirectoryError = null
        )
    }

    fun saveAndUploadRemoteBackup(config: RemoteBackupConfig) {
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                successMessage = null,
                errorMessage = null
            )

            repository.updateRemoteBackupConfig(config)
            when (val result = repository.uploadDatabaseBackup(config)) {
                is BackupOperationResult.Success -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        isBusy = false,
                        successMessage = result.message,
                        errorMessage = null
                    )
                }

                is BackupOperationResult.Error -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        isBusy = false,
                        successMessage = null,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    fun clearBackupMessages() {
        _backupUiState.value = _backupUiState.value.copy(
            successMessage = null,
            errorMessage = null
        )
    }

    private fun runBackupAction(
        clearImportOnSuccess: Boolean = false,
        block: suspend () -> BackupOperationResult
    ) {
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                successMessage = null,
                errorMessage = null
            )

            when (val result = block()) {
                is BackupOperationResult.Success -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        isBusy = false,
                        successMessage = result.message,
                        errorMessage = null,
                        pendingImport = if (clearImportOnSuccess) null else _backupUiState.value.pendingImport
                    )
                }

                is BackupOperationResult.Error -> {
                    _backupUiState.value = _backupUiState.value.copy(
                        isBusy = false,
                        successMessage = null,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    private fun runBusySideEffect(block: suspend () -> Unit) {
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                successMessage = null,
                errorMessage = null
            )
            block()
            _backupUiState.value = _backupUiState.value.copy(isBusy = false)
        }
    }

    private fun normalizePath(path: String): String {
        return path.trim().trim('/').replace("\\", "/")
    }

    data class PendingImport(
        val uriString: String,
        val fileName: String,
        val fileSizeBytes: Long,
        val validationMessage: String
    )

    data class BackupUiState(
        val isBusy: Boolean = false,
        val successMessage: String? = null,
        val errorMessage: String? = null,
        val pendingImport: PendingImport? = null,
        val remoteDirectoryPath: String = "",
        val remoteDirectories: List<RemoteDirectoryItem> = emptyList(),
        val remoteDirectoryError: String? = null
    )

    sealed class CategoryOperationResult {
        abstract val message: String

        data class Success(override val message: String) : CategoryOperationResult()
        data class SuccessWithMigration(override val message: String) : CategoryOperationResult()
    }

    class Factory(private val repository: AccountRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(PasswordManagerViewModel::class.java)) {
                return PasswordManagerViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
