package com.example.myapplication.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "password_manager")

class AccountRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dbHelper = PasswordManagerDbHelper(appContext)
    private val gson = Gson()
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val accountsKey = stringPreferencesKey("accounts")
    private val categoriesKey = stringPreferencesKey("categories")

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    init {
        repositoryScope.launch {
            migrateFromDataStoreIfNeeded()
            emitAll()
        }
    }

    suspend fun addAccount(account: Account) {
        withContext(Dispatchers.IO) {
            dbHelper.insertAccount(account)
            refreshAccounts()
        }
    }

    suspend fun updateAccount(account: Account) {
        withContext(Dispatchers.IO) {
            dbHelper.updateAccount(account.copy(updatedAt = System.currentTimeMillis()))
            refreshAccounts()
        }
    }

    suspend fun deleteAccount(accountId: String) {
        withContext(Dispatchers.IO) {
            dbHelper.deleteAccount(accountId)
            refreshAccounts()
        }
    }

    suspend fun getAccountById(accountId: String): Account? {
        return withContext(Dispatchers.IO) {
            dbHelper.getAccountById(accountId)
        }
    }

    suspend fun addCategory(category: Category) {
        withContext(Dispatchers.IO) {
            dbHelper.insertCategory(category)
            refreshCategories()
        }
    }

    suspend fun updateCategory(category: Category) {
        withContext(Dispatchers.IO) {
            dbHelper.updateCategory(category)
            refreshCategories()
        }
    }

    suspend fun deleteCategory(categoryId: String): Int {
        return withContext(Dispatchers.IO) {
            val migratedCount = dbHelper.deleteCategoryAndMigrateAccounts(categoryId)
            emitAll()
            migratedCount
        }
    }

    suspend fun getCategoryById(categoryId: String): Category? {
        return withContext(Dispatchers.IO) {
            dbHelper.getCategoryById(categoryId)
        }
    }

    private suspend fun migrateFromDataStoreIfNeeded() {
        if (!dbHelper.shouldMigrate()) return

        val preferences = appContext.dataStore.data.first()
        val accountsJson = preferences[accountsKey] ?: "[]"
        val categoriesJson = preferences[categoriesKey] ?: "[]"

        val accountType = object : TypeToken<List<Account>>() {}.type
        val categoryType = object : TypeToken<List<Category>>() {}.type

        val oldAccounts = gson.fromJson<List<Account>>(accountsJson, accountType).orEmpty()
        val oldCategories = gson.fromJson<List<Category>>(categoriesJson, categoryType).orEmpty()

        if (oldAccounts.isEmpty() && oldCategories.isEmpty()) return

        dbHelper.replaceAll(
            accounts = oldAccounts,
            categories = oldCategories.ifEmpty { listOf(Category.createDefault()) }
        )

        appContext.dataStore.edit { mutablePreferences ->
            mutablePreferences.remove(accountsKey)
            mutablePreferences.remove(categoriesKey)
        }
    }

    private suspend fun emitAll() {
        refreshCategories()
        refreshAccounts()
    }

    private fun refreshAccounts() {
        _accounts.value = dbHelper.getAllAccounts()
    }

    private fun refreshCategories() {
        _categories.value = dbHelper.getAllCategories()
    }
}
