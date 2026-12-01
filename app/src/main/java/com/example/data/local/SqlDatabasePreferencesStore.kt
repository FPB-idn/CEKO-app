package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.sqlPrefsDataStore by preferencesDataStore(name = "ceko_online_sql_prefs")

@Serializable
data class OnlineSqlConfig(
    val endpointUrl: String = "",
    val authToken: String = "",
    val lastSyncEpochMs: Long = 0L,
    val sqlAdminsCount: Int = 0,
    val sqlUsersCount: Int = 0,
    val sqlCustomersCount: Int = 0,
    val lastStatusMessage: String = ""
) {
    val isConfigured: Boolean
        get() = endpointUrl.isNotBlank() && authToken.isNotBlank()
}

class SqlDatabasePreferencesStore(private val context: Context) {

    private object Keys {
        val ENDPOINT_URL = stringPreferencesKey("online_sql_endpoint_url")
        val AUTH_TOKEN = stringPreferencesKey("online_sql_auth_token")
        val LAST_SYNC_MS = longPreferencesKey("online_sql_last_sync_ms")
        val ADMINS_COUNT = intPreferencesKey("online_sql_admins_count")
        val USERS_COUNT = intPreferencesKey("online_sql_users_count")
        val CUSTOMERS_COUNT = intPreferencesKey("online_sql_customers_count")
        val LAST_STATUS = stringPreferencesKey("online_sql_last_status")
    }

    companion object {
        const val DEFAULT_TURSO_ENDPOINT_URL = "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io"
    }

    fun buildDefaultConfig(): OnlineSqlConfig {
        val defaultUrl = BuildConfig.ONLINE_SQL_URL.trim().trim('"')
            .takeIf { it.isNotBlank() && it != "MY_ONLINE_SQL_URL" }
            ?: DEFAULT_TURSO_ENDPOINT_URL
        val defaultToken = BuildConfig.ONLINE_SQL_AUTH_TOKEN.trim().trim('"')
            .takeUnless { it == "MY_ONLINE_SQL_AUTH_TOKEN" }
            .orEmpty()
        return OnlineSqlConfig(
            endpointUrl = defaultUrl,
            authToken = defaultToken
        )
    }

    val sqlConfigFlow: Flow<OnlineSqlConfig> = context.sqlPrefsDataStore.data.map { prefs ->
        val defaults = buildDefaultConfig()
        OnlineSqlConfig(
            endpointUrl = prefs[Keys.ENDPOINT_URL]?.takeIf { it.isNotBlank() } ?: defaults.endpointUrl,
            authToken = prefs[Keys.AUTH_TOKEN]?.takeIf { it.isNotBlank() } ?: defaults.authToken,
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_MS] ?: 0L,
            sqlAdminsCount = prefs[Keys.ADMINS_COUNT] ?: 0,
            sqlUsersCount = prefs[Keys.USERS_COUNT] ?: 0,
            sqlCustomersCount = prefs[Keys.CUSTOMERS_COUNT] ?: 0,
            lastStatusMessage = prefs[Keys.LAST_STATUS].orEmpty()
        )
    }

    suspend fun saveCredentials(endpointUrl: String, authToken: String) {
        context.sqlPrefsDataStore.edit { prefs ->
            prefs[Keys.ENDPOINT_URL] = endpointUrl.trim()
            prefs[Keys.AUTH_TOKEN] = authToken.trim()
        }
    }

    suspend fun saveSyncStats(
        adminsCount: Int,
        usersCount: Int,
        customersCount: Int,
        statusMessage: String
    ) {
        context.sqlPrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_MS] = System.currentTimeMillis()
            prefs[Keys.ADMINS_COUNT] = adminsCount
            prefs[Keys.USERS_COUNT] = usersCount
            prefs[Keys.CUSTOMERS_COUNT] = customersCount
            prefs[Keys.LAST_STATUS] = statusMessage
        }
    }

    suspend fun clearAll() {
        context.sqlPrefsDataStore.edit { it.clear() }
    }
}
