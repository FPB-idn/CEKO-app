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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    val grantedBy: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationUpdatedAtMs: Long = 0L
)

data class SqlSyncCounts(
    val adminsCount: Int,
    val usersCount: Int,
    val customersCount: Int
)

data class SqlCustomerMeta(
    val totalCount: Int,
    val maxUpdatedAtMs: Long
)

data class SqlCustomersFetchResult(
    val customers: List<Customer>,
    val maxUpdatedAtMs: Long
)

data class PresenceAndMetaSyncResult(
    val users: List<UserAccount>,
    val customerMeta: SqlCustomerMeta
)

data class ChatDeltaSyncResult(
    val remoteTotalCount: Int,
    val newMessages: List<ChatMessage>,
    val chatSettings: ChatCommunityState?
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

    @Volatile
    private var schemaEnsuredForUrl: String? = null

    private val client = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(75, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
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

    suspend fun ensureSchema(config: OnlineSqlConfig, force: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val targetUrl = config.endpointUrl.trim()
        if (!force && schemaEnsuredForUrl == targetUrl && targetUrl.isNotBlank()) {
            return@withContext Result.success(Unit)
        }
        runCatching {
            val stmts = listOf(
                SqlStatement(CREATE_ADMINS_TABLE_SQL),
                SqlStatement(CREATE_USERS_TABLE_SQL),
                SqlStatement(CREATE_CUSTOMERS_TABLE_SQL),
                SqlStatement(CREATE_CHAT_MESSAGES_TABLE_SQL),
                SqlStatement(CREATE_CHAT_SETTINGS_TABLE_SQL),
                SqlStatement(CREATE_ADMIN_NOTIFICATIONS_TABLE_SQL),
                SqlStatement(CREATE_APP_SETTINGS_TABLE_SQL),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_users_username ON users(username);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_nama ON customers(nama);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_idpel ON customers(id_pelanggan);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_dlpd ON customers(kategori_dlpd);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_gardu ON customers(gardu);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_customers_updated_at ON customers(updated_at_ms);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_chat_ws_ts ON chat_messages(workspace_id, timestamp_ms);"),
                SqlStatement("CREATE INDEX IF NOT EXISTS idx_admin_notif_ws ON admin_notifications(workspace_id, created_at_ms);")
            )
            executePipeline(config, stmts)
            // Safe idempotent migrations for pre-existing tables
            val migrations = listOf(
                "ALTER TABLE users ADD COLUMN password_hash TEXT DEFAULT '';",
                "ALTER TABLE users ADD COLUMN latitude REAL;",
                "ALTER TABLE users ADD COLUMN longitude REAL;",
                "ALTER TABLE users ADD COLUMN location_updated_at_ms INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE customers ADD COLUMN inspection_status TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspection_reason TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspected_by TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspected_at_ms INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE customers ADD COLUMN inspection_photo_url TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN inspection_photo_timestamp_ms INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE customers ADD COLUMN inspection_photo_lat REAL;",
                "ALTER TABLE customers ADD COLUMN inspection_photo_lng REAL;",
                "ALTER TABLE customers ADD COLUMN gps_corrected INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE customers ADD COLUMN tanggal_upload_to TEXT DEFAULT '';",
                "ALTER TABLE customers ADD COLUMN terakhir_diperiksa_epm TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_message_id TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_name TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_username TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN reply_to_text TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN mentioned_usernames TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN image_url TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN file_name TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN file_mime_type TEXT DEFAULT '';",
                "ALTER TABLE chat_messages ADD COLUMN file_size_bytes INTEGER NOT NULL DEFAULT 0;",
                "ALTER TABLE chat_messages ADD COLUMN file_data_url TEXT DEFAULT '';"
            )
            runCatching {
                executePipeline(config, migrations.map { SqlStatement(it) })
            }.onFailure {
                // Fall back to sequential ignoring individual already-present column errors
                migrations.forEach { alterSql ->
                    runCatching { executePipeline(config, listOf(SqlStatement(alterSql))) }
                }
            }
            schemaEnsuredForUrl = targetUrl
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
                adminStatements.chunked(60).forEach { batch ->
                    executePipeline(config, batch)
                }
            }

            if (chatMessages.isNotEmpty()) {
                chatMessages.chunked(60).forEach { chunk ->
                    executePipeline(config, chunk.map { buildUpsertChatMessageStatement(workspaceId, it) })
                }
            }

            if (customers.isNotEmpty()) {
                val uploaded = AtomicInteger(0)
                val total = customers.size
                val chunks = customers.chunked(350)
                chunks.chunked(3).forEach { wave ->
                    coroutineScope {
                        wave.map { chunk ->
                            async(Dispatchers.IO) {
                                val custStmts = chunk.map {
                                    buildUpsertCustomerStatement(it, monotonicServerTimestamp = false)
                                }
                                executePipeline(config, custStmts)
                                val doneNow = uploaded.addAndGet(chunk.size)
                                onProgress(doneNow.coerceAtMost(total), total)
                            }
                        }.awaitAll()
                    }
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
        upsertCustomerReturningServerMeta(config, customer).map { Unit }

    suspend fun upsertCustomerReturningServerMeta(
        config: OnlineSqlConfig,
        customer: Customer
    ): Result<SqlCustomerMeta> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Konfigurasi SQL Online belum lengkap."))
        }
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    buildUpsertCustomerStatement(customer, monotonicServerTimestamp = true),
                    SqlStatement("SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers")
                )
            )
            val metaRow = results.lastOrNull()?.rows?.firstOrNull()
            SqlCustomerMeta(
                totalCount = metaRow?.intOrZero(0) ?: 0,
                maxUpdatedAtMs = metaRow?.longOrZero(1) ?: 0L
            )
        }
    }

    suspend fun upsertCustomersAndDeletesBatch(
        config: OnlineSqlConfig,
        upserts: List<Customer>,
        deleteIds: List<String>
    ): Result<SqlCustomerMeta> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Konfigurasi SQL Online belum lengkap."))
        }
        runCatching {
            ensureSchema(config).getOrThrow()
            val statements = ArrayList<SqlStatement>(deleteIds.size + upserts.size + 1)
            for (rawId in deleteIds) {
                val cleanId = rawId.trim()
                if (cleanId.isNotBlank()) {
                    statements.add(
                        SqlStatement(
                            sql = "DELETE FROM customers WHERE id = ? OR id_pelanggan = ?",
                            args = listOf(sqlText(cleanId), sqlText(cleanId))
                        )
                    )
                }
            }
            for (c in upserts) {
                statements.add(buildUpsertCustomerStatement(c, monotonicServerTimestamp = true))
            }
            statements.chunked(40).forEach { chunk ->
                executePipeline(config, chunk)
            }
            val metaRes = executePipeline(
                config,
                listOf(SqlStatement("SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers"))
            )
            val metaRow = metaRes.firstOrNull()?.rows?.firstOrNull()
            SqlCustomerMeta(
                totalCount = metaRow?.intOrZero(0) ?: 0,
                maxUpdatedAtMs = metaRow?.longOrZero(1) ?: 0L
            )
        }
    }

    suspend fun deleteCustomer(config: OnlineSqlConfig, customerId: String): Result<Unit> =
        deleteCustomerReturningServerMeta(config, customerId).map { Unit }

    suspend fun deleteCustomerReturningServerMeta(
        config: OnlineSqlConfig,
        customerId: String
    ): Result<SqlCustomerMeta> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Konfigurasi SQL Online belum lengkap."))
        }
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = "DELETE FROM customers WHERE id = ? OR id_pelanggan = ?",
                        args = listOf(sqlText(customerId), sqlText(customerId))
                    ),
                    SqlStatement("SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers")
                )
            )
            val metaRow = results.lastOrNull()?.rows?.firstOrNull()
            SqlCustomerMeta(
                totalCount = metaRow?.intOrZero(0) ?: 0,
                maxUpdatedAtMs = metaRow?.longOrZero(1) ?: 0L
            )
        }
    }

    suspend fun fetchCustomerMetaFromSql(config: OnlineSqlConfig): Result<SqlCustomerMeta> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val results = executePipeline(
                    config,
                    listOf(SqlStatement("SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers"))
                )
                val row = results.firstOrNull()?.rows?.firstOrNull()
                SqlCustomerMeta(
                    totalCount = row?.intOrZero(0) ?: 0,
                    maxUpdatedAtMs = row?.longOrZero(1) ?: 0L
                )
            }
        }

    suspend fun fetchCustomersFromSql(
        config: OnlineSqlConfig,
        pageSize: Int = 2_000,
        maxTotal: Int = 100_000,
        knownTotalCount: Int? = null,
        onPageLoaded: suspend (loadedSoFar: Int) -> Unit = {}
    ): Result<List<Customer>> =
        fetchCustomersWithMetaFromSql(
            config = config,
            pageSize = pageSize,
            maxTotal = maxTotal,
            knownTotalCount = knownTotalCount,
            onPageLoaded = onPageLoaded
        ).map { it.customers }

    /**
     * Streams all customers using primary-key keyset pagination (`WHERE id > ? ORDER BY id ASC LIMIT ?`),
     * avoiding O(N) SQLite OFFSET scans and keeping HTTP JSON payloads compact so 40k+ rows load smoothly.
     */
    suspend fun fetchCustomersWithMetaFromSql(
        config: OnlineSqlConfig,
        pageSize: Int = 2_000,
        maxTotal: Int = 100_000,
        knownTotalCount: Int? = null,
        onPageLoaded: suspend (loadedSoFar: Int) -> Unit = {}
    ): Result<SqlCustomersFetchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val expectedCap = knownTotalCount?.coerceIn(16, maxTotal) ?: 2_048
                val all = ArrayList<Customer>(expectedCap)
                var lastId: String? = null
                var maxUpdatedAtMs = 0L

                while (all.size < maxTotal) {
                    val remaining = (maxTotal - all.size).coerceAtMost(pageSize)
                    val page = fetchCustomersPageAfterId(config, remaining, lastId)
                    if (page.customers.isEmpty()) break
                    all.addAll(page.customers)
                    if (page.maxUpdatedAtMs > maxUpdatedAtMs) {
                        maxUpdatedAtMs = page.maxUpdatedAtMs
                    }
                    onPageLoaded(all.size)
                    if (page.customers.size < remaining) break
                    val nextCursorId = page.customers.last().id
                    if (nextCursorId == lastId) break
                    lastId = nextCursorId
                }

                SqlCustomersFetchResult(
                    customers = all,
                    maxUpdatedAtMs = maxUpdatedAtMs
                )
            }
        }

    private fun fetchCustomersPageAfterId(
        config: OnlineSqlConfig,
        pageSize: Int,
        afterId: String?
    ): SqlCustomersFetchResult {
        val stmt = if (afterId == null) {
            SqlStatement(
                sql = """
                SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                       telepon, email, kategori_dlpd, sub_dlpd,
                       tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
                       inspection_status, inspection_reason, inspected_by, inspected_at_ms,
                       inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
                       inspection_photo_lng, gps_corrected, updated_at_ms,
                       tanggal_upload_to, terakhir_diperiksa_epm
                FROM customers
                ORDER BY id ASC
                LIMIT ?
                """.trimIndent(),
                args = listOf(sqlInt(pageSize.toLong()))
            )
        } else {
            SqlStatement(
                sql = """
                SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                       telepon, email, kategori_dlpd, sub_dlpd,
                       tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
                       inspection_status, inspection_reason, inspected_by, inspected_at_ms,
                       inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
                       inspection_photo_lng, gps_corrected, updated_at_ms,
                       tanggal_upload_to, terakhir_diperiksa_epm
                FROM customers
                WHERE id > ?
                ORDER BY id ASC
                LIMIT ?
                """.trimIndent(),
                args = listOf(sqlText(afterId), sqlInt(pageSize.toLong()))
            )
        }
        val results = executePipeline(config, listOf(stmt))
        val rows = results.firstOrNull()?.rows ?: emptyList()
        var maxUpdated = 0L
        val parsed = ArrayList<Customer>(rows.size)
        for (row in rows) {
            val c = mapCustomerRow(row) ?: continue
            parsed.add(c)
            val rowUpdated = row.longOrZero(28)
            if (rowUpdated > maxUpdated) maxUpdated = rowUpdated
        }
        return SqlCustomersFetchResult(parsed, maxUpdated)
    }

    suspend fun fetchModifiedCustomersFromSql(
        config: OnlineSqlConfig,
        sinceUpdatedMs: Long = 0L
    ): Result<List<Customer>> =
        fetchModifiedCustomersWithMetaFromSql(config, sinceUpdatedMs).map { it.customers }

    suspend fun fetchModifiedCustomersWithMetaFromSql(
        config: OnlineSqlConfig,
        sinceUpdatedMs: Long = 0L
    ): Result<SqlCustomersFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            if (sinceUpdatedMs > 0L) {
                val all = ArrayList<Customer>()
                var cursorTs = sinceUpdatedMs
                var maxUpdated = sinceUpdatedMs
                val seenIds = HashSet<String>()
                while (all.size < 50_000) {
                    val stmt = SqlStatement(
                        sql = """
                        SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                               telepon, email, kategori_dlpd, sub_dlpd,
                               tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
                               inspection_status, inspection_reason, inspected_by, inspected_at_ms,
                               inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
                               inspection_photo_lng, gps_corrected, updated_at_ms,
                               tanggal_upload_to, terakhir_diperiksa_epm
                        FROM customers
                        WHERE updated_at_ms > ?
                        ORDER BY updated_at_ms ASC, id ASC
                        LIMIT 2000
                        """.trimIndent(),
                        args = listOf(sqlInt(cursorTs))
                    )
                    val results = executePipeline(config, listOf(stmt))
                    val rows = results.firstOrNull()?.rows ?: emptyList()
                    if (rows.isEmpty()) break
                    var batchMaxTs = cursorTs
                    var addedInBatch = 0
                    for (row in rows) {
                        val c = mapCustomerRow(row) ?: continue
                        val rowTs = row.longOrZero(28)
                        if (rowTs > batchMaxTs) batchMaxTs = rowTs
                        if (seenIds.add(c.id)) {
                            all.add(c)
                            addedInBatch++
                        }
                    }
                    if (batchMaxTs > maxUpdated) maxUpdated = batchMaxTs
                    if (rows.size < 2000 || batchMaxTs <= cursorTs || addedInBatch == 0) break
                    cursorTs = batchMaxTs
                }
                return@runCatching SqlCustomersFetchResult(all, maxUpdated)
            }

            val stmt = SqlStatement(
                sql = """
                SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                       telepon, email, kategori_dlpd, sub_dlpd,
                       tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
                       inspection_status, inspection_reason, inspected_by, inspected_at_ms,
                       inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
                       inspection_photo_lng, gps_corrected, updated_at_ms,
                       tanggal_upload_to, terakhir_diperiksa_epm
                FROM customers
                WHERE inspection_status != ''
                   OR gps_corrected != 0
                   OR inspection_photo_url != ''
                   OR inspected_at_ms > 0
                ORDER BY inspected_at_ms DESC
                LIMIT 5000
                """.trimIndent()
            )
            val results = executePipeline(config, listOf(stmt))
            val rows = results.firstOrNull()?.rows ?: emptyList()
            var maxUpdated = 0L
            val parsed = ArrayList<Customer>(rows.size)
            for (row in rows) {
                val c = mapCustomerRow(row) ?: continue
                parsed.add(c)
                val rowTs = row.longOrZero(28)
                if (rowTs > maxUpdated) maxUpdated = rowTs
            }
            SqlCustomersFetchResult(parsed, maxUpdated)
        }
    }

    private fun mapCustomerRow(row: SqlRow): Customer? {
        val id = row.stringOrNull(0) ?: return null
        val nama = row.stringOrNull(3).orEmpty().ifBlank { "Pelanggan TO" }
        val dlpd = row.stringOrNull(11).orEmpty().ifBlank { "Normal" }
        return Customer(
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
            kategoriDlpd = dlpd,
            subDlpd = row.stringOrNull(12).orEmpty(),
            tanggalTerakhirDiperiksa = row.stringOrNull(13).orEmpty(),
            tanggalUploadTo = row.stringOrNull(29).orEmpty(),
            terakhirDiperiksaEpm = row.stringOrNull(30).orEmpty(),
            latitude = row.doubleOrNull(14),
            longitude = row.doubleOrNull(15),
            mapsUrl = row.stringOrNull(16).orEmpty(),
            housePhotoUrl = row.stringOrNull(17).orEmpty(),
            notes = row.stringOrNull(18).orEmpty(),
            inspectionStatus = row.stringOrNull(19).orEmpty(),
            inspectionReason = row.stringOrNull(20).orEmpty(),
            inspectedBy = row.stringOrNull(21).orEmpty(),
            inspectedAtMs = row.longOrZero(22),
            inspectionPhotoUrl = row.stringOrNull(23).orEmpty(),
            inspectionPhotoTimestampMs = row.longOrZero(24),
            inspectionPhotoLat = row.doubleOrNull(25),
            inspectionPhotoLng = row.doubleOrNull(26),
            gpsCorrected = row.intOrZero(27) != 0
        )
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
                            SELECT uid, full_name, username, password_hash, role, is_active, photo_url,
                                   created_at_ms, last_seen_ms, latitude, longitude, location_updated_at_ms
                            FROM users
                            ORDER BY full_name ASC
                            """.trimIndent()
                        )
                    )
                )
                mapUserRows(results.firstOrNull()?.rows ?: emptyList())
            }
        }

    /**
     * Fetches active team users + customer table count & max(updated_at_ms) in a single pipeline roundtrip
     * for lightweight real-time presence and incremental database sync.
     */
    suspend fun fetchUsersAndCustomerMetaFromSql(
        config: OnlineSqlConfig
    ): Result<PresenceAndMetaSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        """
                        SELECT uid, full_name, username, password_hash, role, is_active, photo_url,
                               created_at_ms, last_seen_ms, latitude, longitude, location_updated_at_ms
                        FROM users
                        ORDER BY full_name ASC
                        """.trimIndent()
                    ),
                    SqlStatement("SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers")
                )
            )
            val users = mapUserRows(results.getOrNull(0)?.rows ?: emptyList())
            val metaRow = results.getOrNull(1)?.rows?.firstOrNull()
            PresenceAndMetaSyncResult(
                users = users,
                customerMeta = SqlCustomerMeta(
                    totalCount = metaRow?.intOrZero(0) ?: 0,
                    maxUpdatedAtMs = metaRow?.longOrZero(1) ?: 0L
                )
            )
        }
    }

    private fun mapUserRows(rows: List<SqlRow>): List<UserAccount> {
        return rows.mapNotNull { row ->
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
            val lat = row.doubleOrNull(9)
            val lng = row.doubleOrNull(10)
            val locUpdated = row.longOrZero(11)
            UserAccount(
                id = uid,
                fullName = fullName,
                username = username,
                passwordHash = passwordHash,
                role = role,
                isActive = isActive,
                profilePhotoUri = photoUrl,
                createdAtMs = createdAtMs,
                lastSeenEpochMs = lastSeenMs,
                latitude = lat,
                longitude = lng,
                locationUpdatedAtMs = locUpdated
            )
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
                            SELECT uid, full_name, username, password_hash, role, is_active, photo_url,
                                   created_at_ms, last_seen_ms, latitude, longitude, location_updated_at_ms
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
            val lat = row.doubleOrNull(9)
            val lng = row.doubleOrNull(10)
            val locUpdated = row.longOrZero(11)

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
                lastSeenEpochMs = nowMs,
                latitude = lat,
                longitude = lng,
                locationUpdatedAtMs = locUpdated
            )
        }
    }

    suspend fun touchUserPresenceInSql(
        config: OnlineSqlConfig,
        uid: String,
        latitude: Double? = null,
        longitude: Double? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured || uid.isBlank()) return@withContext Result.success(Unit)
        runCatching {
            val now = System.currentTimeMillis()
            val hasValidCoords = latitude != null && longitude != null &&
                latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
                !(latitude == 0.0 && longitude == 0.0)
            val stmt = if (hasValidCoords) {
                SqlStatement(
                    sql = "UPDATE users SET last_seen_ms = ?, latitude = ?, longitude = ?, location_updated_at_ms = ? WHERE uid = ?",
                    args = listOf(
                        sqlInt(now),
                        sqlFloatOrNull(latitude),
                        sqlFloatOrNull(longitude),
                        sqlInt(now),
                        sqlText(uid)
                    )
                )
            } else {
                SqlStatement(
                    sql = "UPDATE users SET last_seen_ms = ? WHERE uid = ?",
                    args = listOf(sqlInt(now), sqlText(uid))
                )
            }
            executePipeline(config, listOf(stmt))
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
                                   message, image_url, is_question, referenced_id_pel, referenced_customer_name,
                                   reply_to_message_id, reply_to_sender_name, reply_to_sender_username,
                                   reply_to_text, mentioned_usernames, timestamp_ms,
                                   file_name, file_mime_type, file_size_bytes, file_data_url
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
            rows.mapNotNull { mapChatRow(it) }.sortedBy { it.timestampMs }
        }
    }

    /**
     * Ultra-fast single-roundtrip incremental chat + settings sync used by real-time polling
     * so normal polls transfer minimal bytes and run with near-zero delay.
     */
    suspend fun fetchChatDeltaAndSettingsFromSql(
        config: OnlineSqlConfig,
        workspaceId: String,
        afterTimestampMs: Long,
        limit: Int = 100
    ): Result<ChatDeltaSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()
            val results = executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = "SELECT COUNT(*) FROM chat_messages WHERE workspace_id = ?",
                        args = listOf(sqlText(workspaceId))
                    ),
                    SqlStatement(
                        sql = """
                            SELECT id, sender_id, sender_name, sender_username, sender_role,
                                   message, image_url, is_question, referenced_id_pel, referenced_customer_name,
                                   reply_to_message_id, reply_to_sender_name, reply_to_sender_username,
                                   reply_to_text, mentioned_usernames, timestamp_ms,
                                   file_name, file_mime_type, file_size_bytes, file_data_url
                            FROM chat_messages
                            WHERE workspace_id = ? AND timestamp_ms > ?
                            ORDER BY timestamp_ms ASC
                            LIMIT ?
                        """.trimIndent(),
                        args = listOf(
                            sqlText(workspaceId),
                            sqlInt(afterTimestampMs),
                            sqlInt(limit.toLong())
                        )
                    ),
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
            val totalCount = results.getOrNull(0)?.rows?.firstOrNull()?.intOrZero(0) ?: 0
            val newMsgs = results.getOrNull(1)?.rows.orEmpty().mapNotNull { mapChatRow(it) }
            val cfgRow = results.getOrNull(2)?.rows?.firstOrNull()
            val settings = if (cfgRow != null) {
                ChatCommunityState(
                    isChatDisabled = cfgRow.intOrZero(0) != 0,
                    disabledBy = cfgRow.stringOrNull(1).orEmpty(),
                    disabledNotice = cfgRow.stringOrNull(2).orEmpty(),
                    updatedAtMs = cfgRow.longOrZero(3)
                )
            } else null

            ChatDeltaSyncResult(
                remoteTotalCount = totalCount,
                newMessages = newMsgs,
                chatSettings = settings
            )
        }
    }

    private fun mapChatRow(row: SqlRow): ChatMessage? {
        val id = row.stringOrNull(0) ?: return null
        val senderId = row.stringOrNull(1).orEmpty()
        val senderName = row.stringOrNull(2).orEmpty().ifBlank { "Petugas" }
        val senderUsername = row.stringOrNull(3).orEmpty()
        val roleStr = row.stringOrNull(4).orEmpty()
        val senderRole = if (roleStr.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER
        val msg = row.stringOrNull(5).orEmpty()
        val imageUrl = row.stringOrNull(6).orEmpty()
        val isQuestion = row.intOrZero(7) != 0
        val refIdPel = row.stringOrNull(8).orEmpty()
        val refName = row.stringOrNull(9).orEmpty()
        val replyId = row.stringOrNull(10).orEmpty()
        val replySender = row.stringOrNull(11).orEmpty()
        val replyUsername = row.stringOrNull(12).orEmpty()
        val replyText = row.stringOrNull(13).orEmpty()
        val mentionsRaw = row.stringOrNull(14).orEmpty()
        val mentions = mentionsRaw.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val ts = row.longOrZero(15)
        val fileName = row.stringOrNull(16).orEmpty()
        val fileMime = row.stringOrNull(17).orEmpty()
        val fileSize = row.longOrZero(18)
        val fileDataUrl = row.stringOrNull(19).orEmpty()
        return ChatMessage(
            id = id,
            senderId = senderId,
            senderName = senderName,
            senderUsername = senderUsername,
            senderRole = senderRole,
            senderPhotoUri = "",
            message = msg,
            imageUrl = imageUrl,
            isQuestion = isQuestion,
            referencedIdPel = refIdPel,
            referencedCustomerName = refName,
            replyToMessageId = replyId,
            replyToSenderName = replySender,
            replyToSenderUsername = replyUsername,
            replyToText = replyText,
            mentionedUsernames = mentions,
            timestampMs = ts,
            fileName = fileName,
            fileMimeType = fileMime,
            fileSizeBytes = fileSize,
            fileDataUrl = fileDataUrl
        )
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

    suspend fun fetchAppSettingsFromSql(config: OnlineSqlConfig): Result<Map<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val results = executePipeline(
                    config,
                    listOf(SqlStatement("SELECT key, value FROM app_settings"))
                )
                val rows = results.firstOrNull()?.rows ?: emptyList()
                val map = LinkedHashMap<String, String>()
                for (row in rows) {
                    val k = row.stringOrNull(0).orEmpty().trim()
                    val v = row.stringOrNull(1).orEmpty()
                    if (k.isNotBlank()) map[k] = v
                }
                map
            }
        }

    suspend fun upsertAppSettingInSql(
        config: OnlineSqlConfig,
        key: String,
        value: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured || key.isBlank()) return@withContext Result.success(Unit)
        runCatching {
            ensureSchema(config).getOrThrow()
            executePipeline(
                config,
                listOf(
                    SqlStatement(
                        sql = """
                            INSERT INTO app_settings (key, value, updated_at_ms)
                            VALUES (?, ?, ?)
                            ON CONFLICT(key) DO UPDATE SET
                                value = excluded.value,
                                updated_at_ms = excluded.updated_at_ms
                        """.trimIndent(),
                        args = listOf(
                            sqlText(key.trim()),
                            sqlText(value),
                            sqlInt(System.currentTimeMillis())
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
        sourceComment: String = "Database Online TOPCER v2.1"
    ) {
        val nowMs = System.currentTimeMillis()
        writer.appendLine("-- TOPCER v2.1 (ULP CICURUG P2TL) SQL Database Export")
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
            val photoLatLit = c.inspectionPhotoLat?.toString() ?: "NULL"
            val photoLngLit = c.inspectionPhotoLng?.toString() ?: "NULL"
            writer.appendLine(
                "INSERT INTO customers (id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang, telepon, email, kategori_dlpd, sub_dlpd, tanggal_terakhir_diperiksa, tanggal_upload_to, terakhir_diperiksa_epm, latitude, longitude, maps_url, foto_lokasi, keterangan, inspection_status, inspection_reason, inspected_by, inspected_at_ms, inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat, inspection_photo_lng, gps_corrected, updated_at_ms) " +
                    "VALUES (${sqlLit(c.id)}, ${sqlLit(c.no)}, ${sqlLit(c.idPelanggan)}, ${sqlLit(c.name)}, " +
                    "${sqlLit(c.address)}, ${sqlLit(c.tarif)}, ${sqlLit(c.daya)}, ${sqlLit(c.gardu)}, ${sqlLit(c.tiang)}, " +
                    "${sqlLit(c.phone)}, ${sqlLit(c.email)}, " +
                    "${sqlLit(c.effectiveDlpdCategory)}, ${sqlLit(c.subDlpd)}, ${sqlLit(c.tanggalTerakhirDiperiksa)}, " +
                    "${sqlLit(c.tanggalUploadTo)}, ${sqlLit(c.terakhirDiperiksaEpm)}, " +
                    "$latLit, $lngLit, ${sqlLit(c.mapsUrl)}, ${sqlLit(c.housePhotoUrl)}, ${sqlLit(c.notes)}, " +
                    "${sqlLit(c.inspectionStatus)}, ${sqlLit(c.inspectionReason)}, ${sqlLit(c.inspectedBy)}, ${c.inspectedAtMs}, " +
                    "${sqlLit(c.inspectionPhotoUrl)}, ${c.inspectionPhotoTimestampMs}, $photoLatLit, $photoLngLit, ${if (c.gpsCorrected) 1 else 0}, $nowMs) " +
                    "ON CONFLICT(id) DO UPDATE SET no_urut=excluded.no_urut, id_pelanggan=excluded.id_pelanggan, nama=excluded.nama, alamat=excluded.alamat, tarif=excluded.tarif, daya=excluded.daya, gardu=excluded.gardu, tiang=excluded.tiang, kategori_dlpd=excluded.kategori_dlpd, sub_dlpd=excluded.sub_dlpd, tanggal_terakhir_diperiksa=excluded.tanggal_terakhir_diperiksa, tanggal_upload_to=excluded.tanggal_upload_to, terakhir_diperiksa_epm=excluded.terakhir_diperiksa_epm, latitude=excluded.latitude, longitude=excluded.longitude, maps_url=excluded.maps_url, foto_lokasi=excluded.foto_lokasi, keterangan=excluded.keterangan, inspection_status=excluded.inspection_status, inspection_reason=excluded.inspection_reason, inspected_by=excluded.inspected_by, inspected_at_ms=excluded.inspected_at_ms, inspection_photo_url=excluded.inspection_photo_url, inspection_photo_timestamp_ms=excluded.inspection_photo_timestamp_ms, inspection_photo_lat=excluded.inspection_photo_lat, inspection_photo_lng=excluded.inspection_photo_lng, gps_corrected=excluded.gps_corrected, updated_at_ms=excluded.updated_at_ms;"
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
                    "INSERT INTO chat_messages (id, workspace_id, sender_id, sender_name, sender_username, sender_role, message, image_url, is_question, referenced_id_pel, referenced_customer_name, reply_to_message_id, reply_to_sender_name, reply_to_sender_username, reply_to_text, mentioned_usernames, timestamp_ms, file_name, file_mime_type, file_size_bytes, file_data_url) " +
                        "VALUES (${sqlLit(m.id)}, ${sqlLit(workspaceId)}, ${sqlLit(m.senderId)}, ${sqlLit(m.senderName)}, ${sqlLit(m.senderUsername)}, ${sqlLit(m.senderRole.name)}, ${sqlLit(m.message)}, ${sqlLit(m.imageUrl)}, ${if (m.isQuestion) 1 else 0}, ${sqlLit(m.referencedIdPel)}, ${sqlLit(m.referencedCustomerName)}, ${sqlLit(m.replyToMessageId)}, ${sqlLit(m.replyToSenderName)}, ${sqlLit(m.replyToSenderUsername)}, ${sqlLit(m.replyToText)}, ${sqlLit(mentionsCsv)}, ${m.timestampMs}, ${sqlLit(m.fileName)}, ${sqlLit(m.fileMimeType)}, ${m.fileSizeBytes}, ${sqlLit(m.fileDataUrl)}) " +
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
                message, image_url, is_question, referenced_id_pel, referenced_customer_name,
                reply_to_message_id, reply_to_sender_name, reply_to_sender_username,
                reply_to_text, mentioned_usernames, timestamp_ms,
                file_name, file_mime_type, file_size_bytes, file_data_url
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                sqlText(m.imageUrl),
                sqlInt(if (m.isQuestion) 1L else 0L),
                sqlText(m.referencedIdPel),
                sqlText(m.referencedCustomerName),
                sqlText(m.replyToMessageId),
                sqlText(m.replyToSenderName),
                sqlText(m.replyToSenderUsername),
                sqlText(m.replyToText),
                sqlText(m.mentionedUsernames.joinToString(",")),
                sqlInt(m.timestampMs),
                sqlText(m.fileName),
                sqlText(m.fileMimeType),
                sqlInt(m.fileSizeBytes),
                sqlText(m.fileDataUrl)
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

    private fun buildUpsertCustomerStatement(
        customer: Customer,
        monotonicServerTimestamp: Boolean = true
    ): SqlStatement {
        val serverTimestampExpr = if (monotonicServerTimestamp) {
            "MAX(CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER), COALESCE((SELECT MAX(updated_at_ms) FROM customers), 0) + 1)"
        } else {
            "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
        }
        val sql = """
            INSERT INTO customers (
                id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                telepon, email, kategori_dlpd, sub_dlpd,
                tanggal_terakhir_diperiksa, tanggal_upload_to, terakhir_diperiksa_epm,
                latitude, longitude, maps_url, foto_lokasi,
                keterangan, inspection_status, inspection_reason, inspected_by, inspected_at_ms,
                inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
                inspection_photo_lng, gps_corrected, updated_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, $serverTimestampExpr)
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
                kategori_dlpd = excluded.kategori_dlpd,
                sub_dlpd = excluded.sub_dlpd,
                tanggal_terakhir_diperiksa = excluded.tanggal_terakhir_diperiksa,
                tanggal_upload_to = CASE WHEN excluded.tanggal_upload_to != '' THEN excluded.tanggal_upload_to ELSE customers.tanggal_upload_to END,
                terakhir_diperiksa_epm = CASE WHEN excluded.terakhir_diperiksa_epm != '' THEN excluded.terakhir_diperiksa_epm ELSE customers.terakhir_diperiksa_epm END,
                latitude = excluded.latitude,
                longitude = excluded.longitude,
                maps_url = excluded.maps_url,
                foto_lokasi = excluded.foto_lokasi,
                keterangan = excluded.keterangan,
                inspection_status = excluded.inspection_status,
                inspection_reason = excluded.inspection_reason,
                inspected_by = excluded.inspected_by,
                inspected_at_ms = excluded.inspected_at_ms,
                inspection_photo_url = excluded.inspection_photo_url,
                inspection_photo_timestamp_ms = excluded.inspection_photo_timestamp_ms,
                inspection_photo_lat = excluded.inspection_photo_lat,
                inspection_photo_lng = excluded.inspection_photo_lng,
                gps_corrected = excluded.gps_corrected,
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
                sqlText(customer.effectiveDlpdCategory),
                sqlText(customer.subDlpd),
                sqlText(customer.tanggalTerakhirDiperiksa),
                sqlText(customer.tanggalUploadTo),
                sqlText(customer.terakhirDiperiksaEpm),
                sqlFloatOrNull(customer.latitude),
                sqlFloatOrNull(customer.longitude),
                sqlText(customer.mapsUrl),
                sqlText(customer.housePhotoUrl),
                sqlText(customer.notes),
                sqlText(customer.inspectionStatus),
                sqlText(customer.inspectionReason),
                sqlText(customer.inspectedBy),
                sqlInt(customer.inspectedAtMs),
                sqlText(customer.inspectionPhotoUrl),
                sqlInt(customer.inspectionPhotoTimestampMs),
                sqlFloatOrNull(customer.inspectionPhotoLat),
                sqlFloatOrNull(customer.inspectionPhotoLng),
                sqlInt(if (customer.gpsCorrected) 1L else 0L)
            )
        )
    }

    private fun isTransientHttpCode(code: Int): Boolean =
        code == 408 || code == 429 || code == 502 || code == 503 || code == 504

    private class NonRetryableSqlException(message: String) : IOException(message)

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

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val maxAttempts = 3
        var lastError: Throwable? = null

        for (attempt in 1..maxAttempts) {
            try {
                val request = Request.Builder()
                    .url(pipelineUrl)
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(mediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = "SQL Online HTTP ${response.code}: ${bodyText.take(220)}"
                        if (isTransientHttpCode(response.code) && attempt < maxAttempts) {
                            throw IOException(msg)
                        }
                        throw NonRetryableSqlException(msg)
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
                            if (errMsg.contains("no such table", ignoreCase = true) ||
                                errMsg.contains("no such column", ignoreCase = true)
                            ) {
                                schemaEnsuredForUrl = null
                            }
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
            } catch (e: NonRetryableSqlException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: SecurityException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    val backoffMs = if (attempt == 1) 250L else 600L
                    try {
                        Thread.sleep(backoffMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw e
                    }
                }
            }
        }
        throw lastError ?: IOException("Gagal terhubung ke server SQL Online.")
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

    data class KeysetRangePartition(
        val startInclusive: String?,
        val endExclusive: String?
    )

    private data class ColumnMigrationSpec(
        val table: String,
        val column: String,
        val alterSql: String
    )

    companion object {
        const val SQL_DUMP_FILE_NAME = "topcer_p2tl_database.sql"

        private val EXPECTED_COLUMN_MIGRATIONS = listOf(
            ColumnMigrationSpec("users", "password_hash", "ALTER TABLE users ADD COLUMN password_hash TEXT DEFAULT '';"),
            ColumnMigrationSpec("users", "latitude", "ALTER TABLE users ADD COLUMN latitude REAL;"),
            ColumnMigrationSpec("users", "longitude", "ALTER TABLE users ADD COLUMN longitude REAL;"),
            ColumnMigrationSpec("users", "location_updated_at_ms", "ALTER TABLE users ADD COLUMN location_updated_at_ms INTEGER NOT NULL DEFAULT 0;"),
            ColumnMigrationSpec("customers", "inspection_status", "ALTER TABLE customers ADD COLUMN inspection_status TEXT DEFAULT '';"),
            ColumnMigrationSpec("customers", "inspection_reason", "ALTER TABLE customers ADD COLUMN inspection_reason TEXT DEFAULT '';"),
            ColumnMigrationSpec("customers", "inspected_by", "ALTER TABLE customers ADD COLUMN inspected_by TEXT DEFAULT '';"),
            ColumnMigrationSpec("customers", "inspected_at_ms", "ALTER TABLE customers ADD COLUMN inspected_at_ms INTEGER NOT NULL DEFAULT 0;"),
            ColumnMigrationSpec("customers", "inspection_photo_url", "ALTER TABLE customers ADD COLUMN inspection_photo_url TEXT DEFAULT '';"),
            ColumnMigrationSpec("customers", "inspection_photo_timestamp_ms", "ALTER TABLE customers ADD COLUMN inspection_photo_timestamp_ms INTEGER NOT NULL DEFAULT 0;"),
            ColumnMigrationSpec("customers", "inspection_photo_lat", "ALTER TABLE customers ADD COLUMN inspection_photo_lat REAL;"),
            ColumnMigrationSpec("customers", "inspection_photo_lng", "ALTER TABLE customers ADD COLUMN inspection_photo_lng REAL;"),
            ColumnMigrationSpec("customers", "gps_corrected", "ALTER TABLE customers ADD COLUMN gps_corrected INTEGER NOT NULL DEFAULT 0;"),
            ColumnMigrationSpec("customers", "tanggal_upload_to", "ALTER TABLE customers ADD COLUMN tanggal_upload_to TEXT DEFAULT '';"),
            ColumnMigrationSpec("customers", "terakhir_diperiksa_epm", "ALTER TABLE customers ADD COLUMN terakhir_diperiksa_epm TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "reply_to_message_id", "ALTER TABLE chat_messages ADD COLUMN reply_to_message_id TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "reply_to_sender_name", "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_name TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "reply_to_sender_username", "ALTER TABLE chat_messages ADD COLUMN reply_to_sender_username TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "reply_to_text", "ALTER TABLE chat_messages ADD COLUMN reply_to_text TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "mentioned_usernames", "ALTER TABLE chat_messages ADD COLUMN mentioned_usernames TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "image_url", "ALTER TABLE chat_messages ADD COLUMN image_url TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "file_name", "ALTER TABLE chat_messages ADD COLUMN file_name TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "file_mime_type", "ALTER TABLE chat_messages ADD COLUMN file_mime_type TEXT DEFAULT '';"),
            ColumnMigrationSpec("chat_messages", "file_size_bytes", "ALTER TABLE chat_messages ADD COLUMN file_size_bytes INTEGER NOT NULL DEFAULT 0;"),
            ColumnMigrationSpec("chat_messages", "file_data_url", "ALTER TABLE chat_messages ADD COLUMN file_data_url TEXT DEFAULT '';")
        )

        fun findMissingMigrationStatements(existingByTable: Map<String, Set<String>>): List<String> {
            return EXPECTED_COLUMN_MIGRATIONS.mapNotNull { spec ->
                val cols = existingByTable[spec.table]
                if (cols == null || cols.isEmpty() || spec.column.lowercase(Locale.US) !in cols) {
                    spec.alterSql
                } else {
                    null
                }
            }
        }

        fun buildKeysetRangePartitions(boundaries: List<String>): List<KeysetRangePartition> {
            val clean = boundaries.filter { it.isNotEmpty() }.distinct().sorted()
            if (clean.size < 2) {
                return listOf(KeysetRangePartition(startInclusive = null, endExclusive = null))
            }
            val ranges = ArrayList<KeysetRangePartition>(clean.size)
            ranges.add(KeysetRangePartition(startInclusive = null, endExclusive = clean[1]))
            for (i in 1 until clean.lastIndex) {
                ranges.add(KeysetRangePartition(startInclusive = clean[i], endExclusive = clean[i + 1]))
            }
            ranges.add(KeysetRangePartition(startInclusive = clean.last(), endExclusive = null))
            return ranges
        }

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
                latitude REAL,
                longitude REAL,
                location_updated_at_ms INTEGER NOT NULL DEFAULT 0,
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
                kategori_dlpd TEXT DEFAULT 'Normal',
                sub_dlpd TEXT DEFAULT '',
                tanggal_terakhir_diperiksa TEXT DEFAULT '',
                tanggal_upload_to TEXT DEFAULT '',
                terakhir_diperiksa_epm TEXT DEFAULT '',
                latitude REAL,
                longitude REAL,
                maps_url TEXT DEFAULT '',
                foto_lokasi TEXT DEFAULT '',
                keterangan TEXT DEFAULT '',
                inspection_status TEXT DEFAULT '',
                inspection_reason TEXT DEFAULT '',
                inspected_by TEXT DEFAULT '',
                inspected_at_ms INTEGER NOT NULL DEFAULT 0,
                inspection_photo_url TEXT DEFAULT '',
                inspection_photo_timestamp_ms INTEGER NOT NULL DEFAULT 0,
                inspection_photo_lat REAL,
                inspection_photo_lng REAL,
                gps_corrected INTEGER NOT NULL DEFAULT 0,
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
                image_url TEXT DEFAULT '',
                is_question INTEGER NOT NULL DEFAULT 0,
                referenced_id_pel TEXT DEFAULT '',
                referenced_customer_name TEXT DEFAULT '',
                reply_to_message_id TEXT DEFAULT '',
                reply_to_sender_name TEXT DEFAULT '',
                reply_to_sender_username TEXT DEFAULT '',
                reply_to_text TEXT DEFAULT '',
                mentioned_usernames TEXT DEFAULT '',
                timestamp_ms INTEGER NOT NULL,
                file_name TEXT DEFAULT '',
                file_mime_type TEXT DEFAULT '',
                file_size_bytes INTEGER NOT NULL DEFAULT 0,
                file_data_url TEXT DEFAULT ''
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

        val CREATE_APP_SETTINGS_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS app_settings (
                key TEXT PRIMARY KEY,
                value TEXT DEFAULT '',
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val FULL_SCHEMA_PREVIEW: String = listOf(
            CREATE_ADMINS_TABLE_SQL,
            CREATE_USERS_TABLE_SQL,
            CREATE_CUSTOMERS_TABLE_SQL,
            CREATE_CHAT_MESSAGES_TABLE_SQL,
            CREATE_CHAT_SETTINGS_TABLE_SQL,
            CREATE_ADMIN_NOTIFICATIONS_TABLE_SQL,
            CREATE_APP_SETTINGS_TABLE_SQL
        ).joinToString("\n\n")
    }
}
