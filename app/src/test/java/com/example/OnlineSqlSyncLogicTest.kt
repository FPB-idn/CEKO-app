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
}
