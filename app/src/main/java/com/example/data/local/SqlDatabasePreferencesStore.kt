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
    val lastStatusMessage: String = "",
    val lastCustomerCursorMs: Long = 0L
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
        val LAST_CUSTOMER_CURSOR_MS = longPreferencesKey("online_sql_last_customer_cursor_ms")
    }

    companion object {
        const val DEFAULT_TURSO_ENDPOINT_URL = "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io"

        internal fun sanitizeUrl(raw: String?): String {
            val clean = raw.orEmpty().trim().trim('"')
            return if (clean.isBlank() ||
                clean.equals("MY_ONLINE_SQL_URL", ignoreCase = true) ||
                clean.equals("null", ignoreCase = true)
            ) "" else clean
        }

        internal fun sanitizeToken(raw: String?): String {
            val clean = raw.orEmpty().trim().trim('"')
            return if (clean.isBlank() ||
                clean.equals("MY_ONLINE_SQL_AUTH_TOKEN", ignoreCase = true) ||
                clean.equals("null", ignoreCase = true)
            ) "" else clean
        }
    }

    fun buildDefaultConfig(): OnlineSqlConfig {
        val defaultUrl = sanitizeUrl(BuildConfig.ONLINE_SQL_URL).ifBlank { DEFAULT_TURSO_ENDPOINT_URL }
        val defaultToken = sanitizeToken(BuildConfig.ONLINE_SQL_AUTH_TOKEN)
        return OnlineSqlConfig(
            endpointUrl = defaultUrl,
            authToken = defaultToken
        )
    }

    val sqlConfigFlow: Flow<OnlineSqlConfig> = context.sqlPrefsDataStore.data.map { prefs ->
        val defaults = buildDefaultConfig()
        OnlineSqlConfig(
            endpointUrl = sanitizeUrl(prefs[Keys.ENDPOINT_URL]).ifBlank { defaults.endpointUrl },
            authToken = sanitizeToken(prefs[Keys.AUTH_TOKEN]).ifBlank { defaults.authToken },
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_MS] ?: 0L,
            sqlAdminsCount = prefs[Keys.ADMINS_COUNT] ?: 0,
            sqlUsersCount = prefs[Keys.USERS_COUNT] ?: 0,
            sqlCustomersCount = prefs[Keys.CUSTOMERS_COUNT] ?: 0,
            lastStatusMessage = prefs[Keys.LAST_STATUS].orEmpty(),
            lastCustomerCursorMs = prefs[Keys.LAST_CUSTOMER_CURSOR_MS] ?: 0L
        )
    }

    suspend fun saveCredentials(endpointUrl: String, authToken: String) {
        val cleanUrl = sanitizeUrl(endpointUrl)
        val cleanToken = sanitizeToken(authToken)
        context.sqlPrefsDataStore.edit { prefs ->
            if (cleanUrl.isNotBlank()) prefs[Keys.ENDPOINT_URL] = cleanUrl else prefs.remove(Keys.ENDPOINT_URL)
            if (cleanToken.isNotBlank()) prefs[Keys.AUTH_TOKEN] = cleanToken else prefs.remove(Keys.AUTH_TOKEN)
        }
    }

    suspend fun saveSyncStats(
        adminsCount: Int,
        usersCount: Int,
        customersCount: Int,
        statusMessage: String,
        customerCursorMs: Long? = null
    ) {
        context.sqlPrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_MS] = System.currentTimeMillis()
            prefs[Keys.ADMINS_COUNT] = adminsCount
            prefs[Keys.USERS_COUNT] = usersCount
            prefs[Keys.CUSTOMERS_COUNT] = customersCount
            prefs[Keys.LAST_STATUS] = statusMessage
            if (customerCursorMs != null && customerCursorMs > 0L) {
                val prev = prefs[Keys.LAST_CUSTOMER_CURSOR_MS] ?: 0L
                prefs[Keys.LAST_CUSTOMER_CURSOR_MS] = maxOf(prev, customerCursorMs)
            }
        }
    }

    suspend fun updateCustomerCursor(customerCursorMs: Long, customersCount: Int? = null) {
        context.sqlPrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_MS] = System.currentTimeMillis()
            if (customerCursorMs > 0L) {
                val prev = prefs[Keys.LAST_CUSTOMER_CURSOR_MS] ?: 0L
                prefs[Keys.LAST_CUSTOMER_CURSOR_MS] = maxOf(prev, customerCursorMs)
            }
            if (customersCount != null) {
                prefs[Keys.CUSTOMERS_COUNT] = customersCount
            }
        }
    }

    suspend fun clearAll() {
        context.sqlPrefsDataStore.edit { it.clear() }
    }
}
