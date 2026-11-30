package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AuthSession
import com.example.model.UserAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.authDataStore by preferencesDataStore(name = "pelanggan_auth_prefs")

class AuthPreferencesStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val USERS_JSON = stringPreferencesKey("users_json")
        val ACTIVE_SESSION_JSON = stringPreferencesKey("active_session_json")
    }

    val usersFlow: Flow<List<UserAccount>> = context.authDataStore.data.map { prefs ->
        val raw = prefs[Keys.USERS_JSON] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<UserAccount>>(raw) }.getOrDefault(emptyList())
    }

    val sessionFlow: Flow<AuthSession?> = context.authDataStore.data.map { prefs ->
        val raw = prefs[Keys.ACTIVE_SESSION_JSON] ?: return@map null
        runCatching { json.decodeFromString<AuthSession>(raw) }.getOrNull()
    }

    suspend fun saveUsers(users: List<UserAccount>) {
        context.authDataStore.edit { prefs ->
            prefs[Keys.USERS_JSON] = json.encodeToString(users)
        }
    }

    suspend fun saveSession(session: AuthSession?) {
        context.authDataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.ACTIVE_SESSION_JSON)
            } else {
                prefs[Keys.ACTIVE_SESSION_JSON] = json.encodeToString(session)
            }
        }
    }
}
