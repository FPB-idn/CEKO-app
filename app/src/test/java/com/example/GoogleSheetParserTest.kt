package com.example

import com.example.data.gsheet.CsvParser
import com.example.data.gsheet.GoogleSheetUrlParser
import com.example.data.local.AccountDatabaseFileStore
import com.example.model.ConnectionMode
import com.example.model.UserAccount
import com.example.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSheetParserTest {

    @Test
    fun parseGoogleSheetUrl_extractsSpreadsheetIdAndGid() {
        val url = "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit?gid=12345#gid=12345"
        val result = GoogleSheetUrlParser.parseInput(url)
        assertTrue(result.isSuccess)
        val config = result.getOrThrow()
        assertEquals(ConnectionMode.PUBLIC_SHEET, config.mode)
        assertEquals("1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms", config.spreadsheetId)
        assertEquals("12345", config.gid)
    }

    @Test
    fun parseAppsScriptUrl_setsAppsScriptMode() {
        val url = "https://script.google.com/macros/s/AKfycbx1234567890abcdef/exec"
        val result = GoogleSheetUrlParser.parseInput(url)
        assertTrue(result.isSuccess)
        assertEquals(ConnectionMode.APPS_SCRIPT, result.getOrThrow().mode)
    }

    @Test
    fun parseUntrustedDomain_failsValidation() {
        val url = "https://evil.example.com/spreadsheets/d/12345678901234567890"
        val result = GoogleSheetUrlParser.parseInput(url)
        assertTrue(result.isFailure)
    }

    @Test
    fun parseCsvCustomers_handlesQuotedCommasIndonesianDecimalsAndMapsUrl() {
        val csv = """
            ID,Nama,Alamat,Telepon,Kategori,Latitude,Longitude,Maps URL,Catatan,Paket
            C-01,"Toko Maju, Jaya","Jl. Merdeka No. 10, Bandung",08123456789,VIP,"-6,9175","107,6191",,Langganan Senin,Gold
            C-02,Warung Sederhana,Jl. Asia Afrika,08987654321,Aktif,,,"https://www.google.com/maps/@-6.9218,107.6071,17z",Bayar tunai,Silver
        """.trimIndent()

        val (customers, diagnostics) = CsvParser.parseCustomersCsv(csv)
        assertEquals(2, customers.size)
        assertEquals(2, diagnostics.mappedLocationsCount)

        val first = customers[0]
        assertEquals("C-01", first.id)
        assertEquals("Toko Maju, Jaya", first.name)
        assertEquals(-6.9175, first.latitude!!, 0.0001)
        assertEquals(107.6191, first.longitude!!, 0.0001)
        assertEquals("Gold", first.extraFields["Paket"])

        val second = customers[1]
        assertNotNull(second.latitude)
        assertEquals(-6.9218, second.latitude!!, 0.0001)
        assertEquals(107.6071, second.longitude!!, 0.0001)
    }

    @Test
    fun parseGeotag_supportsDmsAndGeoUriAndHousePhotoColumn() {
        val dms = GoogleSheetUrlParser.parseGeotag("""6°12'31.7"S 106°50'44.2"E""")
        assertNotNull(dms)
        assertEquals(-6.2088, dms!!.first, 0.001)
        assertEquals(106.8456, dms.second, 0.001)

        val geo = GoogleSheetUrlParser.parseGeotag("geo:-6.2088,106.8456?q=-6.2088,106.8456")
        assertNotNull(geo)
        assertEquals(-6.2088, geo!!.first, 0.0001)

        val csv = """
            ID,Nama,Alamat,Geotag,Foto Rumah
            C-10,Rumah Pak Adi,Jl. Melati,"6°12'31.7""S 106°50'44.2""E",https://drive.google.com/file/d/abc123xyz/view
        """.trimIndent()
        val (parsed, _) = CsvParser.parseCustomersCsv(csv)
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].hasValidCoordinates)
        assertEquals("https://drive.google.com/file/d/abc123xyz/view", parsed[0].housePhotoUrl)

        val exported = CsvParser.exportCustomersToCsv(parsed)
        assertTrue(exported.contains("Latitude"))
        assertTrue(exported.contains("Longitude"))
        assertTrue(exported.contains("Foto lokasi"))
        assertTrue(exported.contains("https://drive.google.com/file/d/abc123xyz/view"))
    }

    @Test
    fun parseAndExport_plnDlpdSchema_preservesAll15Columns_andIgnoresLegacyMeterColumns() {
        val csv = """
            NO,IDPELANGGAN,Nama,Alamat,Tarif,Daya,Gardu,Tiang,Latitude,Longitude,Foto lokasi,MEREKKWH,NOMORKWH,kategori DLPD,Sub DLPD,Tanggal Terakhir diperiksa,Keterangan tambahan
            1,531234567890,Budi Santoso,"Jl. Merdeka No. 12, Bandung",R1,1300,GD-014,T-08,-6.9175,107.6191,https://drive.google.com/file/d/foto1/view,Itron,14235678901,KWH Macet,Angka Tetap 3 Bulan,2026-11-29,Perlu penggantian meter
        """.trimIndent()

        val (customers, diagnostics) = CsvParser.parseCustomersCsv(csv)
        assertEquals(1, customers.size)
        assertEquals(1, diagnostics.mappedLocationsCount)
        assertEquals(17, diagnostics.detectedHeaders.size)

        val c = customers[0]
        assertEquals("1", c.no)
        assertEquals("531234567890", c.idPelanggan)
        assertEquals("Budi Santoso", c.name)
        assertEquals("Jl. Merdeka No. 12, Bandung", c.address)
        assertEquals("R1", c.tarif)
        assertEquals("1300", c.daya)
        assertEquals("GD-014", c.gardu)
        assertEquals("T-08", c.tiang)
        assertEquals(-6.9175, c.latitude!!, 0.0001)
        assertEquals(107.6191, c.longitude!!, 0.0001)
        assertEquals("https://drive.google.com/file/d/foto1/view", c.housePhotoUrl)
        assertEquals("KWH Macet", c.kategoriDlpd)
        assertEquals("Angka Tetap 3 Bulan", c.subDlpd)
        assertEquals("2026-11-29", c.tanggalTerakhirDiperiksa)
        assertEquals("Perlu penggantian meter", c.notes)
        assertTrue(!c.extraFields.containsKey("MEREKKWH"))
        assertTrue(!c.extraFields.containsKey("NOMORKWH"))

        val exported = CsvParser.exportCustomersToCsv(customers)
        assertTrue(!exported.contains("MEREKKWH"))
        assertTrue(!exported.contains("NOMORKWH"))
        val (roundTrip, roundTripDiag) = CsvParser.parseCustomersCsv(exported)
        assertEquals(1, roundTrip.size)
        assertEquals(15, roundTripDiag.detectedHeaders.size)
        assertEquals(c.idPelanggan, roundTrip[0].idPelanggan)
        assertEquals(c.kategoriDlpd, roundTrip[0].kategoriDlpd)
        assertEquals(c.subDlpd, roundTrip[0].subDlpd)
        assertEquals(c.tanggalTerakhirDiperiksa, roundTrip[0].tanggalTerakhirDiperiksa)
    }

    @Test
    fun accountDatabaseFile_exportAndParseCsvRoundTrip_preservesAccounts() {
        val accounts = listOf(
            UserAccount(
                id = "usr-1",
                fullName = "Admin Cicurug",
                username = "admin_cicurug",
                passwordHash = "pbkdf2:10000:salt:hash",
                role = UserRole.ADMIN,
                isActive = true,
                profilePhotoUri = "",
                createdAtMs = 1700000000000L
            ),
            UserAccount(
                id = "usr-2",
                fullName = "Petugas P2TL, Tim 1",
                username = "petugas1",
                passwordHash = "pbkdf2:10000:salt2:hash2",
                role = UserRole.VIEWER,
                isActive = false,
                profilePhotoUri = "",
                createdAtMs = 1700000005000L
            )
        )

        val csv = AccountDatabaseFileStore.exportAccountsToCsv(accounts)
        val parsed = AccountDatabaseFileStore.parseAccountsFileContent(csv)

        assertEquals(2, parsed.size)
        assertEquals("admin_cicurug", parsed[0].username)
        assertEquals(UserRole.ADMIN, parsed[0].role)
        assertEquals(true, parsed[0].isActive)
        assertEquals("Petugas P2TL, Tim 1", parsed[1].fullName)
        assertEquals(UserRole.VIEWER, parsed[1].role)
        assertEquals(false, parsed[1].isActive)
    }

    @Test
    fun userAccount_isOnline_respectsActiveAndThreshold() {
        val now = 1_700_000_000_000L
        val activeOnline = UserAccount(
            id = "u1",
            fullName = "Admin ULP",
            username = "admin",
            passwordHash = "hash",
            role = UserRole.ADMIN,
            isActive = true,
            lastSeenEpochMs = now - 60_000L
        )
        val staleUser = activeOnline.copy(id = "u2", lastSeenEpochMs = now - 5 * 60_000L)
        val inactiveUser = activeOnline.copy(id = "u3", isActive = false, lastSeenEpochMs = now)
        val loggedOutUser = activeOnline.copy(id = "u4", lastSeenEpochMs = 0L)

        assertTrue(activeOnline.isOnline(now))
        assertTrue(!staleUser.isOnline(now))
        assertTrue(!inactiveUser.isOnline(now))
        assertTrue(!loggedOutUser.isOnline(now))
    }
}
