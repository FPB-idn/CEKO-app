package com.example.data.gsheet

import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.SheetConfig
import com.example.model.SheetDiagnostics
import com.example.model.UserAccount
import com.example.model.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class SyncResult(
    val customers: List<Customer>,
    val diagnostics: SheetDiagnostics
)

data class RemoteChatSnapshot(
    val messages: List<ChatMessage>,
    val chatState: ChatCommunityState
)

class GoogleSheetsRepository(
    private val appContext: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun syncFromSheet(config: SheetConfig): Result<SyncResult> = withContext(Dispatchers.IO) {
        try {
            val rawSync = when (config.mode) {
                ConnectionMode.NONE, ConnectionMode.LOCAL_ADMIN_SHEET -> {
                    return@withContext Result.failure(IllegalStateException("Mode spreadsheet lokal aktif."))
                }
                ConnectionMode.PUBLIC_SHEET -> {
                    val url = GoogleSheetUrlParser.buildCsvExportUrl(config)
                    val csvBody = executeGetWithSafeRedirects(url)
                    if (looksLikeGoogleLoginHtml(csvBody)) {
                        return@withContext Result.failure(
                            IllegalStateException(
                                "Spreadsheet masih bersifat pribadi. Buka Bagikan di Google Sheets lalu pilih 'Siapa saja yang memiliki link (Pelihat)'."
                            )
                        )
                    }
                    val (parsed, diagnostics) = CsvParser.parseCustomersCsv(csvBody)
                    SyncResult(parsed, diagnostics)
                }
                ConnectionMode.APPS_SCRIPT -> {
                    val body = executeGetWithSafeRedirects(config.appsScriptUrl)
                    if (looksLikeGoogleLoginHtml(body)) {
                        return@withContext Result.failure(
                            IllegalStateException(
                                "Apps Script memerlukan akses publik ('Anyone' / 'Siapa saja'). Pastikan deployment Web App mengizinkan akses siapa saja."
                            )
                        )
                    }
                    parseAppsScriptJson(body)
                }
            }

            val geocodedResult = geocodeMissingLocations(rawSync.customers)
            val updatedDiagnostics = rawSync.diagnostics.copy(
                mappedLocationsCount = geocodedResult.first.count { it.hasValidCoordinates },
                geocodedCount = geocodedResult.second
            )
            Result.success(SyncResult(geocodedResult.first, updatedDiagnostics))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCustomersFromGoogleSheetLink(rawUrl: String): Result<SyncResult> =
        withContext(Dispatchers.IO) {
            try {
                val parsedCfg = GoogleSheetUrlParser.parseInput(rawUrl).getOrElse {
                    return@withContext Result.failure(it)
                }
                when (parsedCfg.mode) {
                    ConnectionMode.PUBLIC_SHEET -> {
                        val csvUrl = GoogleSheetUrlParser.buildCsvExportUrl(parsedCfg)
                        val csvBody = executeGetWithSafeRedirects(csvUrl)
                        if (looksLikeGoogleLoginHtml(csvBody)) {
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Spreadsheet masih bersifat pribadi. Buka Bagikan di Google Sheets lalu pilih 'Siapa saja yang memiliki link (Pelihat)'."
                                )
                            )
                        }
                        val (parsed, diagnostics) = CsvParser.parseCustomersCsv(csvBody)
                        Result.success(SyncResult(parsed, diagnostics))
                    }
                    ConnectionMode.APPS_SCRIPT -> {
                        val body = executeGetWithSafeRedirects(parsedCfg.appsScriptUrl)
                        if (looksLikeGoogleLoginHtml(body)) {
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Apps Script memerlukan akses publik ('Siapa saja')."
                                )
                            )
                        }
                        Result.success(parseAppsScriptJson(body))
                    }
                    else -> Result.failure(IllegalArgumentException("Format tautan Google Sheets tidak didukung."))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun createCustomer(appsScriptUrl: String, customer: Customer): Result<Unit> =
        mutateAppsScript(appsScriptUrl, "create", customer)

    suspend fun updateCustomer(appsScriptUrl: String, customer: Customer): Result<Unit> =
        mutateAppsScript(appsScriptUrl, "update", customer)

    suspend fun deleteCustomer(appsScriptUrl: String, customerId: String): Result<Unit> =
        mutateAppsScript(
            appsScriptUrl,
            "delete",
            Customer(id = customerId, name = "")
        )

    suspend fun fetchUsersFromAppsScript(appsScriptUrl: String): Result<List<UserAccount>> =
        withContext(Dispatchers.IO) {
            try {
                val sep = if (appsScriptUrl.contains("?")) "&" else "?"
                val body = executeGetWithSafeRedirects("${appsScriptUrl}${sep}type=users")
                if (looksLikeGoogleLoginHtml(body)) {
                    return@withContext Result.failure(
                        IllegalStateException("Apps Script perlu akses publik ('Siapa saja').")
                    )
                }
                val root = json.parseToJsonElement(body.trim())
                val arr = when (root) {
                    is JsonArray -> root
                    is JsonObject -> (root["data"] as? JsonArray) ?: JsonArray(emptyList())
                    else -> JsonArray(emptyList())
                }
                val users = arr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = (obj["id"] as? JsonPrimitive)?.content.orEmpty()
                    val fullName = (obj["fullName"] as? JsonPrimitive)?.content.orEmpty()
                    val username = (obj["username"] as? JsonPrimitive)?.content.orEmpty()
                    val passwordHash = (obj["passwordHash"] as? JsonPrimitive)?.content.orEmpty()
                    val roleRaw = (obj["role"] as? JsonPrimitive)?.content.orEmpty()
                    val isActiveRaw = (obj["isActive"] as? JsonPrimitive)?.content ?: "true"
                    val photoUri = (obj["profilePhotoUri"] as? JsonPrimitive)?.content.orEmpty()
                    val lastSeen = (obj["lastSeenEpochMs"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
                    if (username.isBlank() || passwordHash.isBlank()) return@mapNotNull null
                    UserAccount(
                        id = id.ifBlank { "usr-${username.hashCode()}" },
                        fullName = fullName.ifBlank { username },
                        username = username.trim(),
                        passwordHash = passwordHash,
                        role = if (roleRaw.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER,
                        isActive = !isActiveRaw.equals("false", ignoreCase = true),
                        profilePhotoUri = photoUri,
                        lastSeenEpochMs = lastSeen
                    )
                }
                Result.success(users)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun syncUsersWithAppsScript(
        appsScriptUrl: String,
        users: List<UserAccount>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val usersArray = kotlinx.serialization.json.buildJsonArray {
                users.forEach { u ->
                    add(
                        buildJsonObject {
                            put("id", u.id)
                            put("fullName", u.fullName)
                            put("username", u.username)
                            put("passwordHash", u.passwordHash)
                            put("role", u.role.name)
                            put("isActive", u.isActive.toString())
                            put(
                                "profilePhotoUri",
                                if (u.profilePhotoUri.startsWith("http", ignoreCase = true)) u.profilePhotoUri else ""
                            )
                            put("lastSeenEpochMs", u.lastSeenEpochMs.toString())
                        }
                    )
                }
            }
            val payload = buildJsonObject {
                put("action", "sync_users")
                put("users", usersArray)
            }.toString()
            val responseBody = executePostWithSafeRedirects(appsScriptUrl, payload)
            if (responseBody.contains("\"status\":\"error\"", ignoreCase = true)) {
                val msg = runCatching {
                    json.parseToJsonElement(responseBody).jsonObject["message"]
                        ?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull() ?: "Apps Script akun mengembalikan error."
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendUserHeartbeat(
        appsScriptUrl: String,
        userId: String,
        username: String,
        lastSeenEpochMs: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("action", "heartbeat")
                put("userId", userId)
                put("username", username)
                put("lastSeenEpochMs", lastSeenEpochMs.toString())
            }.toString()
            executePostWithSafeRedirects(appsScriptUrl, payload)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchChatStateFromAppsScript(appsScriptUrl: String): Result<RemoteChatSnapshot> =
        withContext(Dispatchers.IO) {
            try {
                val sep = if (appsScriptUrl.contains("?")) "&" else "?"
                val body = executeGetWithSafeRedirects("${appsScriptUrl}${sep}type=chat")
                if (looksLikeGoogleLoginHtml(body)) {
                    return@withContext Result.failure(
                        IllegalStateException("Apps Script perlu akses publik ('Siapa saja').")
                    )
                }
                val root = json.parseToJsonElement(body.trim()) as? JsonObject
                    ?: return@withContext Result.failure(IllegalStateException("Format respons chat tidak valid."))
                val dataObj = (root["data"] as? JsonObject) ?: root

                val messagesArr = (dataObj["messages"] as? JsonArray) ?: JsonArray(emptyList())
                val messages = messagesArr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = (obj["id"] as? JsonPrimitive)?.content.orEmpty()
                    val text = (obj["message"] as? JsonPrimitive)?.content.orEmpty()
                    if (id.isBlank() || text.isBlank()) return@mapNotNull null
                    val roleStr = (obj["senderRole"] as? JsonPrimitive)?.content.orEmpty()
                    ChatMessage(
                        id = id,
                        senderId = (obj["senderId"] as? JsonPrimitive)?.content.orEmpty(),
                        senderName = (obj["senderName"] as? JsonPrimitive)?.content.orEmpty(),
                        senderUsername = (obj["senderUsername"] as? JsonPrimitive)?.content.orEmpty(),
                        senderRole = if (roleStr.equals("ADMIN", ignoreCase = true)) UserRole.ADMIN else UserRole.VIEWER,
                        senderPhotoUri = (obj["senderPhotoUri"] as? JsonPrimitive)?.content.orEmpty(),
                        message = text,
                        isQuestion = (obj["isQuestion"] as? JsonPrimitive)?.content.equals("true", ignoreCase = true),
                        referencedIdPel = (obj["referencedIdPel"] as? JsonPrimitive)?.content.orEmpty(),
                        referencedCustomerName = (obj["referencedCustomerName"] as? JsonPrimitive)?.content.orEmpty(),
                        timestampMs = (obj["timestampMs"] as? JsonPrimitive)?.content?.toLongOrNull()
                            ?: System.currentTimeMillis()
                    )
                }

                val isDisabled = (dataObj["isChatDisabled"] as? JsonPrimitive)?.content
                    .equals("true", ignoreCase = true)
                val disabledBy = (dataObj["disabledBy"] as? JsonPrimitive)?.content.orEmpty()
                val disabledNotice = (dataObj["disabledNotice"] as? JsonPrimitive)?.content
                    .orEmpty().ifBlank { "Chat dinonaktifkan sementara oleh Admin." }
                val updatedAtMs = (dataObj["updatedAtMs"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L

                Result.success(
                    RemoteChatSnapshot(
                        messages = messages,
                        chatState = ChatCommunityState(
                            isChatDisabled = isDisabled,
                            disabledBy = disabledBy,
                            disabledNotice = disabledNotice,
                            updatedAtMs = updatedAtMs
                        )
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun sendChatMessageToAppsScript(
        appsScriptUrl: String,
        chatMessage: ChatMessage
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("action", "send_chat")
                put("id", chatMessage.id)
                put("senderId", chatMessage.senderId)
                put("senderName", chatMessage.senderName)
                put("senderUsername", chatMessage.senderUsername)
                put("senderRole", chatMessage.senderRole.name)
                put("message", chatMessage.message)
                put("isQuestion", chatMessage.isQuestion.toString())
                put("referencedIdPel", chatMessage.referencedIdPel)
                put("referencedCustomerName", chatMessage.referencedCustomerName)
                put("timestampMs", chatMessage.timestampMs.toString())
            }.toString()
            val responseBody = executePostWithSafeRedirects(appsScriptUrl, payload)
            if (responseBody.contains("\"status\":\"error\"", ignoreCase = true)) {
                val msg = runCatching {
                    json.parseToJsonElement(responseBody).jsonObject["message"]
                        ?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull() ?: "Gagal mengirim pesan chat ke GSheet."
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setChatDisabledInAppsScript(
        appsScriptUrl: String,
        isDisabled: Boolean,
        adminUsername: String,
        disabledBy: String,
        disabledNotice: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                put("action", "set_chat_disabled")
                put("adminUsername", adminUsername)
                put("isChatDisabled", isDisabled.toString())
                put("disabledBy", disabledBy)
                put("disabledNotice", disabledNotice)
                put("updatedAtMs", System.currentTimeMillis().toString())
            }.toString()
            val responseBody = executePostWithSafeRedirects(appsScriptUrl, payload)
            if (responseBody.contains("\"status\":\"error\"", ignoreCase = true)) {
                val msg = runCatching {
                    json.parseToJsonElement(responseBody).jsonObject["message"]
                        ?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull() ?: "Gagal mengubah status chat di GSheet."
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncAllCustomersWithAppsScript(
        appsScriptUrl: String,
        customers: List<Customer>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val rowsArray = kotlinx.serialization.json.buildJsonArray {
                customers.forEachIndexed { idx, customer ->
                    add(
                        buildJsonObject {
                            put("no", customer.no.ifBlank { (idx + 1).toString() })
                            put("idpelanggan", customer.idPelanggan.ifBlank { customer.id })
                            put("nama", customer.name)
                            put("alamat", customer.address)
                            put("tarif", customer.tarif)
                            put("daya", customer.daya)
                            put("gardu", customer.gardu)
                            put("tiang", customer.tiang)
                            put("latitude", customer.latitude?.toString().orEmpty())
                            put("longitude", customer.longitude?.toString().orEmpty())
                            put("foto_lokasi", customer.housePhotoUrl)
                            put("merekkwh", customer.merekKwh)
                            put("nomorkwh", customer.nomorKwh)
                            put("kategori_dlpd", customer.effectiveDlpdCategory)
                            put("sub_dlpd", customer.subDlpd)
                            put("tanggal_terakhir_diperiksa", customer.tanggalTerakhirDiperiksa)
                            put("keterangan_tambahan", customer.notes)
                        }
                    )
                }
            }
            val payload = buildJsonObject {
                put("action", "sync_all_customers")
                put("customers", rowsArray)
            }.toString()
            val responseBody = executePostWithSafeRedirects(appsScriptUrl, payload)
            if (responseBody.contains("\"status\":\"error\"", ignoreCase = true)) {
                val msg = runCatching {
                    json.parseToJsonElement(responseBody).jsonObject["message"]
                        ?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull() ?: "Apps Script mengembalikan error saat sinkronisasi."
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun mutateAppsScript(
        appsScriptUrl: String,
        action: String,
        customer: Customer
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val idPel = customer.idPelanggan.ifBlank { customer.id }
            val payload = buildJsonObject {
                put("action", action)
                put("id", customer.id)
                put("no", customer.no)
                put("idpelanggan", idPel)
                put("nama", customer.name)
                put("alamat", customer.address)
                put("tarif", customer.tarif)
                put("daya", customer.daya)
                put("gardu", customer.gardu)
                put("tiang", customer.tiang)
                put("latitude", customer.latitude?.toString().orEmpty())
                put("longitude", customer.longitude?.toString().orEmpty())
                put("foto_lokasi", customer.housePhotoUrl)
                put("merekkwh", customer.merekKwh)
                put("nomorkwh", customer.nomorKwh)
                put("kategori_dlpd", customer.effectiveDlpdCategory)
                put("sub_dlpd", customer.subDlpd)
                put("tanggal_terakhir_diperiksa", customer.tanggalTerakhirDiperiksa)
                put("keterangan_tambahan", customer.notes)
                put("geotag", customer.geotagString)
            }.toString()

            val responseBody = executePostWithSafeRedirects(appsScriptUrl, payload)

            if (responseBody.contains("\"status\":\"error\"", ignoreCase = true)) {
                val msg = runCatching {
                    json.parseToJsonElement(responseBody).jsonObject["message"]
                        ?.let { (it as? JsonPrimitive)?.content }
                }.getOrNull() ?: "Apps Script mengembalikan error."
                return@withContext Result.failure(IllegalStateException(msg))
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executePostWithSafeRedirects(appsScriptUrl: String, payload: String): String {
        val parsedInit = android.net.Uri.parse(appsScriptUrl)
        if (parsedInit.scheme != "https" || !GoogleSheetUrlParser.isSafeGoogleRedirectHost(parsedInit.host)) {
            throw SecurityException("Hanya URL HTTPS Google Apps Script yang diizinkan.")
        }
        val mediaType = "application/json; charset=utf-8".toMediaType()
        var currentUrl = appsScriptUrl
        var hops = 0

        while (hops < 5) {
            val request = Request.Builder()
                .url(currentUrl)
                .apply {
                    if (hops == 0) {
                        post(payload.toRequestBody(mediaType))
                    } else {
                        get()
                    }
                }
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location")
                        ?: throw IOException("Redirect kosong dari server Google.")
                    val targetUri = android.net.Uri.parse(location)
                    if (targetUri.scheme != "https" || !GoogleSheetUrlParser.isSafeGoogleRedirectHost(targetUri.host)) {
                        throw SecurityException("Redirect menuju host di luar Google ditolak.")
                    }
                    currentUrl = location
                    hops++
                } else {
                    if (!response.isSuccessful) {
                        throw IOException("Gagal menyimpan ke Google Sheet (HTTP ${response.code}).")
                    }
                    return response.body?.string().orEmpty()
                }
            }
        }
        throw IOException("Terlalu banyak pengalihan URL dari Google.")
    }

    private fun executeGetWithSafeRedirects(initialUrl: String): String {
        var currentUrl = initialUrl
        var hops = 0
        while (hops < 6) {
            val parsed = android.net.Uri.parse(currentUrl)
            if (parsed.scheme != "https" || !GoogleSheetUrlParser.isSafeGoogleRedirectHost(parsed.host)) {
                throw SecurityException("Hanya tautan HTTPS Google Sheets / Apps Script yang diizinkan.")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "text/csv,application/json,text/plain")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location")
                        ?: throw IOException("Redirect tidak valid.")
                    currentUrl = location
                    hops++
                } else {
                    if (!response.isSuccessful) {
                        throw IOException("Gagal mengunduh data Google Sheets (HTTP ${response.code}).")
                    }
                    return response.body?.string().orEmpty()
                }
            }
        }
        throw IOException("Terlalu banyak pengalihan URL dari Google.")
    }

    private fun parseAppsScriptJson(body: String): SyncResult {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return SyncResult(emptyList(), SheetDiagnostics())

        val root = json.parseToJsonElement(trimmed)
        val dataArray: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                val err = (root["error"] as? JsonPrimitive)?.content
                if (!err.isNullOrBlank()) throw IllegalStateException(err)
                (root["data"] as? JsonArray)
                    ?: (root["rows"] as? JsonArray)
                    ?: throw IllegalStateException("Format JSON Apps Script harus berupa array atau objek dengan field 'data'.")
            }
            else -> throw IllegalStateException("Format respons Apps Script tidak dikenali.")
        }

        val headers = linkedSetOf<String>()
        val customers = mutableListOf<Customer>()
        dataArray.forEachIndexed { index, element ->
            if (element is JsonObject) {
                val rowMap = linkedMapOf<String, String>()
                for ((k, v) in element) {
                    headers.add(k)
                    rowMap[k] = jsonValueToString(v)
                }
                CsvParser.mapRowToCustomer(rowMap, index + 1)?.let { customers.add(it) }
            }
        }
        return SyncResult(
            customers = customers,
            diagnostics = SheetDiagnostics(
                detectedHeaders = headers.toList(),
                totalRows = customers.size,
                mappedLocationsCount = customers.count { it.hasValidCoordinates }
            )
        )
    }

    private fun jsonValueToString(element: JsonElement): String = when (element) {
        is JsonPrimitive -> if (element.isString) element.content else element.toString()
        else -> element.toString()
    }

    private fun looksLikeGoogleLoginHtml(body: String): Boolean {
        val sample = body.take(800).lowercase()
        return sample.contains("<!doctype html") ||
            sample.contains("<html") ||
            sample.contains("accounts.google.com")
    }

    private suspend fun geocodeMissingLocations(customers: List<Customer>): Pair<List<Customer>, Int> {
        if (!Geocoder.isPresent()) return customers to 0
        val geocoder = Geocoder(appContext, Locale("id", "ID"))
        var geocodedCount = 0
        var attempts = 0
        val maxAttemptsPerSync = 20

        val updated = customers.map { customer ->
            if (customer.hasValidCoordinates || customer.address.isBlank() || attempts >= maxAttemptsPerSync) {
                customer
            } else {
                attempts++
                val coords = geocodeAddress(geocoder, customer.address)
                if (coords != null) {
                    geocodedCount++
                    customer.copy(
                        latitude = coords.first,
                        longitude = coords.second,
                        isGeocoded = true
                    )
                } else {
                    customer
                }
            }
        }
        return updated to geocodedCount
    }

    @Suppress("DEPRECATION")
    private suspend fun geocodeAddress(geocoder: Geocoder, address: String): Pair<Double, Double>? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(address, 1) { results ->
                        val loc = results.firstOrNull()
                        val pair = if (loc != null) {
                            GoogleSheetUrlParser.validateLatLngPair(loc.latitude, loc.longitude)
                        } else null
                        if (cont.isActive) cont.resume(pair)
                    }
                }
            } else {
                val loc = geocoder.getFromLocationName(address, 1)?.firstOrNull()
                if (loc != null) GoogleSheetUrlParser.validateLatLngPair(loc.latitude, loc.longitude) else null
            }
        }.getOrNull()
    }

    companion object {
        const val CSV_TEMPLATE_HEADER =
            "NO,IDPELANGGAN,Nama,Alamat,Tarif,Daya,Gardu,Tiang,Latitude,Longitude,Foto lokasi,MEREKKWH,NOMORKWH,kategori DLPD,Sub DLPD,Tanggal Terakhir diperiksa,Keterangan tambahan"

        const val CSV_TEMPLATE_WITH_EXAMPLE =
            "NO,IDPELANGGAN,Nama,Alamat,Tarif,Daya,Gardu,Tiang,Latitude,Longitude,Foto lokasi,MEREKKWH,NOMORKWH,kategori DLPD,Sub DLPD,Tanggal Terakhir diperiksa,Keterangan tambahan\n" +
            "1,531234567890,Budi Santoso,Jl. Merdeka No. 12,R1,1300,GD-014,T-08,-6.208800,106.845600,,Itron,14235678901,Normal,Sesuai,2026-11-29,Kondisi meter baik dan segel utuh"

        val APPS_SCRIPT_TEMPLATE = """
function doGet(e) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const type = e && e.parameter ? e.parameter.type : "";
  if (type === "users") {
    const userSheet = ss.getSheetByName("Users");
    if (!userSheet) return jsonOk([]);
    return jsonOk(sheetToObjects(userSheet));
  }
  if (type === "chat") {
    const chatSheet = ss.getSheetByName("Chat_CEKO");
    const props = PropertiesService.getScriptProperties();
    return jsonOk({
      messages: chatSheet ? sheetToObjects(chatSheet) : [],
      isChatDisabled: props.getProperty("CHAT_DISABLED") === "true",
      disabledBy: props.getProperty("CHAT_DISABLED_BY") || "",
      disabledNotice: props.getProperty("CHAT_DISABLED_NOTICE") || "Chat dinonaktifkan sementara oleh Admin.",
      updatedAtMs: Number(props.getProperty("CHAT_UPDATED_AT") || "0")
    });
  }
  const sheet = ensureCustomerHeaders(ss.getSheets()[0]);
  return jsonOk(sheetToObjects(sheet));
}

function ensureCustomerHeaders(sheet) {
  if (sheet.getLastRow() === 0) {
    sheet.appendRow([
      "NO", "IDPELANGGAN", "Nama", "Alamat", "Tarif", "Daya", "Gardu", "Tiang",
      "Latitude", "Longitude", "Foto lokasi", "MEREKKWH", "NOMORKWH",
      "kategori DLPD", "Sub DLPD", "Tanggal Terakhir diperiksa", "Keterangan tambahan"
    ]);
  }
  return sheet;
}

function sheetToObjects(sheet) {
  const values = sheet.getDataRange().getValues();
  if (values.length < 2) return [];
  const headers = values[0].map(h => String(h).trim());
  const rows = [];
  for (let i = 1; i < values.length; i++) {
    const obj = {};
    let hasValue = false;
    for (let j = 0; j < headers.length; j++) {
      const val = values[i][j];
      obj[headers[j]] = val === null || val === undefined ? "" : String(val);
      if (obj[headers[j]] !== "") hasValue = true;
    }
    if (hasValue) rows.push(obj);
  }
  return rows;
}

function doPost(e) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const body = JSON.parse(e.postData.contents);
  const action = body.action || "create";

  if (action === "sync_users") {
    let userSheet = ss.getSheetByName("Users");
    if (!userSheet) userSheet = ss.insertSheet("Users");
    userSheet.clearContents();
    userSheet.appendRow(["id", "fullName", "username", "passwordHash", "role", "isActive", "profilePhotoUri", "lastSeenEpochMs"]);
    (body.users || []).forEach(u => {
      userSheet.appendRow([u.id, u.fullName, u.username, u.passwordHash, u.role, u.isActive, u.profilePhotoUri || "", u.lastSeenEpochMs || "0"]);
    });
    return jsonOk({ synced: (body.users || []).length });
  }

  if (action === "heartbeat") {
    const userSheet = ss.getSheetByName("Users");
    if (userSheet) {
      const values = userSheet.getDataRange().getValues();
      const headers = values[0].map(h => String(h).trim());
      const uIdx = headers.indexOf("username");
      let seenIdx = headers.indexOf("lastSeenEpochMs");
      if (seenIdx === -1) {
        seenIdx = headers.length;
        userSheet.getRange(1, seenIdx + 1).setValue("lastSeenEpochMs");
      }
      for (let i = 1; i < values.length; i++) {
        if (String(values[i][uIdx]).toLowerCase() === String(body.username || "").toLowerCase()) {
          userSheet.getRange(i + 1, seenIdx + 1).setValue(body.lastSeenEpochMs || String(Date.now()));
          break;
        }
      }
    }
    return jsonOk({ ok: true });
  }

  if (action === "set_chat_disabled") {
    const props = PropertiesService.getScriptProperties();
    props.setProperty("CHAT_DISABLED", String(body.isChatDisabled === "true"));
    props.setProperty("CHAT_DISABLED_BY", body.disabledBy || "Admin");
    props.setProperty("CHAT_DISABLED_NOTICE", body.disabledNotice || "Chat dinonaktifkan sementara oleh Admin.");
    props.setProperty("CHAT_UPDATED_AT", body.updatedAtMs || String(Date.now()));
    return jsonOk({ isChatDisabled: body.isChatDisabled === "true" });
  }

  if (action === "send_chat") {
    const props = PropertiesService.getScriptProperties();
    if (props.getProperty("CHAT_DISABLED") === "true" && String(body.senderRole).toUpperCase() !== "ADMIN") {
      return jsonErr("Chat sedang dinonaktifkan sementara oleh Admin.");
    }
    let chatSheet = ss.getSheetByName("Chat_CEKO");
    if (!chatSheet) {
      chatSheet = ss.insertSheet("Chat_CEKO");
      chatSheet.appendRow(["id", "senderId", "senderName", "senderUsername", "senderRole", "message", "isQuestion", "referencedIdPel", "referencedCustomerName", "timestampMs"]);
    }
    chatSheet.appendRow([
      body.id || ("msg-" + Date.now()),
      body.senderId || "",
      body.senderName || "",
      body.senderUsername || "",
      body.senderRole || "VIEWER",
      body.message || "",
      body.isQuestion || "false",
      body.referencedIdPel || "",
      body.referencedCustomerName || "",
      body.timestampMs || String(Date.now())
    ]);
    return jsonOk({ sent: true });
  }

  const sheet = ensureCustomerHeaders(ss.getSheets()[0]);

  if (action === "sync_all_customers") {
    sheet.clearContents();
    ensureCustomerHeaders(sheet);
    (body.customers || []).forEach((c, idx) => {
      sheet.appendRow([
        c.no || String(idx + 1),
        c.idpelanggan || "",
        c.nama || "",
        c.alamat || "",
        c.tarif || "",
        c.daya || "",
        c.gardu || "",
        c.tiang || "",
        c.latitude || "",
        c.longitude || "",
        c.foto_lokasi || "",
        c.merekkwh || "",
        c.nomorkwh || "",
        c.kategori_dlpd || "",
        c.sub_dlpd || "",
        c.tanggal_terakhir_diperiksa || "",
        c.keterangan_tambahan || ""
      ]);
    });
    return jsonOk({ synced: (body.customers || []).length });
  }

  const values = sheet.getDataRange().getValues();
  const headers = values[0].map(h => String(h).trim().toLowerCase().replace(/\s+/g, "_"));
  const idPelIdx = headers.indexOf("idpelanggan");
  const idIdx = headers.indexOf("id");
  const noIdx = headers.indexOf("no");
  const matchIdx = idPelIdx !== -1 ? idPelIdx : (idIdx !== -1 ? idIdx : noIdx);
  const targetKey = String(body.idpelanggan || body.id || body.no || "");

  if (action === "create") {
    const nextNo = body.no || String(values.length);
    const row = headers.map(h => {
      if (h === "no") return nextNo;
      if (h === "idpelanggan") return body.idpelanggan || body.id || ("IDPEL-" + Date.now());
      return body[h] || "";
    });
    sheet.appendRow(row);
    return jsonOk({ idpelanggan: targetKey });
  }

  if (matchIdx === -1) return jsonErr("Kolom 'IDPELANGGAN' wajib ada untuk ubah/hapus.");

  for (let i = 1; i < values.length; i++) {
    const cellVal = String(values[i][matchIdx]);
    if (cellVal === targetKey || cellVal === String(body.id || "")) {
      if (action === "delete") {
        sheet.deleteRow(i + 1);
        return jsonOk({ deleted: targetKey });
      }
      if (action === "update") {
        headers.forEach((h, col) => {
          if (body[h] !== undefined) {
            sheet.getRange(i + 1, col + 1).setValue(body[h]);
          }
        });
        return jsonOk({ updated: targetKey });
      }
    }
  }
  return jsonErr("IDPELANGGAN tidak ditemukan.");
}

function jsonOk(data) {
  return ContentService.createTextOutput(JSON.stringify({ status: "ok", data: data }))
    .setMimeType(ContentService.MimeType.JSON);
}

function jsonErr(msg) {
  return ContentService.createTextOutput(JSON.stringify({ status: "error", message: msg }))
    .setMimeType(ContentService.MimeType.JSON);
}
        """.trimIndent()

        const val ACCOUNT_CSV_TEMPLATE_HEADER =
            "id,fullName,username,passwordHash,role,isActive,profilePhotoUri,createdAtMs"

        val ACCOUNT_APPS_SCRIPT_TEMPLATE = """
// Script Khusus Spreadsheet Database Akun CEKO - Cek TO (Akses Admin Saja)
function doGet(e) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const sheet = ensureAccountHeaders(ss.getSheetByName("Akun_CEKO") || ss.getSheets()[0]);
  return jsonOk(sheetToObjects(sheet));
}

function ensureAccountHeaders(sheet) {
  if (sheet.getLastRow() === 0) {
    sheet.appendRow(["id", "fullName", "username", "passwordHash", "role", "isActive", "profilePhotoUri", "lastSeenEpochMs"]);
  }
  return sheet;
}

function sheetToObjects(sheet) {
  const values = sheet.getDataRange().getValues();
  if (values.length < 2) return [];
  const headers = values[0].map(h => String(h).trim());
  const rows = [];
  for (let i = 1; i < values.length; i++) {
    const obj = {};
    let hasValue = false;
    for (let j = 0; j < headers.length; j++) {
      const val = values[i][j];
      obj[headers[j]] = val === null || val === undefined ? "" : String(val);
      if (obj[headers[j]] !== "") hasValue = true;
    }
    if (hasValue) rows.push(obj);
  }
  return rows;
}

function doPost(e) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const body = JSON.parse(e.postData.contents);
  const action = body.action || "sync_users";
  let sheet = ss.getSheetByName("Akun_CEKO") || ss.getSheets()[0];
  if (action === "heartbeat") {
    const values = sheet.getDataRange().getValues();
    const headers = values[0].map(h => String(h).trim());
    const uIdx = headers.indexOf("username");
    let seenIdx = headers.indexOf("lastSeenEpochMs");
    if (seenIdx === -1) {
      seenIdx = headers.length;
      sheet.getRange(1, seenIdx + 1).setValue("lastSeenEpochMs");
    }
    for (let i = 1; i < values.length; i++) {
      if (String(values[i][uIdx]).toLowerCase() === String(body.username || "").toLowerCase()) {
        sheet.getRange(i + 1, seenIdx + 1).setValue(body.lastSeenEpochMs || String(Date.now()));
        break;
      }
    }
    return jsonOk({ ok: true });
  }
  if (action !== "sync_users") {
    return jsonErr("Spreadsheet ini khusus untuk database akun CEKO - Cek TO.");
  }
  sheet.setName("Akun_CEKO");
  sheet.clearContents();
  ensureAccountHeaders(sheet);
  (body.users || []).forEach(u => {
    sheet.appendRow([u.id, u.fullName, u.username, u.passwordHash, u.role, u.isActive, u.profilePhotoUri || "", u.lastSeenEpochMs || "0"]);
  });
  return jsonOk({ synced: (body.users || []).length });
}

function jsonOk(data) {
  return ContentService.createTextOutput(JSON.stringify({ status: "ok", data: data }))
    .setMimeType(ContentService.MimeType.JSON);
}

function jsonErr(msg) {
  return ContentService.createTextOutput(JSON.stringify({ status: "error", message: msg }))
    .setMimeType(ContentService.MimeType.JSON);
}
        """.trimIndent()
    }
}
