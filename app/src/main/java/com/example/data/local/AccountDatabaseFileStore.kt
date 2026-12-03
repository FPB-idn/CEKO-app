package com.example.data.local

import android.content.Context
import com.example.model.UserAccount
import com.example.model.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AccountDatabaseConfig(
    val accountAppsScriptUrl: String = "",
    val lastSyncEpochMs: Long = 0L
)

class AccountDatabaseFileStore(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val accountsFile: File = File(appContext.filesDir, ACCOUNT_DB_FILE_NAME)
    private val accountConfigFile: File = File(appContext.filesDir, ACCOUNT_CONFIG_FILE_NAME)

    private val _accountsFlow = MutableStateFlow<List<UserAccount>>(readAccountsSync())
    val accountsFlow: StateFlow<List<UserAccount>> = _accountsFlow.asStateFlow()

    private val _accountConfigFlow = MutableStateFlow(readConfigSync())
    val accountConfigFlow: StateFlow<AccountDatabaseConfig> = _accountConfigFlow.asStateFlow()

    private fun readAccountsSync(): List<UserAccount> {
        val local = if (accountsFile.exists()) {
            runCatching {
                val raw = accountsFile.readText(Charsets.UTF_8)
                if (raw.isBlank()) emptyList() else json.decodeFromString<List<UserAccount>>(raw)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (local.isNotEmpty()) return local

        val bundled = loadBundledAssetAccounts()
        if (bundled.isNotEmpty()) {
            runCatching { writeTextAtomic(accountsFile, json.encodeToString(bundled)) }
            return bundled
        }
        return emptyList()
    }

    private fun loadBundledAssetAccounts(): List<UserAccount> {
        val assetNames = listOf(
            ACCOUNT_DB_FILE_NAME,
            "ceko_accounts_database.csv",
            "topcer_accounts_database.csv"
        )
        for (name in assetNames) {
            val parsed = runCatching {
                val text = appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseAccountsFileContent(text)
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    suspend fun ensureBundledAccountsLoaded(): List<UserAccount> = mutex.withLock {
        val current = _accountsFlow.value
        if (current.isNotEmpty()) return current
        val bundled = withContext(Dispatchers.IO) { loadBundledAssetAccounts() }
        if (bundled.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                writeTextAtomic(accountsFile, json.encodeToString(bundled))
            }
            _accountsFlow.value = bundled
        }
        bundled
    }

    private fun readConfigSync(): AccountDatabaseConfig {
        if (!accountConfigFile.exists()) return AccountDatabaseConfig()
        return runCatching {
            val raw = accountConfigFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) AccountDatabaseConfig() else json.decodeFromString<AccountDatabaseConfig>(raw)
        }.getOrDefault(AccountDatabaseConfig())
    }

    suspend fun migrateFromLegacyIfNeeded(legacyUsers: List<UserAccount>) {
        if (legacyUsers.isEmpty()) return
        mutex.withLock {
            if (!accountsFile.exists() || readAccountsSync().isEmpty()) {
                writeTextAtomic(accountsFile, json.encodeToString(legacyUsers))
                _accountsFlow.value = legacyUsers
            }
        }
    }

    suspend fun saveAccounts(users: List<UserAccount>) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeTextAtomic(accountsFile, json.encodeToString(users))
            }
            _accountsFlow.value = users
        }
    }

    suspend fun saveAccountConfig(config: AccountDatabaseConfig) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeTextAtomic(accountConfigFile, json.encodeToString(config))
            }
            _accountConfigFlow.value = config
        }
    }

    private fun writeTextAtomic(target: File, content: String) {
        val parent = target.parentFile ?: appContext.filesDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val ACCOUNT_DB_FILE_NAME = "ceko_accounts_database.json"
        const val ACCOUNT_CONFIG_FILE_NAME = "ceko_accounts_config.json"

        fun exportAccountsToCsv(users: List<UserAccount>): String {
            val sb = StringBuilder()
            sb.appendLine("id,fullName,username,passwordHash,role,isActive,profilePhotoUri,createdAtMs")
            users.forEach { u ->
                val cols = listOf(
                    u.id,
                    u.fullName,
                    u.username,
                    u.passwordHash,
                    u.role.name,
                    u.isActive.toString(),
                    u.profilePhotoUri,
                    u.createdAtMs.toString()
                )
                sb.appendLine(cols.joinToString(",") { escapeCsv(it) })
            }
            return sb.toString()
        }

        fun parseAccountsFileContent(rawText: String): List<UserAccount> {
            val trimmed = rawText.removePrefix("\uFEFF").trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.startsWith("[")) {
                return Json { ignoreUnknownKeys = true }.decodeFromString<List<UserAccount>>(trimmed)
            }
            val lines = trimmed.lines().filter { it.isNotBlank() }
            if (lines.size < 2) return emptyList()
            val headers = parseCsvLine(lines.first()).map { it.trim().lowercase() }
            val result = mutableListOf<UserAccount>()
            for (i in 1 until lines.size) {
                val cols = parseCsvLine(lines[i])
                val map = headers.mapIndexed { idx, h -> h to cols.getOrElse(idx) { "" }.trim() }.toMap()
                val username = map["username"].orEmpty()
                val passwordHash = map["passwordhash"] ?: map["password_hash"].orEmpty()
                if (username.isBlank() || passwordHash.isBlank()) continue
                val roleRaw = map["role"].orEmpty()
                val role = if (roleRaw.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER
                val rawActive = (map["isactive"] ?: map["is_active"] ?: "true").trim()
                val isActive = !(rawActive.equals("false", ignoreCase = true) || rawActive == "0")
                val resolvedId = (map["id"] ?: map["uid"]).orEmpty().ifBlank { "usr-${username.hashCode()}" }
                val resolvedPhoto = (map["profilephotouri"] ?: map["profile_photo_uri"] ?: map["photo_url"]).orEmpty()
                val resolvedCreated = (map["createdatms"] ?: map["created_at_ms"])?.toLongOrNull()
                    ?: System.currentTimeMillis()
                val resolvedLastSeen = (map["lastseenepochms"] ?: map["last_seen_ms"])?.toLongOrNull() ?: 0L
                val lat = map["latitude"]?.toDoubleOrNull()
                val lng = map["longitude"]?.toDoubleOrNull()
                val locUpdated = (map["location_updated_at_ms"] ?: map["locationupdatedatms"])?.toLongOrNull() ?: 0L
                result.add(
                    UserAccount(
                        id = resolvedId,
                        fullName = (map["fullname"] ?: map["full_name"] ?: map["nama"]).orEmpty().ifBlank { username },
                        username = username,
                        passwordHash = passwordHash,
                        role = role,
                        isActive = isActive,
                        profilePhotoUri = resolvedPhoto,
                        createdAtMs = resolvedCreated,
                        lastSeenEpochMs = resolvedLastSeen,
                        latitude = lat,
                        longitude = lng,
                        locationUpdatedAtMs = locUpdated
                    )
                )
            }
            return result
        }

        private fun escapeCsv(value: String): String {
            val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
            return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
        }

        private fun parseCsvLine(line: String): List<String> {
            val out = mutableListOf<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < line.length && line[i + 1] == '"') {
                            sb.append('"')
                            i += 2
                            continue
                        } else {
                            inQuotes = false
                        }
                    } else {
                        sb.append(c)
                    }
                } else {
                    when (c) {
                        '"' -> inQuotes = true
                        ',' -> {
                            out.add(sb.toString())
                            sb.clear()
                        }
                        else -> sb.append(c)
                    }
                }
                i++
            }
            out.add(sb.toString())
            return out
        }
    }
}
