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
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "password_manager")

class AccountRepository(private val context: Context) {

    private val gson = Gson()
    private val accountsKey = stringPreferencesKey("accounts")

    val accounts: Flow<List<Account>> = context.dataStore.data.map { preferences ->
        val json = preferences[accountsKey] ?: "[]"
        val type = object : TypeToken<List<Account>>() {}.type
        gson.fromJson(json, type) ?: emptyList()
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
        var result: Account? = null
        context.dataStore.data.map { preferences ->
            val currentList = getCurrentList(preferences)
            currentList.find { it.id == accountId }
        }.collect { result = it }
        return result
    }

    private fun getCurrentList(preferences: Preferences): List<Account> {
        val json = preferences[accountsKey] ?: "[]"
        val type = object : TypeToken<List<Account>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }
}
