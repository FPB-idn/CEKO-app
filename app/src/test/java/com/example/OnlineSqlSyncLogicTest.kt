package com.example

import com.example.data.gsheet.CsvParser
import com.example.data.local.SqlDatabasePreferencesStore
import com.example.model.Customer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedWriter
import java.io.StringWriter

class OnlineSqlSyncLogicTest {

    @Test
    fun `writeCustomersToCsv preserves all inspection photo and gps correction fields`() {
        val original = Customer(
            id = "537412345678",
            no = "1",
            idPelanggan = "537412345678",
            name = "Budi Santoso",
            address = "Jl. Siliwangi Cicurug",
            tarif = "R1",
            daya = "900",
            gardu = "CCG01",
            tiang = "T12",
            phone = "08123456789",
            email = "budi@example.com",
            category = "P2TL",
            kategoriDlpd = "P2TL",
            subDlpd = "KWH MACET",
            tanggalTerakhirDiperiksa = "2026-12-02",
            latitude = -6.783456,
            longitude = 106.783123,
            mapsUrl = "https://www.google.com/maps/search/?api=1&query=-6.783456,106.783123",
            housePhotoUrl = "data:image/jpeg;base64,AAAA",
            notes = "Sudah entri EPM",
            inspectionStatus = "SUDAH_PERIKSA",
            inspectionReason = "KWH normal",
            inspectedBy = "Petugas A",
            inspectedAtMs = 1764720000000L,
            inspectionPhotoUrl = "data:image/jpeg;base64,BBBB",
            inspectionPhotoTimestampMs = 1764720001234L,
            inspectionPhotoLat = -6.783400,
            inspectionPhotoLng = 106.783100,
            gpsCorrected = true
        )

        val sw = StringWriter()
        BufferedWriter(sw).use { writer ->
            CsvParser.writeCustomersToCsv(listOf(original), writer)
        }

        val (parsed, _) = CsvParser.parseCustomersCsv(sw.toString())
        assertEquals(1, parsed.size)
        val restored = parsed.first()
        assertEquals(original.id, restored.id)
        assertEquals(original.idPelanggan, restored.idPelanggan)
        assertEquals(original.phone, restored.phone)
        assertEquals(original.email, restored.email)
        assertEquals(original.mapsUrl, restored.mapsUrl)
        assertEquals(original.inspectionStatus, restored.inspectionStatus)
        assertEquals(original.inspectionReason, restored.inspectionReason)
        assertEquals(original.inspectedBy, restored.inspectedBy)
        assertEquals(original.inspectedAtMs, restored.inspectedAtMs)
        assertEquals(original.inspectionPhotoUrl, restored.inspectionPhotoUrl)
        assertEquals(original.inspectionPhotoTimestampMs, restored.inspectionPhotoTimestampMs)
        assertEquals(original.inspectionPhotoLat!!, restored.inspectionPhotoLat!!, 0.0001)
        assertEquals(original.inspectionPhotoLng!!, restored.inspectionPhotoLng!!, 0.0001)
        assertTrue(restored.gpsCorrected)
    }

    @Test
    fun `sql store sanitization rejects placeholders and blank quotes`() {
        assertEquals("", SqlDatabasePreferencesStore.sanitizeUrl(""))
        assertEquals("", SqlDatabasePreferencesStore.sanitizeUrl("null"))
        assertEquals("", SqlDatabasePreferencesStore.sanitizeUrl("\"MY_ONLINE_SQL_URL\""))
        assertEquals(
            "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
            SqlDatabasePreferencesStore.sanitizeUrl(" \"libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io\" ")
        )
        assertEquals("", SqlDatabasePreferencesStore.sanitizeToken(""))
        assertEquals("", SqlDatabasePreferencesStore.sanitizeToken("null"))
        assertEquals("", SqlDatabasePreferencesStore.sanitizeToken("MY_ONLINE_SQL_AUTH_TOKEN"))
        assertEquals("abc.jwt.token", SqlDatabasePreferencesStore.sanitizeToken(" \"abc.jwt.token\" "))
    }

    @Test
    fun `exportInspectedCustomers includes total database count, inspected count, and all inspection criteria`() {
        val customers = listOf(
            Customer(
                id = "c1",
                idPelanggan = "53750001",
                name = "Andi Wijaya",
                kategoriDlpd = "KWH MACET",
                inspectionStatus = "SUDAH_PERIKSA",
                inspectedBy = "Petugas A",
                inspectedAtMs = 1_765_000_000_000L,
                gpsCorrected = true
            ),
            Customer(
                id = "c2",
                idPelanggan = "53750002",
                name = "Budi Hartono",
                kategoriDlpd = "DROP",
                inspectionStatus = "TIDAK_KETEMU",
                inspectedBy = "Petugas B",
                inspectedAtMs = 1_765_000_010_000L
            ),
            Customer(
                id = "c3",
                idPelanggan = "53750003",
                name = "Cici Kurnia",
                kategoriDlpd = "KWH MACET",
                inspectionStatus = "ALASAN_LAIN",
                inspectionReason = "Rumah dikunci",
                inspectedBy = "Petugas A",
                inspectedAtMs = 1_765_000_020_000L
            ),
            Customer(
                id = "c4",
                idPelanggan = "53750004",
                name = "Dedi Belum Periksa",
                kategoriDlpd = "NOL",
                inspectionStatus = ""
            ),
            Customer(
                id = "c5",
                idPelanggan = "53750005",
                name = "Eko Belum Periksa",
                kategoriDlpd = "NOL",
                inspectionStatus = ""
            )
        )

        val csv = CsvParser.exportInspectedCustomersToCsv(customers)
        assertTrue(csv.contains("Total TO di Database,5"))
        assertTrue(csv.contains("Total Sudah Diperiksa,3"))
        assertTrue(csv.contains("Belum Diperiksa,2"))
        assertTrue(csv.contains("Kriteria: Sudah Periksa,1"))
        assertTrue(csv.contains("Kriteria: Tidak Ketemu,1"))
        assertTrue(csv.contains("Kriteria: Alasan Lain,1"))
        assertTrue(csv.contains("Koreksi Tagging GPS,1"))
        assertTrue(csv.contains("53750001"))
        assertTrue(!csv.contains("53750004"))
        assertTrue(!csv.contains("53750005"))

        val xml = CsvParser.exportInspectedCustomersToExcelXml(customers)
        assertTrue(xml.contains("""Total Seluruh Data TO (Database)</Data></Cell><Cell><Data ss:Type="Number">5</Data>"""))
        assertTrue(xml.contains("""Total Sudah Diperiksa</Data></Cell><Cell><Data ss:Type="Number">3</Data>"""))
        assertTrue(xml.contains("""Belum Diperiksa</Data></Cell><Cell><Data ss:Type="Number">2</Data>"""))
        assertTrue(xml.contains("""Kriteria: Sudah Periksa</Data></Cell><Cell><Data ss:Type="Number">1</Data>"""))
        assertTrue(xml.contains("""Kriteria: Tidak Ketemu</Data></Cell><Cell><Data ss:Type="Number">1</Data>"""))
        assertTrue(xml.contains("""Kriteria: Alasan Lain</Data></Cell><Cell><Data ss:Type="Number">1</Data>"""))
        assertTrue(xml.contains("REKAP PER KATEGORI DLPD"))
        assertTrue(xml.contains("REKAP PER PETUGAS PEMERIKSA"))
        assertTrue(!xml.contains("53750004"))
    }

    @Test
    fun `filterCustomersWithinRadiusKm keeps only valid coordinates inside 5 km`() {
        val centerLat = -6.7830
        val centerLng = 106.7830
        val inside1Km = Customer(id = "near1", name = "Dekat 1km", latitude = -6.7900, longitude = 106.7830)
        val inside4Km = Customer(id = "near4", name = "Dekat 4km", latitude = -6.8180, longitude = 106.7830)
        val outside8Km = Customer(id = "far8", name = "Jauh 8km", latitude = -6.8550, longitude = 106.7830)
        val noCoords = Customer(id = "nocoord", name = "Tanpa Koordinat", latitude = null, longitude = null)

        val filtered = com.example.util.LocationAndIntentHelper.filterCustomersWithinRadiusKm(
            customers = listOf(inside1Km, inside4Km, outside8Km, noCoords),
            centerLat = centerLat,
            centerLng = centerLng,
            maxRadiusKm = 5.0
        )

        assertEquals(listOf("near1", "near4"), filtered.map { it.id })
    }
}
