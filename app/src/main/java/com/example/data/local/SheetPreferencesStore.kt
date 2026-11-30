package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.Customer
import com.example.model.SheetConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.sheetDataStore by preferencesDataStore(name = "pelanggan_map_prefs")

class SheetPreferencesStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val SHEET_CONFIG = stringPreferencesKey("sheet_config_json")
        val CACHED_CUSTOMERS = stringPreferencesKey("cached_customers_json")
    }

    val sheetConfigFlow: Flow<SheetConfig> = context.sheetDataStore.data.map { prefs ->
        val raw = prefs[Keys.SHEET_CONFIG] ?: return@map SheetConfig()
        runCatching { json.decodeFromString<SheetConfig>(raw) }.getOrDefault(SheetConfig())
    }

    val cachedCustomersFlow: Flow<List<Customer>> = context.sheetDataStore.data.map { prefs ->
        val raw = prefs[Keys.CACHED_CUSTOMERS] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<Customer>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveSyncSnapshot(config: SheetConfig, customers: List<Customer>) {
        context.sheetDataStore.edit { prefs ->
            prefs[Keys.SHEET_CONFIG] = json.encodeToString(config)
            prefs[Keys.CACHED_CUSTOMERS] = json.encodeToString(customers)
        }
    }

    suspend fun clearAll() {
        context.sheetDataStore.edit { prefs ->
            prefs.remove(Keys.SHEET_CONFIG)
            prefs.remove(Keys.CACHED_CUSTOMERS)
        }
    }
}
