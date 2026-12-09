package com.example.model

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

@Serializable
enum class ToInspectionStatus(
    val label: String,
    val isCompleted: Boolean
) {
    BELUM_DIPERIKSA("Belum Diperiksa", false),
    SUDAH_PERIKSA("Sudah Periksa", true),
    TIDAK_KETEMU("Tidak Ketemu", true),
    ALASAN_LAIN("Alasan Lain", true);

    companion object {
        fun fromRaw(raw: String): ToInspectionStatus {
            val clean = raw.trim()
            if (clean.isBlank()) return BELUM_DIPERIKSA
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.label.equals(clean, ignoreCase = true)
            } ?: ALASAN_LAIN
        }
    }
}

@Serializable
data class Customer(
    val id: String,
    val no: String = "",
    val idPelanggan: String = "",
    val name: String,
    val address: String = "",
    val tarif: String = "",
    val daya: String = "",
    val gardu: String = "",
    val tiang: String = "",
    val phone: String = "",
    val email: String = "",
    val category: String = "Normal",
    val kategoriDlpd: String = "",
    val subDlpd: String = "",
    val tanggalTerakhirDiperiksa: String = "",
    val tanggalUploadTo: String = "",
    val terakhirDiperiksaEpm: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val mapsUrl: String = "",
    val housePhotoUrl: String = "",
    val notes: String = "",
    val extraFields: Map<String, String> = emptyMap(),
    val isGeocoded: Boolean = false,
    val inspectionStatus: String = "",
    val inspectionReason: String = "",
    val inspectedBy: String = "",
    val inspectedAtMs: Long = 0L,
    val inspectionPhotoUrl: String = "",
    val inspectionPhotoTimestampMs: Long = 0L,
    val inspectionPhotoLat: Double? = null,
    val inspectionPhotoLng: Double? = null,
    val gpsCorrected: Boolean = false
) {
    val resolvedInspectionStatus: ToInspectionStatus
        get() = ToInspectionStatus.fromRaw(inspectionStatus)

    val isToCompleted: Boolean
        get() = resolvedInspectionStatus.isCompleted

    val effectiveDlpdCategory: String
        get() = kategoriDlpd.ifBlank { category }.ifBlank { "Normal" }

    val displayUploadToDate: String
        get() = tanggalUploadTo.trim().ifBlank { "Belum tercatat" }

    val displayTerakhirDiperiksaDatabase: String
        get() = terakhirDiperiksaEpm.trim().ifBlank {
            tanggalTerakhirDiperiksa.trim().ifBlank { "BELUM PERIKSA" }
        }

    val formattedDaya: String
        get() {
            val trimmed = daya.trim()
            if (trimmed.isBlank()) return ""
            return if (trimmed.all { it.isDigit() || it == '.' || it == ',' }) {
                "$trimmed VA"
            } else {
                trimmed
            }
        }

    val tarifDayaSummary: String
        get() = listOf(tarif.trim(), formattedDaya)
            .filter { it.isNotBlank() }
            .joinToString(" / ")

    val garduTiangSummary: String
        get() = listOfNotNull(
            gardu.trim().takeIf { it.isNotBlank() }?.let { "Gardu: $it" },
            tiang.trim().takeIf { it.isNotBlank() }?.let { "Tiang: $it" }
        ).joinToString(" • ")

    val hasValidCoordinates: Boolean
        get() = latitude != null && longitude != null &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)

    val geotagString: String
        get() = if (hasValidCoordinates) {
            String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
        } else {
            ""
        }

    val geotagDmsString: String
        get() {
            if (!hasValidCoordinates) return ""
            return "${toDms(latitude!!, true)}  ${toDms(longitude!!, false)}"
        }

    private fun toDms(value: Double, isLat: Boolean): String {
        val dir = if (isLat) {
            if (value >= 0) "N" else "S"
        } else {
            if (value >= 0) "E" else "W"
        }
        val absVal = abs(value)
        val deg = absVal.toInt()
        val minFloat = (absVal - deg) * 60.0
        val min = minFloat.toInt()
        val sec = (minFloat - min) * 60.0
        return String.format(Locale.US, "%d°%02d'%04.1f\"%s", deg, min, sec, dir)
    }

    companion object {
        const val EPM_SOURCE_NOTE = "data diambil dari EPM"
    }
}

@Serializable
data class SheetDiagnostics(
    val detectedHeaders: List<String> = emptyList(),
    val totalRows: Int = 0,
    val mappedLocationsCount: Int = 0,
    val geocodedCount: Int = 0
)

@Serializable
enum class ConnectionMode {
    NONE,
    LOCAL_ADMIN_SHEET,
    PUBLIC_SHEET,
    APPS_SCRIPT
}

@Serializable
data class SheetConfig(
    val rawInput: String = "",
    val mode: ConnectionMode = ConnectionMode.LOCAL_ADMIN_SHEET,
    val spreadsheetId: String = "",
    val gid: String = "0",
    val publishedCsvUrl: String = "",
    val appsScriptUrl: String = "",
    val databaseSheetUrl: String = "",
    val isFixedDatabaseLocked: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val diagnostics: SheetDiagnostics? = null
) {
    val isConnected: Boolean
        get() = mode != ConnectionMode.NONE

    val isWriteEnabled: Boolean
        get() = mode == ConnectionMode.APPS_SCRIPT && appsScriptUrl.isNotBlank()

    val isAdminEditable: Boolean
        get() = mode == ConnectionMode.LOCAL_ADMIN_SHEET || isWriteEnabled

    val displayDatabaseLink: String
        get() = when {
            databaseSheetUrl.isNotBlank() -> databaseSheetUrl
            spreadsheetId.isNotBlank() -> "https://docs.google.com/spreadsheets/d/$spreadsheetId/edit#gid=${gid.ifBlank { "0" }}"
            publishedCsvUrl.isNotBlank() -> publishedCsvUrl
            rawInput.isNotBlank() && !rawInput.contains("/macros/s/") -> rawInput
            else -> ""
        }

    val effectiveDisplayLink: String
        get() = displayDatabaseLink.ifBlank { appsScriptUrl }.ifBlank { rawInput }

    val hasCloudLink: Boolean
        get() = displayDatabaseLink.isNotBlank() || appsScriptUrl.isNotBlank() || rawInput.isNotBlank()
}

enum class CustomerSortOption(val label: String) {
    NAME_ASC("Nama A–Z"),
    IDPEL_ASC("ID Pelanggan"),
    NEAREST("Terdekat"),
    CATEGORY("Kategori DLPD")
}
