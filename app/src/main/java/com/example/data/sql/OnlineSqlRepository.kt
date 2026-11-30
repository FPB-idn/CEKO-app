package com.example.data.sql

import com.example.data.local.OnlineSqlConfig
import com.example.model.Customer
import com.example.model.UserAccount
import com.example.model.UserRole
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
                SqlStatement(CREATE_CUSTOMERS_TABLE_SQL)
            )
            executePipeline(config, stmts)
            Unit
        }
    }

    suspend fun syncAllEntities(
        config: OnlineSqlConfig,
        workspaceId: String,
        sqlUsers: List<SqlUserRecord>,
        customers: List<Customer>
    ): Result<SqlSyncCounts> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSchema(config).getOrThrow()

            val adminStatements = mutableListOf<SqlStatement>()
            val activeAdminUids = mutableSetOf<String>()

            sqlUsers.forEach { u ->
                adminStatements.add(buildUpsertUserStatement(workspaceId, u))
                if (u.role == UserRole.ADMIN && u.isActive) {
                    activeAdminUids.add(u.uid)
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

            if (customers.isNotEmpty()) {
                customers.chunked(35).forEach { chunk ->
                    val custStmts = chunk.map { buildUpsertCustomerStatement(it) }
                    executePipeline(config, custStmts)
                }
            }

            fetchTableCounts(config).getOrThrow()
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

    suspend fun fetchCustomersFromSql(config: OnlineSqlConfig): Result<List<Customer>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureSchema(config).getOrThrow()
                val results = executePipeline(
                    config,
                    listOf(
                        SqlStatement(
                            sql = """
                            SELECT id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
                                   telepon, email, merek_kwh, nomor_kwh, kategori_dlpd, sub_dlpd,
                                   tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan
                            FROM customers
                            ORDER BY nama ASC
                            """.trimIndent()
                        )
                    )
                )
                val rows = results.firstOrNull()?.rows ?: emptyList()
                rows.mapNotNull { row ->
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
                        notes = row.stringOrNull(20).orEmpty()
                    )
                }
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

    fun buildSqlDumpScript(
        workspaceId: String,
        users: List<SqlUserRecord>,
        customers: List<Customer>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("-- CEKO - Cek TO (ULP CICURUG P2TL) Online SQL Database Schema & Snapshot")
        sb.appendLine("-- Dihasilkan otomatis dari database online aplikasi CEKO")
        sb.appendLine()
        sb.appendLine(CREATE_ADMINS_TABLE_SQL)
        sb.appendLine()
        sb.appendLine(CREATE_USERS_TABLE_SQL)
        sb.appendLine()
        sb.appendLine(CREATE_CUSTOMERS_TABLE_SQL)
        sb.appendLine()

        val admins = users.filter { it.role == UserRole.ADMIN && it.isActive }
        sb.appendLine("-- Registered Admins (${admins.size})")
        admins.forEach { a ->
            sb.appendLine(
                "INSERT INTO admins (uid, email, full_name, granted_by, is_active, created_at_ms, updated_at_ms) " +
                    "VALUES (${sqlLit(a.uid)}, ${sqlLit(a.email)}, ${sqlLit(a.fullName)}, " +
                    "${sqlLit(a.grantedBy.ifBlank { a.uid })}, 1, ${a.createdAtMs}, ${a.updatedAtMs}) " +
                    "ON CONFLICT(uid) DO UPDATE SET email=excluded.email, full_name=excluded.full_name, is_active=1, updated_at_ms=excluded.updated_at_ms;"
            )
        }
        sb.appendLine()

        sb.appendLine("-- Registered Users (${users.size})")
        users.forEach { u ->
            sb.appendLine(
                "INSERT INTO users (uid, email, full_name, username, role, is_active, photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms) " +
                    "VALUES (${sqlLit(u.uid)}, ${sqlLit(u.email)}, ${sqlLit(u.fullName)}, ${sqlLit(u.username)}, " +
                    "${sqlLit(u.role.name)}, ${if (u.isActive) 1 else 0}, ${sqlLit(u.photoUrl)}, ${sqlLit(workspaceId)}, " +
                    "${u.lastSeenMs}, ${u.createdAtMs}, ${u.updatedAtMs}) " +
                    "ON CONFLICT(uid) DO UPDATE SET email=excluded.email, full_name=excluded.full_name, role=excluded.role, is_active=excluded.is_active, last_seen_ms=excluded.last_seen_ms, updated_at_ms=excluded.updated_at_ms;"
            )
        }
        sb.appendLine()

        sb.appendLine("-- Registered TO Customers (${customers.size})")
        customers.forEach { c ->
            val latLit = c.latitude?.toString() ?: "NULL"
            val lngLit = c.longitude?.toString() ?: "NULL"
            sb.appendLine(
                "INSERT INTO customers (id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang, telepon, email, merek_kwh, nomor_kwh, kategori_dlpd, sub_dlpd, tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan, updated_at_ms) " +
                    "VALUES (${sqlLit(c.id)}, ${sqlLit(c.no)}, ${sqlLit(c.idPelanggan)}, ${sqlLit(c.name)}, " +
                    "${sqlLit(c.address)}, ${sqlLit(c.tarif)}, ${sqlLit(c.daya)}, ${sqlLit(c.gardu)}, ${sqlLit(c.tiang)}, " +
                    "${sqlLit(c.phone)}, ${sqlLit(c.email)}, ${sqlLit(c.merekKwh)}, ${sqlLit(c.nomorKwh)}, " +
                    "${sqlLit(c.effectiveDlpdCategory)}, ${sqlLit(c.subDlpd)}, ${sqlLit(c.tanggalTerakhirDiperiksa)}, " +
                    "$latLit, $lngLit, ${sqlLit(c.mapsUrl)}, ${sqlLit(c.housePhotoUrl)}, ${sqlLit(c.notes)}, ${System.currentTimeMillis()}) " +
                    "ON CONFLICT(id) DO UPDATE SET nama=excluded.nama, alamat=excluded.alamat, kategori_dlpd=excluded.kategori_dlpd, latitude=excluded.latitude, longitude=excluded.longitude, updated_at_ms=excluded.updated_at_ms;"
            )
        }
        return sb.toString()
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
            INSERT INTO users (uid, email, full_name, username, role, is_active, photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(uid) DO UPDATE SET
                email = excluded.email,
                full_name = excluded.full_name,
                username = excluded.username,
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
                keterangan, updated_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                updated_at_ms INTEGER NOT NULL
            );
        """.trimIndent()

        val FULL_SCHEMA_PREVIEW: String = listOf(
            CREATE_ADMINS_TABLE_SQL,
            CREATE_USERS_TABLE_SQL,
            CREATE_CUSTOMERS_TABLE_SQL
        ).joinToString("\n\n")
    }
}
