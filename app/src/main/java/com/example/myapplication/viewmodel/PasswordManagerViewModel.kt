package com.example.myapplication.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.Account
import com.example.myapplication.data.AccountRepository
import com.example.myapplication.data.Category
import com.example.myapplication.data.PasswordGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    val filteredAccounts: StateFlow<List<Account>> = MutableStateFlow(emptyList())

    private val _generatedPassword = MutableStateFlow("")
    val generatedPassword: StateFlow<String> = _generatedPassword.asStateFlow()

    private val _categoryOperationResult = MutableStateFlow<CategoryOperationResult?>(null)
    val categoryOperationResult: StateFlow<CategoryOperationResult?> = _categoryOperationResult.asStateFlow()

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
            }
        }
        viewModelScope.launch {
            searchQuery.collect { updateFilteredAccounts() }
        }
        viewModelScope.launch {
            selectedCategoryId.collect { updateFilteredAccounts() }
        }
    }

    private fun updateFilteredAccounts() {
        val query = _searchQuery.value.lowercase()
        val categoryId = _selectedCategoryId.value

        val filtered = _accounts.value.filter { account ->
            val matchesQuery = query.isEmpty() ||
                    account.title.lowercase().contains(query) ||
                    account.username.lowercase().contains(query) ||
                    account.website.lowercase().contains(query)

            val matchesCategory = categoryId == null || account.categoryId == categoryId

            matchesQuery && matchesCategory
        }
        (filteredAccounts as MutableStateFlow).value = filtered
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
            val category = Category.create(name)
            repository.addCategory(category)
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
            if (migratedCount > 0) {
                _categoryOperationResult.value = CategoryOperationResult.SuccessWithMigration(
                    "分类已删除，${migratedCount} 个账号已迁移至默认分类"
                )
            } else {
                _categoryOperationResult.value = CategoryOperationResult.Success("分类已删除")
            }
        }
    }

    fun clearCategoryOperationResult() {
        _categoryOperationResult.value = null
    }

    fun getCategoryById(categoryId: String): Category? {
        return _categories.value.find { it.id == categoryId }
    }

    fun generatePassword(options: PasswordGenerator.Options = PasswordGenerator.Options()): String {
        val password = PasswordGenerator.generate(options)
        _generatedPassword.value = password
        return password
    }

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
