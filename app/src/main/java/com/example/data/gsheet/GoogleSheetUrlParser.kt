package com.example.data.gsheet

import com.example.model.ConnectionMode
import com.example.model.SheetConfig
import java.net.URI

object GoogleSheetUrlParser {

    private val SPREADSHEET_ID_REGEX = Regex("""/spreadsheets/d/([a-zA-Z0-9_-]{15,})""")
    private val BARE_ID_REGEX = Regex("""^[a-zA-Z0-9_-]{20,}$""")
    private val GID_REGEX = Regex("""[?&#]gid=(\d+)""")
    private val MAPS_AT_REGEX = Regex("""@(-?\d+(?:[.,]\d+)?),\s*(-?\d+(?:[.,]\d+)?)""")
    private val MAPS_QUERY_REGEX = Regex("""(?:q|ll|destination|center)=(-?\d+(?:[.,]\d+)?),\s*(-?\d+(?:[.,]\d+)?)""")
    private val MAPS_3D4D_REGEX = Regex("""!3d(-?\d+(?:[.,]\d+)?)!4d(-?\d+(?:[.,]\d+)?)""")
    private val COMBINED_LATLNG_REGEX = Regex("""^\s*(?:geo:)?(-?\d+(?:[.,]\d+)?)\s*[,;\s]+\s*(-?\d+(?:[.,]\d+)?)(?:\?.*)?\s*$""", RegexOption.IGNORE_CASE)
    private val DMS_PART_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*[°º]\s*(\d+(?:[.,]\d+)?)?\s*['′]?\s*(\d+(?:[.,]\d+)?)?\s*["″]?\s*([NSEW])""", RegexOption.IGNORE_CASE)

    fun parseInput(rawInput: String): Result<SheetConfig> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Masukkan link Google Sheets, Spreadsheet ID, atau URL Apps Script terlebih dahulu."))
        }

        if (BARE_ID_REGEX.matches(trimmed)) {
            return Result.success(
                SheetConfig(
                    rawInput = trimmed,
                    mode = ConnectionMode.PUBLIC_SHEET,
                    spreadsheetId = trimmed,
                    gid = "0",
                    databaseSheetUrl = "https://docs.google.com/spreadsheets/d/$trimmed/edit#gid=0"
                )
            )
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Format URL tidak valid."))

        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase() ?: ""

        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("Gunakan tautan HTTPS resmi dari docs.google.com atau script.google.com."))
        }

        return when {
            host == "script.google.com" && trimmed.contains("/macros/s/") -> {
                Result.success(
                    SheetConfig(
                        rawInput = trimmed,
                        mode = ConnectionMode.APPS_SCRIPT,
                        appsScriptUrl = trimmed
                    )
                )
            }
            host == "docs.google.com" && trimmed.contains("/spreadsheets/d/e/") -> {
                val csvUrl = buildPublishedCsvUrl(trimmed)
                Result.success(
                    SheetConfig(
                        rawInput = trimmed,
                        mode = ConnectionMode.PUBLIC_SHEET,
                        publishedCsvUrl = csvUrl,
                        databaseSheetUrl = trimmed
                    )
                )
            }
            host == "docs.google.com" -> {
                val idMatch = SPREADSHEET_ID_REGEX.find(trimmed)
                    ?: return Result.failure(IllegalArgumentException("ID Spreadsheet tidak ditemukan pada link tersebut."))
                val spreadsheetId = idMatch.groupValues[1]
                val gid = GID_REGEX.find(trimmed)?.groupValues?.get(1) ?: "0"
                Result.success(
                    SheetConfig(
                        rawInput = trimmed,
                        mode = ConnectionMode.PUBLIC_SHEET,
                        spreadsheetId = spreadsheetId,
                        gid = gid,
                        databaseSheetUrl = trimmed
                    )
                )
            }
            else -> {
                Result.failure(IllegalArgumentException("Domain tidak dikenali. Gunakan link docs.google.com/spreadsheets atau script.google.com."))
            }
        }
    }

    private fun buildPublishedCsvUrl(url: String): String {
        val base = url.substringBefore("#")
        return when {
            base.contains("output=csv") -> base
            base.contains("pubhtml") -> {
                val replaced = base.replace("pubhtml", "pub")
                if (replaced.contains("?")) "$replaced&output=csv" else "$replaced?output=csv"
            }
            base.contains("?") -> "$base&output=csv"
            else -> "$base?output=csv"
        }
    }

    fun buildCsvExportUrl(config: SheetConfig): String {
        if (config.publishedCsvUrl.isNotBlank()) return config.publishedCsvUrl
        val gidPart = config.gid.ifBlank { "0" }
        return "https://docs.google.com/spreadsheets/d/${config.spreadsheetId}/export?format=csv&gid=$gidPart"
    }

    fun parseCoordinate(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace("°", "").replace(" ", "")
        // Handle Indonesian comma decimal like "-6,2088" if there is only one comma and no dot
        val normalized = if (cleaned.contains(',') && !cleaned.contains('.')) {
            cleaned.replace(',', '.')
        } else {
            cleaned
        }
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun parseCombinedLatLng(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val match = COMBINED_LATLNG_REGEX.find(raw.trim()) ?: return null
        val lat = parseCoordinate(match.groupValues[1]) ?: return null
        val lng = parseCoordinate(match.groupValues[2]) ?: return null
        return validateLatLngPair(lat, lng)
    }

    fun parseGeotag(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        parseCombinedLatLng(raw)?.let { return it }
        extractCoordsFromMapsUrl(raw)?.let { return it }
        parseDmsGeotag(raw)?.let { return it }
        return null
    }

    fun parseDmsGeotag(raw: String): Pair<Double, Double>? {
        val parts = DMS_PART_REGEX.findAll(raw).toList()
        if (parts.size < 2) return null
        var lat: Double? = null
        var lng: Double? = null
        for (m in parts) {
            val deg = parseCoordinate(m.groupValues[1]) ?: continue
            val min = parseCoordinate(m.groupValues[2].ifBlank { "0" }) ?: 0.0
            val sec = parseCoordinate(m.groupValues[3].ifBlank { "0" }) ?: 0.0
            val dir = m.groupValues[4].uppercase()
            val decimal = deg + min / 60.0 + sec / 3600.0
            val signed = if (dir == "S" || dir == "W") -decimal else decimal
            if ((dir == "N" || dir == "S") && lat == null) {
                lat = signed
            } else if ((dir == "E" || dir == "W") && lng == null) {
                lng = signed
            }
        }
        if (lat == null || lng == null) return null
        return validateLatLngPair(lat, lng)
    }

    fun extractCoordsFromMapsUrl(url: String?): Pair<Double, Double>? {
        if (url.isNullOrBlank()) return null
        val candidate = url.trim()
        val match = MAPS_3D4D_REGEX.find(candidate)
            ?: MAPS_AT_REGEX.find(candidate)
            ?: MAPS_QUERY_REGEX.find(candidate)
            ?: return null
        val lat = parseCoordinate(match.groupValues[1]) ?: return null
        val lng = parseCoordinate(match.groupValues[2]) ?: return null
        return validateLatLngPair(lat, lng)
    }

    fun validateLatLngPair(lat: Double, lng: Double): Pair<Double, Double>? {
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        if (lat == 0.0 && lng == 0.0) return null
        return lat to lng
    }

    fun isSafeGoogleRedirectHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase()
        return h == "docs.google.com" ||
            h == "script.google.com" ||
            h == "script.googleusercontent.com" ||
            h.endsWith(".googleusercontent.com")
    }
}
