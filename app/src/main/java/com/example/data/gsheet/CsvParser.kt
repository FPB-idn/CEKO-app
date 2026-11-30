package com.example.data.gsheet

import com.example.model.Customer
import com.example.model.SheetDiagnostics
import java.util.Locale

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
        "MEREKKWH",
        "NOMORKWH",
        "kategori DLPD",
        "Sub DLPD",
        "Tanggal Terakhir diperiksa",
        "Keterangan tambahan"
    )

    fun parseCustomersCsv(csvText: String): Pair<List<Customer>, SheetDiagnostics> {
        val cleaned = csvText.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return emptyList<Customer>() to SheetDiagnostics()
        }

        val delimiter = detectDelimiter(cleaned)
        val rows = parseRows(cleaned, delimiter)
        if (rows.size < 2) {
            val headers = rows.firstOrNull()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return emptyList<Customer>() to SheetDiagnostics(detectedHeaders = headers)
        }

        val headers = rows.first().map { it.trim() }
        val nonBlankHeaders = headers.filter { it.isNotBlank() }
        val customers = mutableListOf<Customer>()
        val usedIds = hashSetOf<String>()

        for (rowIndex in 1 until rows.size) {
            val row = rows[rowIndex]
            if (row.all { it.isBlank() }) continue
            val rowMap = linkedMapOf<String, String>()
            for (colIndex in headers.indices) {
                val header = headers[colIndex]
                if (header.isBlank()) continue
                val value = row.getOrNull(colIndex)?.trim().orEmpty()
                rowMap[header] = value
            }
            val parsed = mapRowToCustomer(rowMap, rowIndex)
            if (parsed != null) {
                var uniqueId = parsed.id
                if (!usedIds.add(uniqueId)) {
                    uniqueId = "${parsed.id}-r$rowIndex"
                    usedIds.add(uniqueId)
                }
                customers.add(if (uniqueId == parsed.id) parsed else parsed.copy(id = uniqueId))
            }
        }

        val mappedCount = customers.count { it.hasValidCoordinates }
        return customers to SheetDiagnostics(
            detectedHeaders = nonBlankHeaders,
            totalRows = customers.size,
            mappedLocationsCount = mappedCount
        )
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
                c.merekKwh,
                c.nomorKwh,
                c.effectiveDlpdCategory,
                c.subDlpd,
                c.tanggalTerakhirDiperiksa,
                c.notes
            )
            sb.appendLine(cols.joinToString(",") { escapeCsvCell(it) })
        }
        return sb.toString()
    }

    internal fun escapeCsvCell(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    fun mapRowToCustomer(rowMap: Map<String, String>, rowNumber: Int): Customer? {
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
        var merekKwh = ""
        var nomorKwh = ""
        var kategoriDlpd = ""
        var subDlpd = ""
        var tanggalTerakhirDiperiksa = ""
        var latRaw: String? = null
        var lngRaw: String? = null
        var geotagRaw: String? = null
        var mapsUrl = ""
        var housePhotoUrl = ""
        var notes = ""
        val extraFields = linkedMapOf<String, String>()

        for ((rawKey, value) in rowMap) {
            val key = rawKey.trim().lowercase()
                .replace("_", " ")
                .replace("-", " ")
                .replace(Regex("\\s+"), " ")
            when {
                key in NO_KEYS && no.isBlank() -> no = value
                key in IDPEL_KEYS && idPelanggan.isBlank() -> idPelanggan = value
                key in LEGACY_ID_KEYS && legacyId.isBlank() -> legacyId = value
                key in NAME_KEYS && name.isBlank() -> name = value
                key in ADDRESS_KEYS && address.isBlank() -> address = value
                key in TARIF_KEYS && tarif.isBlank() -> tarif = value
                key in DAYA_KEYS && daya.isBlank() -> daya = value
                key in GARDU_KEYS && gardu.isBlank() -> gardu = value
                key in TIANG_KEYS && tiang.isBlank() -> tiang = value
                key in PHONE_KEYS && phone.isBlank() -> phone = value
                key in EMAIL_KEYS && email.isBlank() -> email = value
                key in KATEGORI_DLPD_KEYS && kategoriDlpd.isBlank() -> kategoriDlpd = value
                key in SUB_DLPD_KEYS && subDlpd.isBlank() -> subDlpd = value
                key in TANGGAL_PERIKSA_KEYS && tanggalTerakhirDiperiksa.isBlank() -> tanggalTerakhirDiperiksa = value
                key in MEREK_KWH_KEYS && merekKwh.isBlank() -> merekKwh = value
                key in NOMOR_KWH_KEYS && nomorKwh.isBlank() -> nomorKwh = value
                key in CATEGORY_KEYS && category.isBlank() -> category = value
                key in LAT_KEYS && latRaw.isNullOrBlank() -> latRaw = value
                key in LNG_KEYS && lngRaw.isNullOrBlank() -> lngRaw = value
                key in COORD_KEYS && geotagRaw.isNullOrBlank() -> geotagRaw = value
                key in MAPS_KEYS && mapsUrl.isBlank() -> mapsUrl = value
                key in PHOTO_KEYS && housePhotoUrl.isBlank() -> housePhotoUrl = value
                key in NOTES_KEYS && notes.isBlank() -> notes = value
                value.isNotBlank() -> extraFields[rawKey.trim()] = value
            }
        }

        if (name.isBlank() && idPelanggan.isBlank() && address.isBlank() && nomorKwh.isBlank()) {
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
            merekKwh = merekKwh,
            nomorKwh = nomorKwh,
            kategoriDlpd = kategoriDlpd.ifBlank { resolvedCategory },
            subDlpd = subDlpd,
            tanggalTerakhirDiperiksa = tanggalTerakhirDiperiksa,
            latitude = resolvedCoords?.first,
            longitude = resolvedCoords?.second,
            mapsUrl = mapsUrl,
            housePhotoUrl = housePhotoUrl,
            notes = notes,
            extraFields = extraFields
        )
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
    private val MEREK_KWH_KEYS = setOf("merekkwh", "merek kwh", "merk kwh", "merek meter", "merk meter")
    private val NOMOR_KWH_KEYS = setOf("nomorkwh", "nomor kwh", "no kwh", "no meter", "nomor meter", "id meter")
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
    private val PHONE_KEYS = setOf("telepon", "telp", "no telp", "phone", "hp", "no hp", "nomor hp", "whatsapp", "wa", "no wa", "kontak")
    private val EMAIL_KEYS = setOf("email", "e mail", "surel")
    private val CATEGORY_KEYS = setOf("kategori", "category", "status", "segmen", "segment")
    private val LAT_KEYS = setOf("latitude", "lat", "lintang")
    private val LNG_KEYS = setOf("longitude", "lng", "lon", "long", "bujur")
    private val COORD_KEYS = setOf("geotag", "geotagging", "tag", "tag lokasi", "koordinat", "coordinates", "coordinate", "latlng", "lat lng", "titik koordinat", "gps")
    private val MAPS_KEYS = setOf("maps", "maps url", "link maps", "google maps", "url maps", "map link", "lokasi maps")
    private val PHOTO_KEYS = setOf("foto lokasi", "foto rumah", "foto", "house photo", "photo", "photo url", "gambar", "gambar lokasi", "foto pelanggan")
    private val NOTES_KEYS = setOf("keterangan tambahan", "keterangan", "catatan", "notes", "note", "info", "deskripsi", "detail")
}
