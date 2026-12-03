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

    @Test
    fun accountDatabaseFile_parsesBundledUsersCsvSchemaWithGps() {
        val rawCsv = """
            uid,full_name,username,password_hash,role,is_active,photo_url,created_at_ms,last_seen_ms,latitude,longitude,location_updated_at_ms
            adm-01,Fajar Pratama,admin_fpb,hash123,ADMIN,1,,1700000000000,1700000005000,-6.7891,106.7822,1700000005000
            usr-02,Petugas Lapangan,tim_cicurug,hash456,VIEWER,0,,1700000001000,0,,,
        """.trimIndent()

        val parsed = AccountDatabaseFileStore.parseAccountsFileContent(rawCsv)
        assertEquals(2, parsed.size)
        assertEquals("adm-01", parsed[0].id)
        assertEquals(UserRole.ADMIN, parsed[0].role)
        assertTrue(parsed[0].isActive)
        assertTrue(parsed[0].hasValidLocation)
        assertEquals(-6.7891, parsed[0].latitude!!, 0.0001)
        assertEquals("tim_cicurug", parsed[1].username)
        assertTrue(!parsed[1].isActive)
        assertTrue(!parsed[1].hasValidLocation)
    }

    @Test
    fun inspectedReportExport_generatesCsvAndExcelXmlForInspectedOnly() {
        val customers = listOf(
            com.example.model.Customer(
                id = "c1",
                no = "1",
                idPelanggan = "537510001122",
                name = "Budi & Rekan <TO>",
                address = "Jl. Siliwangi Cicurug",
                tarif = "R1",
                daya = "1300",
                kategoriDlpd = "KWH Macet",
                latitude = -6.7851,
                longitude = 106.7812,
                inspectionStatus = "SUDAH_PERIKSA",
                inspectionReason = "Segel utuh & meter normal",
                inspectedBy = "Tim 1",
                inspectedAtMs = 1_760_000_000_000L,
                gpsCorrected = true
            ),
            com.example.model.Customer(
                id = "c2",
                no = "2",
                idPelanggan = "537510009999",
                name = "Belum Diperiksa",
                address = "Cicurug",
                inspectionStatus = ""
            )
        )

        val csv = CsvParser.exportInspectedCustomersToCsv(customers)
        assertTrue(csv.contains("537510001122"))
        assertTrue(!csv.contains("537510009999"))
        assertTrue(csv.contains("SUDAH_PERIKSA") || csv.contains("Sudah Periksa"))

        val xml = CsvParser.exportInspectedCustomersToExcelXml(customers)
        assertTrue(xml.contains("<Workbook"))
        assertTrue(xml.contains("Budi &amp; Rekan &lt;TO&gt;"))
        assertTrue(!xml.contains("537510009999"))
    }

    @Test
    fun locationPreviewCandidates_providesFallbacksWhenNoCustomPhoto() {
        val c = com.example.model.Customer(
            id = "c1",
            name = "Test",
            address = "Cicurug",
            latitude = -6.785,
            longitude = 106.781
        )
        val candidates = com.example.util.LocationAndIntentHelper.buildLocationPreviewCandidates(c)
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.any { it.url.contains("arcgisonline.com") || it.url.contains("openstreetmap.org") })
        assertTrue(candidates.any { it.showPinOverlay })
    }

    @Test
    fun canEditInspection_enforcesAdminOnlyLockWhenCompleted() {
        val pendingCustomer = com.example.model.Customer(
            id = "to-1",
            name = "Belum Periksa",
            inspectionStatus = ""
        )
        val completedCustomer = pendingCustomer.copy(
            id = "to-2",
            name = "Sudah Periksa",
            inspectionStatus = "SUDAH_PERIKSA"
        )
        val viewer = UserAccount(
            id = "u-view",
            fullName = "Petugas Lapangan",
            username = "petugas",
            passwordHash = "h",
            role = UserRole.VIEWER,
            isActive = true
        )
        val admin = UserAccount(
            id = "u-adm",
            fullName = "Admin P2TL",
            username = "admin",
            passwordHash = "h",
            role = UserRole.ADMIN,
            isActive = true
        )

        assertTrue(com.example.ui.CustomerViewModel.canEditInspection(pendingCustomer, viewer))
        assertTrue(com.example.ui.CustomerViewModel.canEditInspection(pendingCustomer, admin))
        assertTrue(!com.example.ui.CustomerViewModel.canEditInspection(completedCustomer, viewer))
        assertTrue(com.example.ui.CustomerViewModel.canEditInspection(completedCustomer, admin))
    }

    @Test
    fun chatFileAttachment_andSizeFormatting_behaveCorrectly() {
        val emptyMsg = com.example.model.ChatMessage(
            id = "m1",
            senderId = "u1",
            senderName = "Tim",
            senderUsername = "tim",
            senderRole = UserRole.VIEWER,
            message = "Halo",
            timestampMs = 1L
        )
        val fileMsg = emptyMsg.copy(
            id = "m2",
            fileName = "BA_Pemeriksaan.pdf",
            fileMimeType = "application/pdf",
            fileSizeBytes = 2_621_440L,
            fileDataUrl = "data:application/pdf;base64,JVBERi0xLjQK"
        )
        assertTrue(!emptyMsg.hasFileAttachment)
        assertTrue(fileMsg.hasFileAttachment)
        assertEquals(10L * 1024L * 1024L, com.example.util.FileAttachmentHelper.MAX_ATTACHMENT_BYTES)
        assertEquals("2.50 MB", com.example.util.FileAttachmentHelper.formatFileSize(2_621_440L))
        assertEquals("512 KB", com.example.util.FileAttachmentHelper.formatFileSize(512L * 1024L))
    }
}
