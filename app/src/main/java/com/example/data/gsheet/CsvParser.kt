package com.example.data.gsheet

import com.example.model.Customer
import com.example.model.SheetDiagnostics
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CsvColKind {
    NO,
    IDPEL,
    LEGACY_ID,
    NAME,
    ADDRESS,
    TARIF,
    DAYA,
    GARDU,
    TIANG,
    PHONE,
    EMAIL,
    KATEGORI_DLPD,
    SUB_DLPD,
    TANGGAL_PERIKSA,
    TANGGAL_UPLOAD_TO,
    TERAKHIR_DIPERIKSA_EPM,
    IGNORED,
    CATEGORY,
    LAT,
    LNG,
    COORD,
    MAPS_URL,
    PHOTO_URL,
    NOTES,
    INSPECTION_STATUS,
    INSPECTION_REASON,
    INSPECTED_BY,
    INSPECTED_AT_MS,
    INSPECTION_PHOTO_URL,
    INSPECTION_PHOTO_TS_MS,
    INSPECTION_PHOTO_LAT,
    INSPECTION_PHOTO_LNG,
    GPS_CORRECTED,
    EXTRA
}

object CsvParser {

    val CANONICAL_HEADERS = listOf(
        "NO",
        "IDPELANGGAN",
        "Nama",
        "Alamat",
        "Tarif",
        "Daya",
        "Gardu",
        "Tiang",
        "Latitude",
        "Longitude",
        "Foto lokasi",
        "kategori DLPD",
        "Sub DLPD",
        "Tanggal Terakhir diperiksa",
        "Tanggal Upload TO",
        "Terakhir Diperiksa EPM",
        "Keterangan tambahan"
    )

    val FULL_DATABASE_HEADERS = listOf(
        "id",
        "no_urut",
        "id_pelanggan",
        "nama",
        "alamat",
        "tarif",
        "daya",
        "gardu",
        "tiang",
        "telepon",
        "email",
        "kategori_dlpd",
        "sub_dlpd",
        "tanggal_terakhir_diperiksa",
        "tanggal_upload_to",
        "terakhir_diperiksa_epm",
        "latitude",
        "longitude",
        "maps_url",
        "foto_lokasi",
        "keterangan",
        "inspection_status",
        "inspection_reason",
        "inspected_by",
        "inspected_at_ms",
        "inspection_photo_url",
        "inspection_photo_timestamp_ms",
        "inspection_photo_lat",
        "inspection_photo_lng",
        "gps_corrected"
    )

    val INSPECTED_EXPORT_HEADERS = listOf(
        "No",
        "IDPELANGGAN",
        "Nama Pelanggan",
        "Alamat",
        "Tarif",
        "Daya",
        "Gardu",
        "Tiang",
        "Kategori DLPD",
        "Sub DLPD",
        "Tanggal Upload TO (EPM)",
        "Terakhir Diperiksa (EPM)",
        "Status Pemeriksaan",
        "Alasan / Catatan",
        "Petugas Pemeriksa",
        "Waktu Pemeriksaan",
        "Tanggal Terakhir Diperiksa",
        "Latitude",
        "Longitude",
        "Koreksi Tagging GPS",
        "Geotag Foto Periksa",
        "Waktu Foto Periksa",
        "Foto Lokasi",
        "Foto Hasil Pemeriksaan"
    )

    fun parseCustomersCsv(csvText: String): Pair<List<Customer>, SheetDiagnostics> {
        val cleaned = csvText.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return emptyList<Customer>() to SheetDiagnostics()
        }
        return BufferedReader(StringReader(cleaned)).use { reader ->
            parseCustomersCsvStream(reader)
        }
    }

    /**
     * Streaming CSV parser optimized for 40k–100k+ customer datasets without allocating
     * per-row HashMaps or loading multiple full-file string copies.
     */
    fun parseCustomersCsvStream(reader: BufferedReader): Pair<List<Customer>, SheetDiagnostics> {
        val headerRow = readNextCsvRow(reader, null) ?: return emptyList<Customer>() to SheetDiagnostics()
        val firstHeaderLine = headerRow.joinToString(",") { "\"$it\"" }
        // Re-detect delimiter accurately from the raw header if semicolon-separated
        val delimiter: Char = if (headerRow.size == 1 && headerRow[0].contains(';')) ';' else ','
        val normalizedHeaderCols = if (delimiter == ';') {
            parseRows(headerRow[0], ';').firstOrNull().orEmpty()
        } else {
            headerRow
        }

        val headers = normalizedHeaderCols.mapIndexed { idx, h ->
            val clean = if (idx == 0) h.removePrefix("\uFEFF") else h
            clean.trim()
        }
        val nonBlankHeaders = headers.filter { it.isNotBlank() }
        if (nonBlankHeaders.isEmpty()) {
            return emptyList<Customer>() to SheetDiagnostics()
        }

        val colKinds = Array(headers.size) { colIdx ->
            classifyHeader(headers[colIdx])
        }

        val customers = ArrayList<Customer>(1024)
        val usedIds = HashSet<String>(1024)
        var rowNumber = 0

        while (true) {
            val row = readNextCsvRow(reader, delimiter) ?: break
            rowNumber++
            if (row.isEmpty() || row.all { it.isBlank() }) continue

            val parsed = mapIndexedRowToCustomer(headers, colKinds, row, rowNumber) ?: continue
            var uniqueId = parsed.id
            if (!usedIds.add(uniqueId)) {
                uniqueId = "${parsed.id}-r$rowNumber"
                usedIds.add(uniqueId)
            }
            customers.add(if (uniqueId == parsed.id) parsed else parsed.copy(id = uniqueId))
        }

        if (customers.isEmpty()) {
            return emptyList<Customer>() to SheetDiagnostics(detectedHeaders = nonBlankHeaders)
        }

        val mappedCount = customers.count { it.hasValidCoordinates }
        return customers to SheetDiagnostics(
            detectedHeaders = nonBlankHeaders,
            totalRows = customers.size,
            mappedLocationsCount = mappedCount
        )
    }

    private fun readNextCsvRow(reader: BufferedReader, forcedDelimiter: Char?): List<String>? {
        val firstCharInt = reader.read()
        if (firstCharInt == -1) return null

        val row = ArrayList<String>(28)
        val field = StringBuilder(64)
        var inQuotes = false
        var detectedDelimiter = forcedDelimiter

        var currentInt = firstCharInt
        while (currentInt != -1) {
            val c = currentInt.toChar()
            if (inQuotes) {
                if (c == '"') {
                    reader.mark(2)
                    val nextInt = reader.read()
                    if (nextInt == '"'.code) {
                        field.append('"')
                    } else {
                        inQuotes = false
                        if (nextInt == -1) {
                            break
                        }
                        currentInt = nextInt
                        continue
                    }
                } else {
                    field.append(c)
                }
            } else {
                val activeDelim = detectedDelimiter ?: when (c) {
                    ',' -> {
                        detectedDelimiter = ','
                        ','
                    }
                    ';' -> {
                        detectedDelimiter = ';'
                        ';'
                    }
                    else -> null
                }
                when {
                    c == '"' -> inQuotes = true
                    activeDelim != null && c == activeDelim -> {
                        row.add(field.toString().trim())
                        field.setLength(0)
                    }
                    c == '\r' -> {
                        reader.mark(2)
                        val nextInt = reader.read()
                        if (nextInt != '\n'.code && nextInt != -1) {
                            reader.reset()
                        }
                        break
                    }
                    c == '\n' -> {
                        break
                    }
                    else -> field.append(c)
                }
            }
            currentInt = reader.read()
        }
        row.add(field.toString().trim())
        return row
    }

    private fun classifyHeader(rawHeader: String): CsvColKind {
        val key = rawHeader.trim().lowercase()
            .replace("_", " ")
            .replace("-", " ")
            .replace(Regex("\\s+"), " ")
        return when {
            key.isBlank() -> CsvColKind.IGNORED
            key in NO_KEYS -> CsvColKind.NO
            key in IDPEL_KEYS -> CsvColKind.IDPEL
            key in LEGACY_ID_KEYS -> CsvColKind.LEGACY_ID
            key in NAME_KEYS -> CsvColKind.NAME
            key in ADDRESS_KEYS -> CsvColKind.ADDRESS
            key in TARIF_KEYS -> CsvColKind.TARIF
            key in DAYA_KEYS -> CsvColKind.DAYA
            key in GARDU_KEYS -> CsvColKind.GARDU
            key in TIANG_KEYS -> CsvColKind.TIANG
            key in PHONE_KEYS -> CsvColKind.PHONE
            key in EMAIL_KEYS -> CsvColKind.EMAIL
            key in KATEGORI_DLPD_KEYS -> CsvColKind.KATEGORI_DLPD
            key in SUB_DLPD_KEYS -> CsvColKind.SUB_DLPD
            key in TANGGAL_PERIKSA_KEYS -> CsvColKind.TANGGAL_PERIKSA
            key in TANGGAL_UPLOAD_TO_KEYS -> CsvColKind.TANGGAL_UPLOAD_TO
            key in TERAKHIR_DIPERIKSA_EPM_KEYS -> CsvColKind.TERAKHIR_DIPERIKSA_EPM
            key in LEGACY_IGNORED_METER_KEYS -> CsvColKind.IGNORED
            key in INTERNAL_IGNORED_KEYS -> CsvColKind.IGNORED
            key in CATEGORY_KEYS -> CsvColKind.CATEGORY
            key in LAT_KEYS -> CsvColKind.LAT
            key in LNG_KEYS -> CsvColKind.LNG
            key in COORD_KEYS -> CsvColKind.COORD
            key in MAPS_KEYS -> CsvColKind.MAPS_URL
            key in PHOTO_KEYS -> CsvColKind.PHOTO_URL
            key in NOTES_KEYS -> CsvColKind.NOTES
            key in INSPECTION_STATUS_KEYS -> CsvColKind.INSPECTION_STATUS
            key in INSPECTION_REASON_KEYS -> CsvColKind.INSPECTION_REASON
            key in INSPECTED_BY_KEYS -> CsvColKind.INSPECTED_BY
            key in INSPECTED_AT_MS_KEYS -> CsvColKind.INSPECTED_AT_MS
            key in INSPECTION_PHOTO_URL_KEYS -> CsvColKind.INSPECTION_PHOTO_URL
            key in INSPECTION_PHOTO_TS_KEYS -> CsvColKind.INSPECTION_PHOTO_TS_MS
            key in INSPECTION_PHOTO_LAT_KEYS -> CsvColKind.INSPECTION_PHOTO_LAT
            key in INSPECTION_PHOTO_LNG_KEYS -> CsvColKind.INSPECTION_PHOTO_LNG
            key in GPS_CORRECTED_KEYS -> CsvColKind.GPS_CORRECTED
            else -> CsvColKind.EXTRA
        }
    }

    private fun mapIndexedRowToCustomer(
        headers: List<String>,
        colKinds: Array<CsvColKind>,
        row: List<String>,
        rowNumber: Int
    ): Customer? {
        var no = ""
        var idPelanggan = ""
        var legacyId = ""
        var name = ""
        var address = ""
        var tarif = ""
        var daya = ""
        var gardu = ""
        var tiang = ""
        var phone = ""
        var email = ""
        var category = ""
        var kategoriDlpd = ""
        var subDlpd = ""
        var tanggalTerakhirDiperiksa = ""
        var tanggalUploadTo = ""
        var terakhirDiperiksaEpm = ""
        var latRaw: String? = null
        var lngRaw: String? = null
        var geotagRaw: String? = null
        var mapsUrl = ""
        var housePhotoUrl = ""
        var notes = ""
        var inspectionStatus = ""
        var inspectionReason = ""
        var inspectedBy = ""
        var inspectedAtMs = 0L
        var inspectionPhotoUrl = ""
        var inspectionPhotoTimestampMs = 0L
        var inspectionPhotoLat: Double? = null
        var inspectionPhotoLng: Double? = null
        var gpsCorrected = false
        var extraFields: LinkedHashMap<String, String>? = null

        val limit = minOf(colKinds.size, row.size)
        for (idx in 0 until limit) {
            val value = row[idx]
            if (value.isEmpty()) continue
            when (colKinds[idx]) {
                CsvColKind.NO -> if (no.isBlank()) no = value
                CsvColKind.IDPEL -> if (idPelanggan.isBlank()) idPelanggan = value
                CsvColKind.LEGACY_ID -> if (legacyId.isBlank()) legacyId = value
                CsvColKind.NAME -> if (name.isBlank()) name = value
                CsvColKind.ADDRESS -> if (address.isBlank()) address = value
                CsvColKind.TARIF -> if (tarif.isBlank()) tarif = value
                CsvColKind.DAYA -> if (daya.isBlank()) daya = value
                CsvColKind.GARDU -> if (gardu.isBlank()) gardu = value
                CsvColKind.TIANG -> if (tiang.isBlank()) tiang = value
                CsvColKind.PHONE -> if (phone.isBlank()) phone = value
                CsvColKind.EMAIL -> if (email.isBlank()) email = value
                CsvColKind.KATEGORI_DLPD -> if (kategoriDlpd.isBlank()) kategoriDlpd = value
                CsvColKind.SUB_DLPD -> if (subDlpd.isBlank()) subDlpd = value
                CsvColKind.TANGGAL_PERIKSA -> if (tanggalTerakhirDiperiksa.isBlank()) tanggalTerakhirDiperiksa = value
                CsvColKind.TANGGAL_UPLOAD_TO -> if (tanggalUploadTo.isBlank()) tanggalUploadTo = value
                CsvColKind.TERAKHIR_DIPERIKSA_EPM -> if (terakhirDiperiksaEpm.isBlank()) terakhirDiperiksaEpm = value
                CsvColKind.IGNORED -> Unit
                CsvColKind.CATEGORY -> if (category.isBlank()) category = value
                CsvColKind.LAT -> if (latRaw.isNullOrBlank()) latRaw = value
                CsvColKind.LNG -> if (lngRaw.isNullOrBlank()) lngRaw = value
                CsvColKind.COORD -> if (geotagRaw.isNullOrBlank()) geotagRaw = value
                CsvColKind.MAPS_URL -> if (mapsUrl.isBlank()) mapsUrl = value
                CsvColKind.PHOTO_URL -> if (housePhotoUrl.isBlank()) housePhotoUrl = value
                CsvColKind.NOTES -> if (notes.isBlank()) notes = value
                CsvColKind.INSPECTION_STATUS -> if (inspectionStatus.isBlank()) inspectionStatus = value
                CsvColKind.INSPECTION_REASON -> if (inspectionReason.isBlank()) inspectionReason = value
                CsvColKind.INSPECTED_BY -> if (inspectedBy.isBlank()) inspectedBy = value
                CsvColKind.INSPECTED_AT_MS -> if (inspectedAtMs == 0L) inspectedAtMs = value.toLongOrNull() ?: 0L
                CsvColKind.INSPECTION_PHOTO_URL -> if (inspectionPhotoUrl.isBlank()) inspectionPhotoUrl = value
                CsvColKind.INSPECTION_PHOTO_TS_MS -> if (inspectionPhotoTimestampMs == 0L) inspectionPhotoTimestampMs = value.toLongOrNull() ?: 0L
                CsvColKind.INSPECTION_PHOTO_LAT -> if (inspectionPhotoLat == null) inspectionPhotoLat = GoogleSheetUrlParser.parseCoordinate(value)
                CsvColKind.INSPECTION_PHOTO_LNG -> if (inspectionPhotoLng == null) inspectionPhotoLng = GoogleSheetUrlParser.parseCoordinate(value)
                CsvColKind.GPS_CORRECTED -> gpsCorrected = value == "1" || value.equals("true", ignoreCase = true)
                CsvColKind.EXTRA -> {
                    val map = extraFields ?: LinkedHashMap<String, String>(4).also { extraFields = it }
                    map[headers[idx]] = value
                }
            }
        }

        if (name.isBlank() && idPelanggan.isBlank() && address.isBlank()) {
            return null
        }

        val resolvedCoords = resolveCoordinates(latRaw, lngRaw, geotagRaw, mapsUrl)
        val resolvedName = name.ifBlank {
            if (idPelanggan.isNotBlank()) "IDPEL $idPelanggan" else "Pelanggan #$rowNumber"
        }
        val resolvedIdPel = idPelanggan.ifBlank { legacyId }
        val resolvedId = resolvedIdPel.ifBlank {
            if (no.isNotBlank()) "no-$no-$rowNumber" else "row-$rowNumber-${resolvedName.hashCode()}"
        }
        val resolvedCategory = kategoriDlpd.ifBlank { category }.ifBlank { "Normal" }

        return Customer(
            id = resolvedId,
            no = no.ifBlank { rowNumber.toString() },
            idPelanggan = resolvedIdPel,
            name = resolvedName,
            address = address,
            tarif = tarif,
            daya = daya,
            gardu = gardu,
            tiang = tiang,
            phone = phone,
            email = email,
            category = resolvedCategory,
            kategoriDlpd = kategoriDlpd.ifBlank { resolvedCategory },
            subDlpd = subDlpd,
            tanggalTerakhirDiperiksa = tanggalTerakhirDiperiksa,
            tanggalUploadTo = tanggalUploadTo,
            terakhirDiperiksaEpm = terakhirDiperiksaEpm,
            latitude = resolvedCoords?.first,
            longitude = resolvedCoords?.second,
            mapsUrl = mapsUrl,
            housePhotoUrl = housePhotoUrl,
            notes = notes,
            extraFields = extraFields ?: emptyMap(),
            inspectionStatus = inspectionStatus,
            inspectionReason = inspectionReason,
            inspectedBy = inspectedBy,
            inspectedAtMs = inspectedAtMs,
            inspectionPhotoUrl = inspectionPhotoUrl,
            inspectionPhotoTimestampMs = inspectionPhotoTimestampMs,
            inspectionPhotoLat = inspectionPhotoLat,
            inspectionPhotoLng = inspectionPhotoLng,
            gpsCorrected = gpsCorrected
        )
    }

    fun writeCustomersToCsv(customers: List<Customer>, writer: BufferedWriter) {
        writer.write(FULL_DATABASE_HEADERS.joinToString(",") { escapeCsvCell(it) })
        writer.newLine()
        val lineSb = StringBuilder(256)
        customers.forEachIndexed { index, c ->
            lineSb.setLength(0)
            appendCsvField(lineSb, c.id, first = true)
            appendCsvField(lineSb, c.no.ifBlank { (index + 1).toString() })
            appendCsvField(lineSb, c.idPelanggan.ifBlank { c.id })
            appendCsvField(lineSb, c.name)
            appendCsvField(lineSb, c.address)
            appendCsvField(lineSb, c.tarif)
            appendCsvField(lineSb, c.daya)
            appendCsvField(lineSb, c.gardu)
            appendCsvField(lineSb, c.tiang)
            appendCsvField(lineSb, c.phone)
            appendCsvField(lineSb, c.email)
            appendCsvField(lineSb, c.effectiveDlpdCategory)
            appendCsvField(lineSb, c.subDlpd)
            appendCsvField(lineSb, c.tanggalTerakhirDiperiksa)
            appendCsvField(lineSb, c.tanggalUploadTo)
            appendCsvField(lineSb, c.terakhirDiperiksaEpm)
            appendCsvField(lineSb, c.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
            appendCsvField(lineSb, c.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
            appendCsvField(lineSb, c.mapsUrl)
            appendCsvField(lineSb, c.housePhotoUrl)
            appendCsvField(lineSb, c.notes)
            appendCsvField(lineSb, c.inspectionStatus)
            appendCsvField(lineSb, c.inspectionReason)
            appendCsvField(lineSb, c.inspectedBy)
            appendCsvField(lineSb, if (c.inspectedAtMs > 0L) c.inspectedAtMs.toString() else "0")
            appendCsvField(lineSb, c.inspectionPhotoUrl)
            appendCsvField(lineSb, if (c.inspectionPhotoTimestampMs > 0L) c.inspectionPhotoTimestampMs.toString() else "0")
            appendCsvField(lineSb, c.inspectionPhotoLat?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
            appendCsvField(lineSb, c.inspectionPhotoLng?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
            appendCsvField(lineSb, if (c.gpsCorrected) "1" else "0")
            writer.write(lineSb.toString())
            writer.newLine()
        }
        writer.flush()
    }

    private fun appendCsvField(sb: StringBuilder, value: String, first: Boolean = false) {
        if (!first) sb.append(',')
        val needsQuotes = value.indexOf(',') >= 0 ||
            value.indexOf('"') >= 0 ||
            value.indexOf('\n') >= 0 ||
            value.indexOf('\r') >= 0
        if (!needsQuotes) {
            sb.append(value)
            return
        }
        sb.append('"')
        for (i in value.indices) {
            val ch = value[i]
            if (ch == '"') sb.append("\"\"") else sb.append(ch)
        }
        sb.append('"')
    }

    fun exportCustomersToCsv(customers: List<Customer>): String {
        val sb = StringBuilder()
        sb.appendLine(CANONICAL_HEADERS.joinToString(",") { escapeCsvCell(it) })
        customers.forEachIndexed { index, c ->
            val latStr = c.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
            val lngStr = c.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
            val cols = listOf(
                c.no.ifBlank { (index + 1).toString() },
                c.idPelanggan.ifBlank { c.id },
                c.name,
                c.address,
                c.tarif,
                c.daya,
                c.gardu,
                c.tiang,
                latStr,
                lngStr,
                c.housePhotoUrl,
                c.effectiveDlpdCategory,
                c.subDlpd,
                c.tanggalTerakhirDiperiksa,
                c.tanggalUploadTo,
                c.terakhirDiperiksaEpm,
                c.notes
            )
            sb.appendLine(cols.joinToString(",") { escapeCsvCell(it) })
        }
        return sb.toString()
    }

    fun exportInspectedCustomersToCsv(
        customers: List<Customer>,
        delimiter: Char = ',',
        includeBom: Boolean = true
    ): String {
        val totalTo = customers.size
        val inspected = customers.filter { it.isToCompleted }
        val pendingCount = (totalTo - inspected.size).coerceAtLeast(0)
        val sudahCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.SUDAH_PERIKSA }
        val tidakKetemuCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.TIDAK_KETEMU }
        val alasanLainCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.ALASAN_LAIN }
        val gpsCorrectedCount = inspected.count { it.gpsCorrected }
        val withPhotoCount = inspected.count { it.inspectionPhotoUrl.isNotBlank() }
        val progressPct = if (totalTo > 0) String.format(Locale.US, "%.1f%%", (inspected.size * 100.0) / totalTo) else "0.0%"
        val sep = delimiter.toString()

        val sb = StringBuilder(inspected.size * 220 + 1024)
        if (includeBom) sb.append('\uFEFF')

        val summaryRows = listOf(
            listOf("REKAP HASIL PEMERIKSAAN TO P2TL - ULP CICURUG", ""),
            listOf("Tanggal Ekspor", formatDateTime(System.currentTimeMillis())),
            listOf("Total TO di Database", totalTo.toString()),
            listOf("Total Sudah Diperiksa", inspected.size.toString()),
            listOf("Persentase Selesai", progressPct),
            listOf("Belum Diperiksa", pendingCount.toString()),
            listOf("Kriteria: Sudah Periksa", sudahCount.toString()),
            listOf("Kriteria: Tidak Ketemu", tidakKetemuCount.toString()),
            listOf("Kriteria: Alasan Lain", alasanLainCount.toString()),
            listOf("Koreksi Tagging GPS", gpsCorrectedCount.toString()),
            listOf("Foto Hasil Terlampir", withPhotoCount.toString())
        )
        summaryRows.forEach { pair ->
            sb.appendLine(pair.joinToString(sep) { escapeCsvCell(it, delimiter) })
        }
        sb.appendLine()

        sb.appendLine(INSPECTED_EXPORT_HEADERS.joinToString(sep) { escapeCsvCell(it, delimiter) })
        inspected.forEachIndexed { idx, c ->
            val row = buildInspectedExportRow(idx + 1, c)
            sb.appendLine(row.joinToString(sep) { escapeCsvCell(it, delimiter) })
        }
        return sb.toString()
    }

    /**
     * Generates an Excel-compatible SpreadsheetML (.xls) XML workbook containing
     * a summary report (Total TO, Total Diperiksa, Kriteria Periksa, DLPD & Petugas)
     * + detailed inspected customer rows. Opens natively in Microsoft Excel,
     * WPS Office, LibreOffice Calc, and Google Sheets.
     */
    fun exportInspectedCustomersToExcelXml(customers: List<Customer>): String {
        val totalTo = customers.size
        val inspected = customers.filter { it.isToCompleted }
        val pendingCount = (totalTo - inspected.size).coerceAtLeast(0)
        val sudahCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.SUDAH_PERIKSA }
        val tidakKetemuCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.TIDAK_KETEMU }
        val alasanLainCount = inspected.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.ALASAN_LAIN }
        val gpsCorrectedCount = inspected.count { it.gpsCorrected }
        val withPhotoCount = inspected.count { it.inspectionPhotoUrl.isNotBlank() }
        val progressPct = if (totalTo > 0) String.format(Locale.US, "%.1f%%", (inspected.size * 100.0) / totalTo) else "0.0%"
        val generatedAt = formatDateTime(System.currentTimeMillis())

        val dlpdGroups = customers.groupBy { it.effectiveDlpdCategory.ifBlank { "Lainnya" } }
            .entries
            .sortedByDescending { it.value.size }
        val inspectorGroups = inspected.groupBy { it.inspectedBy.ifBlank { "Tidak Tercatat" } }
            .entries
            .sortedByDescending { it.value.size }

        val sb = StringBuilder(inspected.size * 512 + 4096)
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<?mso-application progid="Excel.Sheet"?>""")
        sb.appendLine(
            """<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">"""
        )
        sb.appendLine("""  <Styles>""")
        sb.appendLine("""    <Style ss:ID="Title"><Font ss:Bold="1" ss:Size="13"/></Style>""")
        sb.appendLine("""    <Style ss:ID="Section"><Font ss:Bold="1" ss:Size="11" ss:Color="#0F766E"/></Style>""")
        sb.appendLine("""    <Style ss:ID="Header"><Font ss:Bold="1" ss:Color="#FFFFFF"/><Interior ss:Color="#0F766E" ss:Pattern="Solid"/></Style>""")
        sb.appendLine("""    <Style ss:ID="SummaryLabel"><Font ss:Bold="1"/><Interior ss:Color="#F1F5F9" ss:Pattern="Solid"/></Style>""")
        sb.appendLine("""  </Styles>""")

        // Worksheet 1: Ringkasan Report
        sb.appendLine("""  <Worksheet ss:Name="Ringkasan Report">""")
        sb.appendLine("""    <Table>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="Title"><Data ss:Type="String">LAPORAN PELANGGAN SUDAH DIPERIKSA - P2TL ULP CICURUG</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell><Data ss:Type="String">Diekspor pada: ${escapeXml(generatedAt)}</Data></Cell></Row>""")
        sb.appendLine("""      <Row/>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="Section"><Data ss:Type="String">REKAP GLOBAL DATABASE TO</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Total Seluruh Data TO (Database)</Data></Cell><Cell><Data ss:Type="Number">$totalTo</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Total Sudah Diperiksa</Data></Cell><Cell><Data ss:Type="Number">${inspected.size}</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Persentase Selesai</Data></Cell><Cell><Data ss:Type="String">${escapeXml(progressPct)}</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Belum Diperiksa</Data></Cell><Cell><Data ss:Type="Number">$pendingCount</Data></Cell></Row>""")
        sb.appendLine("""      <Row/>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="Section"><Data ss:Type="String">REKAP KRITERIA PERIKSA</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Kriteria: Sudah Periksa</Data></Cell><Cell><Data ss:Type="Number">$sudahCount</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Kriteria: Tidak Ketemu</Data></Cell><Cell><Data ss:Type="Number">$tidakKetemuCount</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Kriteria: Alasan Lain</Data></Cell><Cell><Data ss:Type="Number">$alasanLainCount</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Koreksi Tagging GPS</Data></Cell><Cell><Data ss:Type="Number">$gpsCorrectedCount</Data></Cell></Row>""")
        sb.appendLine("""      <Row><Cell ss:StyleID="SummaryLabel"><Data ss:Type="String">Foto Hasil Periksa Terlampir</Data></Cell><Cell><Data ss:Type="Number">$withPhotoCount</Data></Cell></Row>""")

        if (dlpdGroups.isNotEmpty()) {
            sb.appendLine("""      <Row/>""")
            sb.appendLine("""      <Row><Cell ss:StyleID="Section"><Data ss:Type="String">REKAP PER KATEGORI DLPD</Data></Cell></Row>""")
            sb.appendLine("""      <Row><Cell ss:StyleID="Header"><Data ss:Type="String">Kategori DLPD</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Total TO</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Sudah Diperiksa</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Belum Diperiksa</Data></Cell></Row>""")
            dlpdGroups.forEach { (cat, list) ->
                val done = list.count { it.isToCompleted }
                val rem = (list.size - done).coerceAtLeast(0)
                sb.appendLine("""      <Row><Cell><Data ss:Type="String">${escapeXml(cat)}</Data></Cell><Cell><Data ss:Type="Number">${list.size}</Data></Cell><Cell><Data ss:Type="Number">$done</Data></Cell><Cell><Data ss:Type="Number">$rem</Data></Cell></Row>""")
            }
        }

        if (inspectorGroups.isNotEmpty()) {
            sb.appendLine("""      <Row/>""")
            sb.appendLine("""      <Row><Cell ss:StyleID="Section"><Data ss:Type="String">REKAP PER PETUGAS PEMERIKSA</Data></Cell></Row>""")
            sb.appendLine("""      <Row><Cell ss:StyleID="Header"><Data ss:Type="String">Nama Petugas</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Total Diperiksa</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Sudah Periksa</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Tidak Ketemu</Data></Cell><Cell ss:StyleID="Header"><Data ss:Type="String">Alasan Lain</Data></Cell></Row>""")
            inspectorGroups.forEach { (inspector, list) ->
                val sCnt = list.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.SUDAH_PERIKSA }
                val tkCnt = list.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.TIDAK_KETEMU }
                val alCnt = list.count { it.resolvedInspectionStatus == com.example.model.ToInspectionStatus.ALASAN_LAIN }
                sb.appendLine("""      <Row><Cell><Data ss:Type="String">${escapeXml(inspector)}</Data></Cell><Cell><Data ss:Type="Number">${list.size}</Data></Cell><Cell><Data ss:Type="Number">$sCnt</Data></Cell><Cell><Data ss:Type="Number">$tkCnt</Data></Cell><Cell><Data ss:Type="Number">$alCnt</Data></Cell></Row>""")
            }
        }

        sb.appendLine("""    </Table>""")
        sb.appendLine("""  </Worksheet>""")

        // Worksheet 2: Rincian Pelanggan Diperiksa
        sb.appendLine("""  <Worksheet ss:Name="Pelanggan Diperiksa">""")
        sb.appendLine("""    <Table>""")
        sb.append("      <Row>")
        INSPECTED_EXPORT_HEADERS.forEach { header ->
            sb.append("""<Cell ss:StyleID="Header"><Data ss:Type="String">${escapeXml(header)}</Data></Cell>""")
        }
        sb.appendLine("</Row>")
        inspected.forEachIndexed { idx, c ->
            sb.append("      <Row>")
            buildInspectedExportRow(idx + 1, c).forEach { cell ->
                sb.append("""<Cell><Data ss:Type="String">${escapeXml(cell)}</Data></Cell>""")
            }
            sb.appendLine("</Row>")
        }
        sb.appendLine("""    </Table>""")
        sb.appendLine("""  </Worksheet>""")
        sb.appendLine("""</Workbook>""")
        return sb.toString()
    }

    private fun buildInspectedExportRow(index: Int, c: Customer): List<String> {
        val latStr = c.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
        val lngStr = c.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
        val photoGeo = if (c.inspectionPhotoLat != null && c.inspectionPhotoLng != null) {
            String.format(Locale.US, "%.6f, %.6f", c.inspectionPhotoLat, c.inspectionPhotoLng)
        } else {
            ""
        }
        val photoStatus = when {
            c.inspectionPhotoUrl.startsWith("data:image", ignoreCase = true) -> "Tersimpan (Foto Ter-stamp)"
            else -> c.inspectionPhotoUrl
        }
        val housePhotoStatus = when {
            c.housePhotoUrl.startsWith("data:image", ignoreCase = true) -> "Tersimpan (Foto Lokasi)"
            else -> c.housePhotoUrl
        }
        return listOf(
            index.toString(),
            c.idPelanggan.ifBlank { c.id },
            c.name,
            c.address,
            c.tarif,
            c.daya,
            c.gardu,
            c.tiang,
            c.effectiveDlpdCategory,
            c.subDlpd,
            c.tanggalUploadTo,
            c.displayTerakhirDiperiksaDatabase,
            c.resolvedInspectionStatus.label,
            c.inspectionReason,
            c.inspectedBy,
            formatDateTime(c.inspectedAtMs),
            c.tanggalTerakhirDiperiksa,
            latStr,
            lngStr,
            if (c.gpsCorrected) "Ya (GPS Langsung)" else "Tidak",
            photoGeo,
            formatDateTime(c.inspectionPhotoTimestampMs),
            housePhotoStatus,
            photoStatus
        )
    }

    private fun formatDateTime(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(epochMs))
    }

    private fun escapeXml(value: String): String {
        return buildString(value.length) {
            for (ch in value) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
                }
            }
        }
    }

    internal fun escapeCsvCell(value: String, delimiter: Char = ','): String {
        val needsQuotes = value.contains(delimiter) || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    fun mapRowToCustomer(rowMap: Map<String, String>, rowNumber: Int): Customer? {
        val headers = rowMap.keys.toList()
        val colKinds = Array(headers.size) { idx -> classifyHeader(headers[idx]) }
        val row = headers.map { rowMap[it].orEmpty() }
        return mapIndexedRowToCustomer(headers, colKinds, row, rowNumber)
    }

    private fun resolveCoordinates(
        latRaw: String?,
        lngRaw: String?,
        geotagRaw: String?,
        mapsUrl: String
    ): Pair<Double, Double>? {
        val lat = GoogleSheetUrlParser.parseCoordinate(latRaw)
        val lng = GoogleSheetUrlParser.parseCoordinate(lngRaw)
        if (lat != null && lng != null) {
            GoogleSheetUrlParser.validateLatLngPair(lat, lng)?.let { return it }
        }
        GoogleSheetUrlParser.parseGeotag(geotagRaw)?.let { return it }
        GoogleSheetUrlParser.extractCoordsFromMapsUrl(mapsUrl)?.let { return it }
        return null
    }

    internal fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        var commaCount = 0
        var semicolonCount = 0
        var inQuotes = false
        for (ch in firstLine) {
            when (ch) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) commaCount++
                ';' -> if (!inQuotes) semicolonCount++
            }
        }
        return if (semicolonCount > commaCount) ';' else ','
    }

    internal fun parseRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.clear()
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.clear()
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.clear()
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    private val NO_KEYS = setOf("no", "nomor", "no.", "no urut")
    private val IDPEL_KEYS = setOf("idpelanggan", "id pelanggan", "idpel", "id pel", "customer id", "kode pelanggan")
    private val LEGACY_ID_KEYS = setOf("id", "kode")
    private val NAME_KEYS = setOf("nama", "name", "nama pelanggan", "pelanggan", "customer", "customer name")
    private val ADDRESS_KEYS = setOf("alamat", "address", "alamat lengkap", "lokasi", "jalan")
    private val TARIF_KEYS = setOf("tarif", "tariff", "golongan tarif", "gol tarif")
    private val DAYA_KEYS = setOf("daya", "power", "va", "daya va", "kapasitas")
    private val GARDU_KEYS = setOf("gardu", "kode gardu", "no gardu", "nama gardu")
    private val TIANG_KEYS = setOf("tiang", "kode tiang", "no tiang", "nomor tiang")
    private val LEGACY_IGNORED_METER_KEYS = setOf(
        "merekkwh", "merek kwh", "merk kwh", "merek meter", "merk meter",
        "nomorkwh", "nomor kwh", "no kwh", "no meter", "nomor meter", "id meter"
    )
    private val INTERNAL_IGNORED_KEYS = setOf("updated at ms")
    private val KATEGORI_DLPD_KEYS = setOf("kategori dlpd", "dlpd", "kat dlpd", "jenis dlpd")
    private val SUB_DLPD_KEYS = setOf("sub dlpd", "subdlpd", "sub kategori dlpd")
    private val TANGGAL_PERIKSA_KEYS = setOf(
        "tanggal terakhir diperiksa",
        "tgl terakhir diperiksa",
        "tanggal periksa",
        "tgl periksa",
        "terakhir diperiksa",
        "tanggal pemeriksaan"
    )
    private val TANGGAL_UPLOAD_TO_KEYS = setOf(
        "tanggal upload to",
        "tgl upload to",
        "upload to",
        "tanggal upload",
        "tgl upload"
    )
    private val TERAKHIR_DIPERIKSA_EPM_KEYS = setOf(
        "terakhir diperiksa epm",
        "tanggal terakhir diperiksa epm",
        "tgl terakhir diperiksa epm",
        "status periksa epm"
    )
    private val PHONE_KEYS = setOf("telepon", "telp", "no telp", "phone", "hp", "no hp", "nomor hp", "whatsapp", "wa", "no wa", "kontak")
    private val EMAIL_KEYS = setOf("email", "e mail", "surel")
    private val CATEGORY_KEYS = setOf("kategori", "category", "status", "segmen", "segment")
    private val LAT_KEYS = setOf("latitude", "lat", "lintang")
    private val LNG_KEYS = setOf("longitude", "lng", "lon", "long", "bujur")
    private val COORD_KEYS = setOf("geotag", "geotagging", "tag", "tag lokasi", "koordinat", "coordinates", "coordinate", "latlng", "lat lng", "titik koordinat", "gps")
    private val MAPS_KEYS = setOf("maps", "maps url", "link maps", "google maps", "url maps", "map link", "lokasi maps")
    private val PHOTO_KEYS = setOf("foto lokasi", "foto rumah", "foto", "house photo", "photo", "photo url", "gambar", "gambar lokasi", "foto pelanggan")
    private val NOTES_KEYS = setOf("keterangan tambahan", "keterangan", "catatan", "notes", "note", "info", "deskripsi", "detail")
    private val INSPECTION_STATUS_KEYS = setOf("inspection status", "status pemeriksaan", "status to")
    private val INSPECTION_REASON_KEYS = setOf("inspection reason", "alasan pemeriksaan", "alasan")
    private val INSPECTED_BY_KEYS = setOf("inspected by", "petugas pemeriksa", "pemeriksa")
    private val INSPECTED_AT_MS_KEYS = setOf("inspected at ms", "waktu periksa ms")
    private val INSPECTION_PHOTO_URL_KEYS = setOf("inspection photo url", "foto periksa", "foto hasil pemeriksaan")
    private val INSPECTION_PHOTO_TS_KEYS = setOf("inspection photo timestamp ms")
    private val INSPECTION_PHOTO_LAT_KEYS = setOf("inspection photo lat")
    private val INSPECTION_PHOTO_LNG_KEYS = setOf("inspection photo lng")
    private val GPS_CORRECTED_KEYS = setOf("gps corrected", "koreksi gps")
}
