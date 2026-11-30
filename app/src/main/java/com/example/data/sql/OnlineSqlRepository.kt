package com.example.data.sql

import com.example.data.local.OnlineSqlConfig
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.Customer
import com.example.model.ToNotificationEvent
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.PasswordHasher
import java.io.BufferedWriter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SqlUserRecord(
    val uid: String,
    val email: String,
    val fullName: String,
    val username: String,
    val passwordHash: String = "",
    val role: UserRole,
    val isActive: Boolean,
    val photoUrl: String,
    val workspaceId: String,
    val lastSeenMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val grantedBy: String = ""
)

data class SqlSyncCounts(
    val adminsCount: Int,
    val usersCount: Int,
    val customersCount: Int
)

/**
 * Executes parameterized SQL DDL & DML statements over HTTPS against an online
 * LibSQL / Turso HTTP Pipeline endpoint (`/v2/pipeline`), maintaining synchronized
 * `admins`, `users`, and `customers` SQL tables.
 */
class OnlineSqlRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    fun normalizePipelineUrl(rawUrl: String): String {
        val clean = rawUrl.trim().removeSuffix("/")
        if (clean.isBlank()) return ""
        val httpsUrl = when {
            clean.startsWith("libsql://", ignoreCase = true) ->
                "https://" + clean.substring("libsql://".length)
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("http://", ignoreCase = true) ->
                throw SecurityException("Endpoint SQL Online harus menggunakan HTTPS atau libsql://.")
            else -> "https://$clean"
        }
        return if (httpsUrl.endsWith("/v2/pipeline", ignoreCase = true)) {
            httpsUrl
        } else {
            "$httpsUrl/v2/pipeline"
        }
    }

    suspend fun ensureSchema(config: OnlineSqlConfig): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stmts = listOf(
                SqlStatement(CREATE_ADMINS_TABLE_SQL),
                SqlStatement(CREATE_USERS_TABLE_SQL),
                SqlStatement(CREATE_CUSTOMERS_TABLE_SQL),
                SqlStatement(CREATE_CHAT_MESSAGES_TABLE_SQL),
                SqlStatement(CREATE_CHAT_SETTINGS_TABLE_SQL),
                SqlStatement(CREATE_ADMIN_NOTIFICATIONS_TABLE_SQL),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_users_username ON users(username);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_nama ON customers(nama);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_idpel ON customers(id_pelanggan);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_dlpd ON customers(kategori_dlpd);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_gardu ON customers(gardu);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_admin_notif_ws ON admin_notifications(workspace_id, created_at_ms);")
            )
            executePipeline(config, stmts)
            // Safe idempotent migrations for pre-existing tables
            val migrations = listOf(
                "ALTER TABLE users ADD COLUMN password_hash TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspection_status TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspection_reason TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspected_by TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspected_at_ms INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_message_id TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_name TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_username TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_text TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN mentioned_usernames TEXT DEFAULT '';"
            )
            migrations.forEach { alterSql ->
                runCatching {
                    executePipeline(config, listOf(SqlStatement(alterSql)))
                }
            }
            Unit
        }
    }

    suspend fun syncAllEntities(
        config: OnlineSqlConfig,
        workspaceId: String,
        sqlUsers: List<SqlUserRecord>,
        customers: List<Customer>,
        chatMessages: List<ChatMessage> = emptyList(),
        onProgress: suspend (doneCustomers: Int, totalCustomers: Int) -> Unit = { _, _ -> }
    ): Result<SqlSyncCounts> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()

            val adminStatements = mutableListOf<SqlStatement>()

            sqlUsers.forEach { u ->
                adminStatements.add(buildUpsertUserStatement(workspaceId, u))
                if (u.role == UserRole.ADMIN && u.isActive) {
                    adminStatements.add(buildUpsertAdminStatement(u))
                } else {
                    adminStatements.add(
                        SqlStatement(
                            sql = "DELETE FROM admins WHERE uid = ?",
                            args = listOf(sqlText(u.uid))
                        )
                    )
                }
            }

            if (adminStatements.isNotEmpty()) {
                adminStatements.chunked(40).forEach { batch ->
                    executePipeline(config, batch)
                }
            }

            if (chatMessages.isNotEmpty()) {
                chatMessages.chunked(80).forEach { chunk ->
                    executePipeline(config, chunk.map { buildUpsertChatMessageStatement(workspaceId, it) })
                }
            }

            if (customers.isNotEmpty()) {
                var uploaded = 0
                val total = customers.size
                customers.chunked(120).forEach { chunk ->
                    val custStmts = chunk.map { buildUpsertCustomerStatement(it) }
                    executePipeline(config, custStmts)
                    uploaded += chunk.size
                    onProgress(uploaded, total)
                }
            }

            fetchTableCounts(config).getOrThrow()
        }
    }

    suspend fun upsertChatMessage(
        config: OnlineSqlConfig,
        workspaceId: String,
        message: ChatMessage
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Result.success(Unit)
        runCatching {
            ensureSchema(config).getOrThrow()
            executePipeline(config, listOf(buildUpsertChatMessageStatement(workspaceId, message)))
            Unit
        }
    }

    suspend fun clearChatMessages(config: OnlineSqlConfig, workspaceId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) return@withContext Result.success(Unit)
            runCatching {
                ensureSchema(config).getOrThrow()
                executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            sql = "DELETE FROM chat_messages WHERE workspace_id = ?",
                            args = listOf(sqlText(workspaceId))
                        )
                    )
                )
                Unit
            }
        }

    suspend fun syncSingleUserAndAdmin(
        config: OnlineSqlConfig,
        workspaceId: String,
        record: SqlUserRecord
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Result.success(Unit)
        runCatching {
            ensureSchema(config).getOrThrow()
            val stmts = mutableListOf(buildUpsertUserStatement(workspaceId, record))
            if (record.role == UserRole.ADMIN && record.isActive) {
                stmts.add(buildUpsertAdminStatement(record))
            } else {
                stmts.add(
                    SqlStatement(
                        sql = "DELETE FROM admins WHERE uid = ?",
                        args = listOf(sqlText(record.uid))
                    )
                )
            }
            executePipeline(config, stmts)
            Unit
        }
    }

    suspend fun deleteUserAndAdmin(config: OnlineSqlConfig, uid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) return@withContext Result.success(Unit)
            runCatching {
                executePipeline(
                    config,
                    listOf(
                        SqlStatement("DELETE FROM admins WHERE uid = ?", listOf(sqlText(uid))),
                        SqlStatement("DELETE FROM users WHERE uid = ?", listOf(sqlText(uid)))
                    )
                )
                Unit
            }
        }

    suspend fun upsertCustomer(config: OnlineSqlConfig, customer: Customer): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) return@withContext Result.success(Unit)
            runCatching {
                ensureSchema(config).getOrThrow()
                executePipeline(config, listOf(buildUpsertCustomerStatement(customer)))
                Unit
            }
        }

    suspend fun deleteCustomer(config: OnlineSqlConfig, customerId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) return@withContext Result.success(Unit)
            runCatching {
                executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            sql = "DELETE FROM customers WHERE id = ? OR id_pelanggan = ?",
                            args = listOf(sqlText(customerId), sqlText(customerId))
                        )
                    )
                )
                Unit
            }
        }

    suspend fun fetchCustomersFromSql(
        config: OnlineSqlConfig,
        pageSize: Int = 2_000,
        maxTotal: Int = 100_000,
        onPageLoaded: suspend (loadedSoFar: Int) -> Unit = {}
    ): Result<List<Customer>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val all = ArrayList<Customer>()
                var offset = 0
                while (all.size < maxTotal) {
                    val results = executePipeline(
                        config,
                        listOf(
                            SqlStatement(
                                sql = """
                                SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                                       telepon, email, merek_kwh, nomor_kwh, kategori_dlpd, sub_dlpd,
                                       tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
                                       inspection_status, inspection_reason, inspected_by, inspected_at_ms
                                FROM customers
                                ORDER BY id ASC
                                LIMIT ? OFFSET ?
                                """.trimIndent(),
                                args = listOf(sqlInt(pageSize.toLong()), sqlInt(offset.toLong()))
                            )
                        )
                    )
                    val rows = results.firstOrNull()?.rows ?: emptyList()
                    if (rows.isEmpty()) break

                    val page = rows.mapNotNull { row ->
                        val id = row.stringOrNull(0) ?: return@mapNotNull null
                        val nama = row.stringOrNull(3).orEmpty().ifBlank { "Pelanggan TO" }
                        val dlpd = row.stringOrNull(13).orEmpty().ifBlank { "Normal" }
                        Customer(
                            id = id,
                            no = row.stringOrNull(1).orEmpty(),
                            idPelanggan = row.stringOrNull(2).orEmpty(),
                            name = nama,
                            address = row.stringOrNull(4).orEmpty(),
                            tarif = row.stringOrNull(5).orEmpty(),
                            daya = row.stringOrNull(6).orEmpty(),
                            gardu = row.stringOrNull(7).orEmpty(),
                            tiang = row.stringOrNull(8).orEmpty(),
                            phone = row.stringOrNull(9).orEmpty(),
                            email = row.stringOrNull(10).orEmpty(),
                            category = dlpd,
                            merekKwh = row.stringOrNull(11).orEmpty(),
                            nomorKwh = row.stringOrNull(12).orEmpty(),
                            kategoriDlpd = dlpd,
                            subDlpd = row.stringOrNull(14).orEmpty(),
                            tanggalTerakhirDiperiksa = row.stringOrNull(15).orEmpty(),
                            latitude = row.doubleOrNull(16),
                            longitude = row.doubleOrNull(17),
                            mapsUrl = row.stringOrNull(18).orEmpty(),
                            housePhotoUrl = row.stringOrNull(19).orEmpty(),
                            notes = row.stringOrNull(20).orEmpty(),
                            inspectionStatus = row.stringOrNull(21).orEmpty(),
                            inspectionReason = row.stringOrNull(22).orEmpty(),
                            inspectedBy = row.stringOrNull(23).orEmpty(),
                            inspectedAtMs = row.longOrZero(24)
                        )
                    }
                    all.addAll(page)
                    onPageLoaded(all.size)
                    if (rows.size < pageSize) break
                    offset += pageSize
                }
                all
            }
        }

    suspend fun fetchTableCounts(config: OnlineSqlConfig): Result<SqlSyncCounts> =
        withContext(Dispatchers.IO) {
            runCatching {
                val results = executePipeline(
                    config,
                    listOf(
                        SqlStatement("SELECT COUNT(*) FROM admins"),
                        SqlStatement("SELECT COUNT(*) FROM users"),
                        SqlStatement("SELECT COUNT(*) FROM customers")
                    )
                )
                SqlSyncCounts(
                    adminsCount = results.getOrNull(0)?.rows?.firstOrNull()?.intOrZero(0) ?: 0,
                    usersCount = results.getOrNull(1)?.rows?.firstOrNull()?.intOrZero(0) ?: 0,
                    customersCount = results.getOrNull(2)?.rows?.firstOrNull()?.intOrZero(0) ?: 0
                )
            }
        }

    suspend fun fetchCustomerCountFromSql(config: OnlineSqlConfig): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val results = executePipeline(config, listOf(SqlStatement("SELECT COUNT(*) FROM customers")))
                results.firstOrNull()?.rows?.firstOrNull()?.intOrZero(0) ?: 0
            }
        }

    suspend fun fetchUsersFromSql(config: OnlineSqlConfig): Result<List<UserAccount>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val results = executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            """
                            SELECT uid, full_name, username, password_hash, role, is_active, photo_url, created_at_ms, last_seen_ms
                            FROM users
                            ORDER BY full_name ASC
                            """.trimIndent()
                        )
                    )
                )
                val rows = results.firstOrNull()?.rows ?: emptyList()
                rows.mapNotNull { row ->
                    val uid = row.stringOrNull(0) ?: return@mapNotNull null
                    val fullName = row.stringOrNull(1).orEmpty().ifBlank { "Pengguna" }
                    val username = row.stringOrNull(2).orEmpty().ifBlank { uid }
                    val passwordHash = row.stringOrNull(3).orEmpty()
                    val roleStr = row.stringOrNull(4).orEmpty()
                    val role = if (roleStr.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER
                    val isActive = row.intOrZero(5) != 0
                    val photoUrl = row.stringOrNull(6).orEmpty()
                    val createdAtMs = row.longOrZero(7)
                    val lastSeenMs = row.longOrZero(8)
                    UserAccount(
                        id = uid,
                        fullName = fullName,
                        username = username,
                        passwordHash = passwordHash,
                        role = role,
                        isActive = isActive,
                        profilePhotoUri = photoUrl,
                        createdAtMs = createdAtMs,
                        lastSeenEpochMs = lastSeenMs
                    )
                }
            }
        }

    suspend fun authenticateUserInSql(
        config: OnlineSqlConfig,
        username: String,
        rawPassword: String
    ): Result<UserAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUsername = username.trim().lowercase(Locale.US)
            require(cleanUsername.isNotBlank()) { "Username wajib diisi." }
            require(rawPassword.isNotBlank()) { "Password wajib diisi." }
            ensureSchema(config).getOrThrow()

            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            SELECT uid, full_name, username, password_hash, role, is_active, photo_url, created_at_ms, last_seen_ms
                            FROM users
                            WHERE LOWER(username) = ?
                            LIMIT 1
                        """.trimIndent(),
                        args = listOf(sqlText(cleanUsername))
                    )
                )
            )
            val row = results.firstOrNull()?.rows?.firstOrNull()
                ?: throw IllegalStateException("Username atau password tidak sesuai.")

            val uid = row.stringOrNull(0)
                ?: throw IllegalStateException("Data akun tidak valid.")
            val fullName = row.stringOrNull(1).orEmpty().ifBlank { cleanUsername }
            val resolvedUsername = row.stringOrNull(2).orEmpty().ifBlank { cleanUsername }
            val storedHash = row.stringOrNull(3).orEmpty()
            val roleStr = row.stringOrNull(4).orEmpty()
            val role = if (roleStr.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER
            val isActive = row.intOrZero(5) != 0
            val photoUrl = row.stringOrNull(6).orEmpty()
            val createdAtMs = row.longOrZero(7)

            if (storedHash.isBlank() || !PasswordHasher.verifyPassword(rawPassword, storedHash)) {
                throw IllegalStateException("Username atau password tidak sesuai.")
            }
            if (!isActive) {
                throw IllegalStateException("Akun ini dinonaktifkan oleh Admin.")
            }

            val nowMs = System.currentTimeMillis()
            runCatching {
                executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            sql = "UPDATE users SET last_seen_ms = ?, updated_at_ms = ? WHERE uid = ?",
                            args = listOf(sqlInt(nowMs), sqlInt(nowMs), sqlText(uid))
                        )
                    )
                )
            }

            UserAccount(
                id = uid,
                fullName = fullName,
                username = resolvedUsername,
                passwordHash = storedHash,
                role = role,
                isActive = true,
                profilePhotoUri = photoUrl,
                createdAtMs = createdAtMs,
                lastSeenEpochMs = nowMs
            )
        }
    }

    suspend fun touchUserPresenceInSql(config: OnlineSqlConfig, uid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured || uid.isBlank()) return@withContext Result.success(Unit)
            runCatching {
                val now = System.currentTimeMillis()
                executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            sql = "UPDATE users SET last_seen_ms = ? WHERE uid = ?",
                            args = listOf(sqlInt(now), sqlText(uid))
                        )
                    )
                )
                Unit
            }
        }

    suspend fun fetchChatMessagesFromSql(
        config: OnlineSqlConfig,
        workspaceId: String,
        limit: Int = 300
    ): Result<List<ChatMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            SELECT id, sender_id, sender_name, sender_username, sender_role,
                                   message, is_question, referenced_id_pel, referenced_customer_name,
                                   reply_to_message_id, reply_to_sender_name, reply_to_sender_username,
                                   reply_to_text, mentioned_usernames, timestamp_ms
                            FROM chat_messages
                            WHERE workspace_id = ?
                            ORDER BY timestamp_ms DESC
                            LIMIT ?
                        """.trimIndent(),
                        args = listOf(sqlText(workspaceId), sqlInt(limit.toLong()))
                    )
                )
            )
            val rows = results.firstOrNull()?.rows ?: emptyList()
            rows.mapNotNull { row ->
                val id = row.stringOrNull(0) ?: return@mapNotNull null
                val senderId = row.stringOrNull(1).orEmpty()
                val senderName = row.stringOrNull(2).orEmpty().ifBlank { "Petugas" }
                val senderUsername = row.stringOrNull(3).orEmpty()
                val roleStr = row.stringOrNull(4).orEmpty()
                val senderRole = if (roleStr.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER
                val msg = row.stringOrNull(5).orEmpty()
                val isQuestion = row.intOrZero(6) != 0
                val refIdPel = row.stringOrNull(7).orEmpty()
                val refName = row.stringOrNull(8).orEmpty()
                val replyId = row.stringOrNull(9).orEmpty()
                val replySender = row.stringOrNull(10).orEmpty()
                val replyUsername = row.stringOrNull(11).orEmpty()
                val replyText = row.stringOrNull(12).orEmpty()
                val mentionsRaw = row.stringOrNull(13).orEmpty()
                val mentions = mentionsRaw.split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                val ts = row.longOrZero(14)
                ChatMessage(
                    id = id,
                    senderId = senderId,
                    senderName = senderName,
                    senderUsername = senderUsername,
                    senderRole = senderRole,
                    senderPhotoUri = "",
                    message = msg,
                    isQuestion = isQuestion,
                    referencedIdPel = refIdPel,
                    referencedCustomerName = refName,
                    replyToMessageId = replyId,
                    replyToSenderName = replySender,
                    replyToSenderUsername = replyUsername,
                    replyToText = replyText,
                    mentionedUsernames = mentions,
                    timestampMs = ts
                )
            }.sortedBy { it.timestampMs }
        }
    }

    suspend fun insertAdminNotification(
        config: OnlineSqlConfig,
        workspaceId: String,
        event: ToNotificationEvent,
        idPelanggan: String,
        customerName: String,
        actorUsername: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Result.success(Unit)
        runCatching {
            ensureSchema(config).getOrThrow()
            executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            INSERT INTO admin_notifications (
                                id, workspace_id, customer_id, id_pelanggan, customer_name,
                                status, reason, actor_name, actor_username, created_at_ms
                            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            ON CONFLICT(id) DO NOTHING
                        """.trimIndent(),
                        args = listOf(
                            sqlText(event.id),
                            sqlText(workspaceId),
                            sqlText(event.customerId),
                            sqlText(idPelanggan),
                            sqlText(customerName),
                            sqlText(event.statusLabel),
                            sqlText(event.reason),
                            sqlText(event.actorName),
                            sqlText(actorUsername),
                            sqlInt(event.timestampMs)
                        )
                    )
                )
            )
            Unit
        }
    }

    suspend fun fetchAdminNotifications(
        config: OnlineSqlConfig,
        workspaceId: String,
        limit: Int = 50
    ): Result<List<ToNotificationEvent>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            SELECT id, customer_id, id_pelanggan, customer_name, status, reason, actor_name, created_at_ms
                            FROM admin_notifications
                            WHERE workspace_id = ?
                            ORDER BY created_at_ms DESC
                            LIMIT ?
                        """.trimIndent(),
                        args = listOf(sqlText(workspaceId), sqlInt(limit.toLong()))
                    )
                )
            )
            val rows = results.firstOrNull()?.rows ?: emptyList()
            rows.mapNotNull { row ->
                val id = row.stringOrNull(0) ?: return@mapNotNull null
                val customerId = row.stringOrNull(1).orEmpty()
                val idPel = row.stringOrNull(2).orEmpty()
                val customerName = row.stringOrNull(3).orEmpty().ifBlank { "Pelanggan TO" }
                val statusLabel = row.stringOrNull(4).orEmpty().ifBlank { "Dikerjakan" }
                val reason = row.stringOrNull(5).orEmpty()
                val actorName = row.stringOrNull(6).orEmpty().ifBlank { "Petugas" }
                val ts = row.longOrZero(7)
                val idSuffix = if (idPel.isNotBlank()) " ($idPel)" else ""
                val msg = buildString {
                    append("$actorName menandai $customerName$idSuffix • $statusLabel")
                    if (reason.isNotBlank()) append("\nAlasan: $reason")
                }
                ToNotificationEvent(
                    id = id,
                    title = "TO Dikerjakan: $statusLabel",
                    message = msg,
                    addedCount = 1,
                    timestampMs = ts,
                    isRead = false,
                    eventType = "TO_INSPECTED",
                    customerId = customerId,
                    statusLabel = statusLabel,
                    reason = reason,
                    actorName = actorName
                )
            }
        }
    }

    suspend fun fetchChatSettingsFromSql(
        config: OnlineSqlConfig,
        workspaceId: String
    ): Result<ChatCommunityState> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            SELECT chat_disabled, disabled_by, disabled_notice, updated_at_ms
                            FROM chat_settings
                            WHERE workspace_id = ?
                            LIMIT 1
                        """.trimIndent(),
                        args = listOf(sqlText(workspaceId))
                    )
                )
            )
            val row = results.firstOrNull()?.rows?.firstOrNull()
                ?: return@runCatching ChatCommunityState()
            ChatCommunityState(
                isChatDisabled = row.intOrZero(0) != 0,
                disabledBy = row.stringOrNull(1).orEmpty(),
                disabledNotice = row.stringOrNull(2).orEmpty(),
                updatedAtMs = row.longOrZero(3)
            )
        }
    }

    suspend fun upsertChatSettingsInSql(
        config: OnlineSqlConfig,
        workspaceId: String,
        state: ChatCommunityState
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Result.success(Unit)
        runCatching {
            ensureSchema(config).getOrThrow()
            executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            INSERT INTO chat_settings (workspace_id, chat_disabled, disabled_by, disabled_notice, updated_at_ms)
                            VALUES (?, ?, ?, ?, ?)
                            ON CONFLICT(workspace_id) DO UPDATE SET
                                chat_disabled = excluded.chat_disabled,
                                disabled_by = excluded.disabled_by,
                                disabled_notice = excluded.disabled_notice,
                                updated_at_ms = excluded.updated_at_ms
                        """.trimIndent(),
                        args = listOf(
                            sqlText(workspaceId),
                            sqlInt(if (state.isChatDisabled) 1L else 0L),
                            sqlText(state.disabledBy),
                            sqlText(state.disabledNotice),
                            sqlInt(state.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis())
                        )
                    )
                )
            )
            Unit
        }
    }

    fun writeSqlDumpToWriter(
        writer: BufferedWriter,
        workspaceId: String,
        users: List<SqlUserRecord>,
        customers: List<Customer>,
        chatMessages: List<ChatMessage> = emptyList(),
        includeAccounts: Boolean = true,
        sourceComment: String = "Database Online CEKO"
    ) {
        val nowMs = System.currentTimeMillis()
        writer.appendLine("-- CEKO - Cek TO (ULP CICURUG P2TL) SQL Database Export")
        writer.appendLine("-- Sumber: $sourceComment")
        writer.appendLine()
        if (includeAccounts) {
            writer.appendLine(CREATE_ADMINS_TABLE_SQL)
            writer.appendLine()
            writer.appendLine(CREATE_USERS_TABLE_SQL)
            writer.appendLine()
        }
        writer.appendLine(CREATE_CUSTOMERS_TABLE_SQL)
        writer.appendLine("CREATE INDEX IF NOT EXISTS idx_customers_nama ON customers(nama);")
        writer.appendLine("CREATE INDEX IF NOT EXISTS idx_customers_idpel ON customers(id_pelanggan);")
        writer.appendLine("CREATE INDEX IF NOT EXISTS idx_customers_dlpd ON customers(kategori_dlpd);")
        writer.appendLine("CREATE INDEX IF NOT EXISTS idx_customers_gardu ON customers(gardu);")
        writer.appendLine()
        if (includeAccounts) {
            writer.appendLine(CREATE_CHAT_MESSAGES_TABLE_SQL)
            writer.appendLine()

            val admins = users.filter { it.role == UserRole.ADMIN && it.isActive }
            writer.appendLine("-- Registered Admins (${admins.size})")
            admins.forEach { a ->
                writer.appendLine(
                    "INSERT INTO admins (uid, email, full_name, granted_by, is_active, created_at_ms, updated_at_ms) " +
                        "VALUES (${sqlLit(a.uid)}, ${sqlLit(a.email)}, ${sqlLit(a.fullName)}, " +
                        "${sqlLit(a.grantedBy.ifBlank { a.uid })}, 1, ${a.createdAtMs}, ${a.updatedAtMs}) " +
                        "ON CONFLICT(uid) DO UPDATE SET email=excluded.email, full_name=excluded.full_name, is_active=1, updated_at_ms=excluded.updated_at_ms;"
                )
            }
            writer.appendLine()

            writer.appendLine("-- Registered Users (${users.size})")
            users.forEach { u ->
                writer.appendLine(
                    "INSERT INTO users (uid, email, full_name, username, password_hash, role, is_active, photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms) " +
                        "VALUES (${sqlLit(u.uid)}, ${sqlLit(u.email)}, ${sqlLit(u.fullName)}, ${sqlLit(u.username)}, ${sqlLit(u.passwordHash)}, " +
                        "${sqlLit(u.role.name)}, ${if (u.isActive) 1 else 0}, ${sqlLit(u.photoUrl)}, ${sqlLit(workspaceId)}, " +
                        "${u.lastSeenMs}, ${u.createdAtMs}, ${u.updatedAtMs}) " +
                        "ON CONFLICT(uid) DO UPDATE SET email=excluded.email, full_name=excluded.full_name, username=excluded.username, password_hash=CASE WHEN excluded.password_hash != '' THEN excluded.password_hash ELSE users.password_hash END, role=excluded.role, is_active=excluded.is_active, last_seen_ms=excluded.last_seen_ms, updated_at_ms=excluded.updated_at_ms;"
                )
            }
            writer.appendLine()
        }

        writer.appendLine("-- Registered TO Customers (${customers.size})")
        writer.appendLine("BEGIN TRANSACTION;")
        customers.forEachIndexed { idx, c ->
            val latLit = c.latitude?.toString() ?: "NULL"
            val lngLit = c.longitude?.toString() ?: "NULL"
            writer.appendLine(
                "INSERT INTO customers (id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang, telepon, email, merek_kwh, nomor_kwh, kategori_dlpd, sub_dlpd, tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan, inspection_status, inspection_reason, inspected_by, inspected_at_ms, updated_at_ms) " +
                    "VALUES (${sqlLit(c.id)}, ${sqlLit(c.no)}, ${sqlLit(c.idPelanggan)}, ${sqlLit(c.name)}, " +
                    "${sqlLit(c.address)}, ${sqlLit(c.tarif)}, ${sqlLit(c.daya)}, ${sqlLit(c.gardu)}, ${sqlLit(c.tiang)}, " +
                    "${sqlLit(c.phone)}, ${sqlLit(c.email)}, ${sqlLit(c.merekKwh)}, ${sqlLit(c.nomorKwh)}, " +
                    "${sqlLit(c.effectiveDlpdCategory)}, ${sqlLit(c.subDlpd)}, ${sqlLit(c.tanggalTerakhirDiperiksa)}, " +
                    "$latLit, $lngLit, ${sqlLit(c.mapsUrl)}, ${sqlLit(c.housePhotoUrl)}, ${sqlLit(c.notes)}, " +
                    "${sqlLit(c.inspectionStatus)}, ${sqlLit(c.inspectionReason)}, ${sqlLit(c.inspectedBy)}, ${c.inspectedAtMs}, $nowMs) " +
                    "ON CONFLICT(id) DO UPDATE SET no_urut=excluded.no_urut, id_pelanggan=excluded.id_pelanggan, nama=excluded.nama, alamat=excluded.alamat, tarif=excluded.tarif, daya=excluded.daya, gardu=excluded.gardu, tiang=excluded.tiang, merek_kwh=excluded.merek_kwh, nomor_kwh=excluded.nomor_kwh, kategori_dlpd=excluded.kategori_dlpd, sub_dlpd=excluded.sub_dlpd, tanggal_terakhir_diperiksa=excluded.tanggal_terakhir_diperiksa, latitude=excluded.latitude, longitude=excluded.longitude, maps_url=excluded.maps_url, foto_lokasi=excluded.foto_lokasi, keterangan=excluded.keterangan, inspection_status=excluded.inspection_status, inspection_reason=excluded.inspection_reason, inspected_by=excluded.inspected_by, inspected_at_ms=excluded.inspected_at_ms, updated_at_ms=excluded.updated_at_ms;"
            )
            if ((idx + 1) % 5000 == 0) {
                writer.appendLine("COMMIT;")
                writer.appendLine("BEGIN TRANSACTION;")
                writer.flush()
            }
        }
        writer.appendLine("COMMIT;")

        if (includeAccounts && chatMessages.isNotEmpty()) {
            writer.appendLine()
            writer.appendLine("-- Chat Messages (${chatMessages.size})")
            chatMessages.forEach { m ->
                val mentionsCsv = m.mentionedUsernames.joinToString(",")
                writer.appendLine(
                    "INSERT INTO chat_messages (id, workspace_id, sender_id, sender_name, sender_username, sender_role, message, is_question, referenced_id_pel, referenced_customer_name, reply_to_message_id, reply_to_sender_name, reply_to_sender_username, reply_to_text, mentioned_usernames, timestamp_ms) " +
                        "VALUES (${sqlLit(m.id)}, ${sqlLit(workspaceId)}, ${sqlLit(m.senderId)}, ${sqlLit(m.senderName)}, ${sqlLit(m.senderUsername)}, ${sqlLit(m.senderRole.name)}, ${sqlLit(m.message)}, ${if (m.isQuestion) 1 else 0}, ${sqlLit(m.referencedIdPel)}, ${sqlLit(m.referencedCustomerName)}, ${sqlLit(m.replyToMessageId)}, ${sqlLit(m.replyToSenderName)}, ${sqlLit(m.replyToSenderUsername)}, ${sqlLit(m.replyToText)}, ${sqlLit(mentionsCsv)}, ${m.timestampMs}) " +
                        "ON CONFLICT(id) DO NOTHING;"
                )
            }
        }
        writer.flush()
    }

    fun buildSqlDumpScript(
        workspaceId: String,
        users: List<SqlUserRecord>,
        customers: List<Customer>
    ): String {
        val sw = java.io.StringWriter()
        BufferedWriter(sw).use { bw ->
            writeSqlDumpToWriter(bw, workspaceId, users, customers)
        }
        return sw.toString()
    }

    private fun buildUpsertChatMessageStatement(workspaceId: String, m: ChatMessage): SqlStatement {
        val sql = """
            INSERT INTO chat_messages (
                id, workspace_id, sender_id, sender_name, sender_username, sender_role,
                message, is_question, referenced_id_pel, referenced_customer_name,
                reply_to_message_id, reply_to_sender_name, reply_to_sender_username,
                reply_to_text, mentioned_usernames, timestamp_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO NOTHING
        """.trimIndent()
        return SqlStatement(
            sql = sql,
            args = listOf(
                sqlText(m.id),
                sqlText(workspaceId),
                sqlText(m.senderId),
                sqlText(m.senderName),
                sqlText(m.senderUsername),
                sqlText(m.senderRole.name),
                sqlText(m.message),
                sqlInt(if (m.isQuestion) 1L else 0L),
                sqlText(m.referencedIdPel),
                sqlText(m.referencedCustomerName),
                sqlText(m.replyToMessageId),
                sqlText(m.replyToSenderName),
                sqlText(m.replyToSenderUsername),
                sqlText(m.replyToText),
                sqlText(m.mentionedUsernames.joinToString(",")),
                sqlInt(m.timestampMs)
            )
        )
    }

    private fun buildUpsertAdminStatement(user: SqlUserRecord): SqlStatement {
        val sql = """
            INSERT INTO admins (uid, email, full_name, granted_by, is_active, created_at_ms, updated_at_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(uid) DO UPDATE SET
                email = excluded.email,
                full_name = excluded.full_name,
                granted_by = excluded.granted_by,
                is_active = excluded.is_active,
                updated_at_ms = excluded.updated_at_ms
        """.trimIndent()
        return SqlStatement(
            sql = sql,
            args = listOf(
                sqlText(user.uid),
                sqlText(user.email),
                sqlText(user.fullName),
                sqlText(user.grantedBy.ifBlank { user.uid }),
                sqlInt(if (user.isActive) 1L else 0L),
                sqlInt(user.createdAtMs),
                sqlInt(user.updatedAtMs)
            )
        )
    }

    private fun buildUpsertUserStatement(workspaceId: String, user: SqlUserRecord): SqlStatement {
        val sql = """
            INSERT INTO users (uid, email, full_name, username, password_hash, role, is_active, photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(uid) DO UPDATE SET
                email = excluded.email,
                full_name = excluded.full_name,
                username = excluded.username,
                password_hash = CASE WHEN excluded.password_hash != '' THEN excluded.password_hash ELSE users.password_hash END,
                role = excluded.role,
                is_active = excluded.is_active,
                photo_url = excluded.photo_url,
                workspace_id = excluded.workspace_id,
                last_seen_ms = excluded.last_seen_ms,
                updated_at_ms = excluded.updated_at_ms
        """.trimIndent()
        return SqlStatement(
            sql = sql,
            args = listOf(
                sqlText(user.uid),
                sqlText(user.email),
                sqlText(user.fullName),
                sqlText(user.username),
                sqlText(user.passwordHash),
                sqlText(user.role.name),
                sqlInt(if (user.isActive) 1L else 0L),
                sqlText(user.photoUrl),
                sqlText(workspaceId),
                sqlInt(user.lastSeenMs),
                sqlInt(user.createdAtMs),
                sqlInt(user.updatedAtMs)
            )
        )
    }

    private fun buildUpsertCustomerStatement(customer: Customer): SqlStatement {
        val sql = """
            INSERT INTO customers (
                id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                telepon, email, merek_kwh, nomor_kwh, kategori_dlpd, sub_dlpd,
                tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi,
                keterangan, inspection_status, inspection_reason, inspected_by, inspected_at_ms, updated_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                no_urut = excluded.no_urut,
                id_pelanggan = excluded.id_pelanggan,
                nama = excluded.nama,
                alamat = excluded.alamat,
                tarif = excluded.tarif,
                daya = excluded.daya,
                gardu = excluded.gardu,
                tiang = excluded.tiang,
                telepon = excluded.telepon,
                email = excluded.email,
                merek_kwh = excluded.merek_kwh,
                nomor_kwh = excluded.nomor_kwh,
                kategori_dlpd = excluded.kategori_dlpd,
                sub_dlpd = excluded.sub_dlpd,
                tanggal_terakhir_diperiksa = excluded.tanggal_terakhir_diperiksa,
                latitude = excluded.latitude,
                longitude = excluded.longitude,
                maps_url = excluded.maps_url,
                foto_lokasi = excluded.foto_lokasi,
                keterangan = excluded.keterangan,
                inspection_status = excluded.inspection_status,
                inspection_reason = excluded.inspection_reason,
                inspected_by = excluded.inspected_by,
                inspected_at_ms = excluded.inspected_at_ms,
                updated_at_ms = excluded.updated_at_ms
        """.trimIndent()
        return SqlStatement(
            sql = sql,
            args = listOf(
                sqlText(customer.id),
                sqlText(customer.no),
                sqlText(customer.idPelanggan),
                sqlText(customer.name.ifBlank { "Pelanggan TO" }),
                sqlText(customer.address),
                sqlText(customer.tarif),
                sqlText(customer.daya),
                sqlText(customer.gardu),
                sqlText(customer.tiang),
                sqlText(customer.phone),
                sqlText(customer.email),
                sqlText(customer.merekKwh),
                sqlText(customer.nomorKwh),
                sqlText(customer.effectiveDlpdCategory),
                sqlText(customer.subDlpd),
                sqlText(customer.tanggalTerakhirDiperiksa),
                sqlFloatOrNull(customer.latitude),
                sqlFloatOrNull(customer.longitude),
                sqlText(customer.mapsUrl),
                sqlText(customer.housePhotoUrl),
                sqlText(customer.notes),
                sqlText(customer.inspectionStatus),
                sqlText(customer.inspectionReason),
                sqlText(customer.inspectedBy),
                sqlInt(customer.inspectedAtMs),
                sqlInt(System.currentTimeMillis())
            )
        )
    }

    private fun executePipeline(
        config: OnlineSqlConfig,
        statements: List<SqlStatement>
    ): List<SqlQueryResult> {
        val pipelineUrl = normalizePipelineUrl(config.endpointUrl)
        if (pipelineUrl.isBlank()) {
            throw IllegalStateException("URL Database SQL Online belum diisi.")
        }
        val token = config.authToken.trim()
        if (token.isBlank()) {
            throw IllegalStateException("Auth Token Database SQL Online belum diisi.")
        }

        val payload = buildJsonObject {
            put(
                "requests",
                buildJsonArray {
                    statements.forEach { st ->
                        add(
                            buildJsonObject {
                                put("type", "execute")
                                put(
                                    "stmt",
                                    buildJsonObject {
                                        put("sql", st.sql)
                                        if (st.args.isNotEmpty()) {
                                            put(
                                                "args",
                                                buildJsonArray {
                                                    st.args.forEach { add(it) }
                                                }
                                            )
                                        }
                                    }
                                )
                            }
                        )
                    }
                    add(buildJsonObject { put("type", "close") })
                }
            )
        }.toString()

        val request = Request.Builder()
            .url(pipelineUrl)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("SQL Online HTTP ${response.code}: ${bodyText.take(220)}")
            }
            val root = json.parseToJsonElement(bodyText).jsonObject
            val resultsArr = root["results"]?.jsonArray ?: JsonArray(emptyList())
            val out = mutableListOf<SqlQueryResult>()
            resultsArr.forEach { item ->
                val obj = item.jsonObject
                val type = obj["type"]?.jsonPrimitive?.content.orEmpty()
                if (type == "error") {
                    val errMsg = obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                        ?: "SQL statement error"
                    throw IllegalStateException(errMsg)
                }
                if (type == "ok") {
                    val respObj = obj["response"]?.jsonObject ?: return@forEach
                    if (respObj["type"]?.jsonPrimitive?.content == "execute") {
                        val execResult = respObj["result"]?.jsonObject
                        val rowsJson = execResult?.get("rows")?.jsonArray ?: JsonArray(emptyList())
                        val parsedRows = rowsJson.map { r ->
                            SqlRow(r.jsonArray.map { cell -> cell.jsonObject })
                        }
                        out.add(SqlQueryResult(parsedRows))
                    }
                }
            }
            return out
        }
    }

    private fun sqlText(value: String): JsonObject = buildJsonObject {
        put("type", "text")
        put("value", value)
    }

    private fun sqlInt(value: Long): JsonObject = buildJsonObject {
        put("type", "integer")
        put("value", value.toString())
    }

    private fun sqlFloatOrNull(value: Double?): JsonObject = if (value == null) {
        buildJsonObject { put("type", "null") }
    } else {
        buildJsonObject {
            put("type", "float")
            put("value", value)
        }
    }

    private fun sqlLit(value: String): String = "'${value.replace("'", "''")}'"

    private data class SqlStatement(
        val sql: String,
        val args: List<JsonObject> = emptyList()
    )

    private data class SqlQueryResult(val rows: List<SqlRow>)

    private class SqlRow(private val cells: List<JsonObject>) {
        fun stringOrNull(index: Int): String? {
            val cell = cells.getOrNull(index) ?: return null
            val type = cell["type"]?.jsonPrimitive?.content.orEmpty()
            if (type == "null") return null
            val v = cell["value"]
            if (v == null || v is JsonNull) return null
            return (v as? JsonPrimitive)?.content
        }

        fun doubleOrNull(index: Int): Double? = stringOrNull(index)?.toDoubleOrNull()

        fun intOrZero(index: Int): Int = stringOrNull(index)?.toIntOrNull() ?: 0

        fun longOrZero(index: Int): Long = stringOrNull(index)?.toLongOrNull() ?: 0L
    }

    companion object {
        const val SQL_DUMP_FILE_NAME = "ceko_p2tl_database.sql"

        val CREATE_ADMINS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS admins (
                uid TEXT PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                full_name TEXT NOT NULL,
                granted_by TEXT NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 1,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val CREATE_USERS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS users (
                uid TEXT PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                full_name TEXT NOT NULL,
                username TEXT NOT NULL,
                password_hash TEXT DEFAULT '',
                role TEXT NOT NULL CHECK (role IN ('ADMIN', 'VIEWER')),
                is_active INTEGER NOT NULL DEFAULT 1,
                photo_url TEXT DEFAULT '',
                workspace_id TEXT NOT NULL,
                last_seen_ms INTEGER NOT NULL DEFAULT 0,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val CREATE_CUSTOMERS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS customers (
                id TEXT PRIMARY KEY,
                no_urut TEXT DEFAULT '',
                id_pelanggan TEXT DEFAULT '',
                nama TEXT NOT NULL,
                alamat TEXT DEFAULT '',
                tarif TEXT DEFAULT '',
                daya TEXT DEFAULT '',
                gardu TEXT DEFAULT '',
                tiang TEXT DEFAULT '',
                telepon TEXT DEFAULT '',
                email TEXT DEFAULT '',
                merek_kwh TEXT DEFAULT '',
                nomor_kwh TEXT DEFAULT '',
                kategori_dlpd TEXT DEFAULT 'Normal',
                sub_dlpd TEXT DEFAULT '',
                tanggal_terakhir_diperiksa TEXT DEFAULT '',
                latitude REAL,
                longitude REAL,
                maps_url TEXT DEFAULT '',
                foto_lokasi TEXT DEFAULT '',
                keterangan TEXT DEFAULT '',
                inspection_status TEXT DEFAULT '',
                inspection_reason TEXT DEFAULT '',
                inspected_by TEXT DEFAULT '',
                inspected_at_ms INTEGER NOT NULL DEFAULT 0,
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val CREATE_CHAT_MESSAGES_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id TEXT PRIMARY KEY,
                workspace_id TEXT NOT NULL,
                sender_id TEXT NOT NULL,
                sender_name TEXT NOT NULL,
                sender_username TEXT NOT NULL,
                sender_role TEXT NOT NULL,
                message TEXT NOT NULL,
                is_question INTEGER NOT NULL DEFAULT 0,
                referenced_id_pel TEXT DEFAULT '',
                referenced_customer_name TEXT DEFAULT '',
                reply_to_message_id TEXT DEFAULT '',
                reply_to_sender_name TEXT DEFAULT '',
                reply_to_sender_username TEXT DEFAULT '',
                reply_to_text TEXT DEFAULT '',
                mentioned_usernames TEXT DEFAULT '',
                timestamp_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val CREATE_CHAT_SETTINGS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS chat_settings (
                workspace_id TEXT PRIMARY KEY,
                chat_disabled INTEGER NOT NULL DEFAULT 0,
                disabled_by TEXT DEFAULT '',
                disabled_notice TEXT DEFAULT '',
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val CREATE_ADMIN_NOTIFICATIONS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS admin_notifications (
                id TEXT PRIMARY KEY,
                workspace_id TEXT NOT NULL,
                customer_id TEXT NOT NULL,
                id_pelanggan TEXT DEFAULT '',
                customer_name TEXT NOT NULL,
                status TEXT NOT NULL,
                reason TEXT DEFAULT '',
                actor_name TEXT NOT NULL,
                actor_username TEXT DEFAULT '',
                created_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val FULL_SCHEMA_PREVIEW: String = listOf(
            CREATE_ADMINS_TABLE_SQL,
            CREATE_USERS_TABLE_SQL,
            CREATE_CUSTOMERS_TABLE_SQL,
            CREATE_CHAT_MESSAGES_TABLE_SQL,
            CREATE_CHAT_SETTINGS_TABLE_SQL,
            CREATE_ADMIN_NOTIFICATIONS_TABLE_SQL
        ).joinToString("\n\n")
    }
}
