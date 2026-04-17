package com.example.myapplication.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "password_manager")

class AccountRepository(private val context: Context) {

    private val gson = Gson()
    private val accountsKey = stringPreferencesKey("accounts")
    private val categoriesKey = stringPreferencesKey("categories")

    val accounts: Flow<List<Account>> = context.dataStore.data.map { preferences ->
        val json = preferences[accountsKey] ?: "[]"
        val type = object : TypeToken<List<Account>>() {}.type
        gson.fromJson(json, type) ?: emptyList()
    }

    val categories: Flow<List<Category>> = context.dataStore.data.map { preferences ->
        val json = preferences[categoriesKey] ?: "[]"
        val type = object : TypeToken<List<Category>>() {}.type
        val loadedCategories = gson.fromJson<List<Category>>(json, type) ?: emptyList()
        // 确保默认分类存在
        if (loadedCategories.none { it.isDefault }) {
            listOf(Category.createDefault()) + loadedCategories
        } else {
            loadedCategories
        }
    }

    suspend fun addAccount(account: Account) {
        context.dataStore.edit { preferences ->
            val currentList = getCurrentList(preferences)
            val updatedList = currentList + account
            preferences[accountsKey] = gson.toJson(updatedList)
        }
    }

    suspend fun updateAccount(account: Account) {
        context.dataStore.edit { preferences ->
            val currentList = getCurrentList(preferences)
            val updatedList = currentList.map {
                if (it.id == account.id) account.copy(updatedAt = System.currentTimeMillis()) else it
            }
            preferences[accountsKey] = gson.toJson(updatedList)
        }
    }

    suspend fun deleteAccount(accountId: String) {
        context.dataStore.edit { preferences ->
            val currentList = getCurrentList(preferences)
            val updatedList = currentList.filter { it.id != accountId }
            preferences[accountsKey] = gson.toJson(updatedList)
        }
    }

    suspend fun getAccountById(accountId: String): Account? {
        return accounts.first().find { it.id == accountId }
    }

    suspend fun addCategory(category: Category) {
        context.dataStore.edit { preferences ->
            val currentList = getCurrentCategories(preferences)
            if (currentList.none { it.name == category.name }) {
                preferences[categoriesKey] = gson.toJson(currentList + category)
            }
        }
    }

    suspend fun updateCategory(category: Category) {
        context.dataStore.edit { preferences ->
            val currentList = getCurrentCategories(preferences)
            val updatedList = currentList.map {
                if (it.id == category.id) category else it
            }
            preferences[categoriesKey] = gson.toJson(updatedList)
        }
    }

    suspend fun deleteCategory(categoryId: String): Int {
        if (categoryId == Category.DEFAULT_CATEGORY_ID) {
            return 0 // 不能删除默认分类
        }

        var migratedCount = 0

        context.dataStore.edit { preferences ->
            val categories = getCurrentCategories(preferences)
            val accounts = getCurrentList(preferences)

            // 统计需要迁移的账号数量
            val accountsToMigrate = accounts.filter { it.categoryId == categoryId }
            migratedCount = accountsToMigrate.size

            // 将账号迁移到默认分类
            val updatedAccounts = accounts.map { account ->
                if (account.categoryId == categoryId) {
                    account.copy(categoryId = Category.DEFAULT_CATEGORY_ID, updatedAt = System.currentTimeMillis())
                } else {
                    account
                }
            }

            // 删除分类
            val updatedCategories = categories.filter { it.id != categoryId }

            preferences[accountsKey] = gson.toJson(updatedAccounts)
            preferences[categoriesKey] = gson.toJson(updatedCategories)
        }

        return migratedCount
    }

    suspend fun getCategoryById(categoryId: String): Category? {
        return categories.first().find { it.id == categoryId }
    }

    private fun getCurrentList(preferences: Preferences): List<Account> {
        val json = preferences[accountsKey] ?: "[]"
        val type = object : TypeToken<List<Account>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }

    private fun getCurrentCategories(preferences: Preferences): List<Category> {
        val json = preferences[categoriesKey] ?: "[]"
        val type = object : TypeToken<List<Category>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }
}
