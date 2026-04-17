package com.example.myapplication.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.Account
import com.example.myapplication.data.AccountRepository
import com.example.myapplication.data.PasswordGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PasswordManagerViewModel(private val repository: AccountRepository) : ViewModel() {

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<Account.Category?>(null)
    val selectedCategory: StateFlow<Account.Category?> = _selectedCategory.asStateFlow()

    val filteredAccounts: StateFlow<List<Account>> = MutableStateFlow(emptyList())

    private val _generatedPassword = MutableStateFlow("")
    val generatedPassword: StateFlow<String> = _generatedPassword.asStateFlow()

    init {
        viewModelScope.launch {
            repository.accounts.collect { list ->
                _accounts.value = list
                updateFilteredAccounts()
            }
        }
        viewModelScope.launch {
            searchQuery.collect { updateFilteredAccounts() }
        }
        viewModelScope.launch {
            selectedCategory.collect { updateFilteredAccounts() }
        }
    }

    private fun updateFilteredAccounts() {
        val query = _searchQuery.value.lowercase()
        val category = _selectedCategory.value

        val filtered = _accounts.value.filter { account ->
            val matchesQuery = query.isEmpty() ||
                    account.title.lowercase().contains(query) ||
                    account.username.lowercase().contains(query) ||
                    account.website.lowercase().contains(query)

            val matchesCategory = category == null || account.category == category

            matchesQuery && matchesCategory
        }
        (filteredAccounts as MutableStateFlow).value = filtered
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCategory(category: Account.Category?) {
        _selectedCategory.value = category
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

    fun generatePassword(options: PasswordGenerator.Options = PasswordGenerator.Options()): String {
        val password = PasswordGenerator.generate(options)
        _generatedPassword.value = password
        return password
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
