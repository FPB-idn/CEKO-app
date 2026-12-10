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
    fun `filterCustomersWithinRadiusKm keeps only valid coordinates inside 100 meters`() {
        val centerLat = -6.78300
        val centerLng = 106.78300
        val inside45m = Customer(id = "near45m", name = "Dekat 45m", latitude = -6.78340, longitude = 106.78300)
        val inside85m = Customer(id = "near85m", name = "Dekat 85m", latitude = -6.78376, longitude = 106.78300)
        val outside220m = Customer(id = "far220m", name = "Jauh 220m", latitude = -6.78500, longitude = 106.78300)
        val noCoords = Customer(id = "nocoord", name = "Tanpa Koordinat", latitude = null, longitude = null)

        val filtered = com.example.util.LocationAndIntentHelper.filterCustomersWithinRadiusKm(
            customers = listOf(inside45m, inside85m, outside220m, noCoords),
            centerLat = centerLat,
            centerLng = centerLng
        )

        assertEquals(listOf("near45m", "near85m"), filtered.map { it.id })
    }

    @Test
    fun `writeCustomersToCsv preserves EPM upload and inspection dates`() {
        val original = Customer(
            id = "epm-1",
            idPelanggan = "537499990001",
            name = "Pelanggan EPM",
            tanggalTerakhirDiperiksa = "2026-12-08",
            tanggalUploadTo = "2026-10-15",
            terakhirDiperiksaEpm = "2026-02-28"
        )
        assertEquals("2026-10-15", original.displayUploadToDate)
        assertEquals("2026-02-28", original.displayTerakhirDiperiksaDatabase)
        assertEquals("data diambil dari EPM", Customer.EPM_SOURCE_NOTE)

        val sw = StringWriter()
        BufferedWriter(sw).use { writer ->
            CsvParser.writeCustomersToCsv(listOf(original), writer)
        }
        val csvText = sw.toString()
        assertTrue(csvText.contains("tanggal_upload_to"))
        assertTrue(csvText.contains("terakhir_diperiksa_epm"))

        val (parsed, _) = CsvParser.parseCustomersCsv(csvText)
        assertEquals(1, parsed.size)
        val restored = parsed.first()
        assertEquals("2026-10-15", restored.tanggalUploadTo)
        assertEquals("2026-02-28", restored.terakhirDiperiksaEpm)
    }

    @Test
    fun `github repo sanitizer accepts owner repo and full github urls`() {
        assertEquals("", SqlDatabasePreferencesStore.sanitizeGithubRepo(""))
        assertEquals("", SqlDatabasePreferencesStore.sanitizeGithubRepo("MY_GITHUB_REPO"))
        assertEquals("p2tl-cicurug/topcer-app", SqlDatabasePreferencesStore.sanitizeGithubRepo("p2tl-cicurug/topcer-app"))
        assertEquals(
            "p2tl-cicurug/topcer-app",
            SqlDatabasePreferencesStore.sanitizeGithubRepo("https://github.com/p2tl-cicurug/topcer-app.git")
        )
        assertEquals(
            "p2tl-cicurug/topcer-app",
            SqlDatabasePreferencesStore.sanitizeGithubRepo("https://github.com/p2tl-cicurug/topcer-app/releases/latest")
        )
    }

    @Test
    fun `github release parser extracts Indonesian changelog and compares versions accurately`() {
        val sampleJson = """
            {
              "tag_name": "v2.2.20261208-b12",
              "name": "TOPCER v2.2.20261208 (Build 12.1)",
              "published_at": "2026-12-08T10:00:00Z",
              "html_url": "https://github.com/p2tl/topcer/releases/tag/v2.2.20261208-b12",
              "draft": false,
              "body": "Rilis otomatis APK Android TOPCER P2TL.\n- Aplikasi: TOPCER v2.2.20261208\n- Version: 2.2.20261208 (code 4)\n- SHA-256: `deadbeef`\n\n### Catatan Perubahan (Changelog)\n- **Auto-Update GitHub**: Notifikasi otomatis beserta changelog Indonesia.\n- **Data EPM**: Menampilkan tanggal upload TO & terakhir diperiksa.",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "size": 12345678,
                  "browser_download_url": "https://github.com/p2tl/topcer/releases/download/v2.2.20261208-b12/app-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val release = com.example.data.update.GitHubUpdateChecker.parseReleaseJson(sampleJson, "p2tl/topcer")!!
        assertEquals("2.2.20261208", release.remoteVersionName)
        assertEquals(4, release.remoteVersionCode)
        assertEquals(12, release.remoteBuildNumber)
        assertEquals(
            "https://github.com/p2tl/topcer/releases/download/v2.2.20261208-b12/app-debug.apk",
            release.apkDownloadUrl
        )
        assertTrue(release.changelogIndonesian.contains("Auto-Update GitHub"))
        assertTrue(release.changelogIndonesian.contains("Data EPM"))
        assertTrue(!release.changelogIndonesian.contains("deadbeef"))

        assertTrue(
            com.example.data.update.GitHubUpdateChecker.isRemoteReleaseNewer(
                remote = release,
                localVersionName = "2.1.20261202",
                localVersionCode = 3
            )
        )
        assertTrue(
            !com.example.data.update.GitHubUpdateChecker.isRemoteReleaseNewer(
                remote = release,
                localVersionName = "2.2.20261208",
                localVersionCode = 4
            )
        )
    }

    @Test
    fun `pending sync overlay preserves unsynced inserts edits and deletes over remote pulls`() {
        val remote = listOf(
            Customer(id = "c1", idPelanggan = "53750001", name = "Lama Satu", address = "Alamat Lama"),
            Customer(id = "c2", idPelanggan = "53750002", name = "Akan Dihapus"),
            Customer(id = "c3", idPelanggan = "53750003", name = "Tidak Berubah")
        )
        val pendingEdit = com.example.data.local.PendingCustomerMutation(
            customerId = "c1",
            type = com.example.data.local.PendingMutationType.UPSERT,
            customer = Customer(
                id = "c1",
                idPelanggan = "53750001",
                name = "Baru Diperiksa Lokal",
                inspectionStatus = "SUDAH_PERIKSA"
            ),
            createdAtMs = 1000L
        )
        val pendingDelete = com.example.data.local.PendingCustomerMutation(
            customerId = "c2",
            type = com.example.data.local.PendingMutationType.DELETE,
            customer = null,
            createdAtMs = 1100L
        )
        val pendingInsert = com.example.data.local.PendingCustomerMutation(
            customerId = "to-new-1",
            type = com.example.data.local.PendingMutationType.UPSERT,
            customer = Customer(id = "to-new-1", idPelanggan = "53759999", name = "Pelanggan Input Baru"),
            createdAtMs = 1200L
        )

        val merged = com.example.data.local.CustomerPendingSyncStore.applyPendingOverlay(
            remoteCustomers = remote,
            pending = listOf(pendingEdit, pendingDelete, pendingInsert)
        )

        assertEquals(listOf("c1", "c3", "to-new-1"), merged.map { it.id })
        assertEquals("Baru Diperiksa Lokal", merged.first { it.id == "c1" }.name)
        assertEquals("SUDAH_PERIKSA", merged.first { it.id == "c1" }.inspectionStatus)
        assertEquals("Pelanggan Input Baru", merged.first { it.id == "to-new-1" }.name)
    }

    @Test
    fun `pending sync queue deduplicates same customer across upsert and delete transitions`() {
        val insert = com.example.data.local.PendingCustomerMutation(
            customerId = "to-100",
            type = com.example.data.local.PendingMutationType.UPSERT,
            customer = Customer(id = "to-100", name = "Awal")
        )
        val update = com.example.data.local.PendingCustomerMutation(
            customerId = "to-100",
            type = com.example.data.local.PendingMutationType.UPSERT,
            customer = Customer(id = "to-100", name = "Revisi")
        )
        val delete = com.example.data.local.PendingCustomerMutation(
            customerId = "to-100",
            type = com.example.data.local.PendingMutationType.DELETE,
            customer = null
        )

        val afterInsert = com.example.data.local.CustomerPendingSyncStore.upsertMutationInList(emptyList(), insert)
        val afterUpdate = com.example.data.local.CustomerPendingSyncStore.upsertMutationInList(afterInsert, update)
        assertEquals(1, afterUpdate.size)
        assertEquals("Revisi", afterUpdate.first().customer?.name)

        val afterDelete = com.example.data.local.CustomerPendingSyncStore.upsertMutationInList(afterUpdate, delete)
        assertEquals(1, afterDelete.size)
        assertEquals(com.example.data.local.PendingMutationType.DELETE, afterDelete.first().type)

        val afterReinsert = com.example.data.local.CustomerPendingSyncStore.upsertMutationInList(afterDelete, insert)
        assertEquals(1, afterReinsert.size)
        assertEquals(com.example.data.local.PendingMutationType.UPSERT, afterReinsert.first().type)
        assertEquals("Awal", afterReinsert.first().customer?.name)
    }

    @Test
    fun `formatShortAppVersion extracts major minor version consistently for app title`() {
        assertEquals("2.1", com.example.ui.CustomerUiState.formatShortAppVersion("2.1.20261202"))
        assertEquals("2.2", com.example.ui.CustomerUiState.formatShortAppVersion("2.2.20261208"))
        assertEquals("2.3", com.example.ui.CustomerUiState.formatShortAppVersion("v2.3.20261209"))
        assertEquals("3.0", com.example.ui.CustomerUiState.formatShortAppVersion("3.0"))
    }

    @Test
    fun `schema migration detector emits zero statements when all columns exist and targets only missing ones`() {
        val allUsers = setOf("uid", "email", "full_name", "username", "password_hash", "latitude", "longitude", "location_updated_at_ms")
        val allCustomers = setOf(
            "id", "inspection_status", "inspection_reason", "inspected_by", "inspected_at_ms",
            "inspection_photo_url", "inspection_photo_timestamp_ms", "inspection_photo_lat",
            "inspection_photo_lng", "gps_corrected", "tanggal_upload_to", "terakhir_diperiksa_epm"
        )
        val allChat = setOf(
            "id", "reply_to_message_id", "reply_to_sender_name", "reply_to_sender_username",
            "reply_to_text", "mentioned_usernames", "image_url", "file_name",
            "file_mime_type", "file_size_bytes", "file_data_url"
        )

        val noneMissing = com.example.data.sql.OnlineSqlRepository.findMissingMigrationStatements(
            mapOf("users" to allUsers, "customers" to allCustomers, "chat_messages" to allChat)
        )
        assertTrue(noneMissing.isEmpty())

        val partialMissing = com.example.data.sql.OnlineSqlRepository.findMissingMigrationStatements(
            mapOf(
                "users" to allUsers,
                "customers" to (allCustomers - setOf("tanggal_upload_to", "terakhir_diperiksa_epm")),
                "chat_messages" to allChat
            )
        )
        assertEquals(2, partialMissing.size)
        assertTrue(partialMissing.any { it.contains("tanggal_upload_to") })
        assertTrue(partialMissing.any { it.contains("terakhir_diperiksa_epm") })
    }

    @Test
    fun `buildKeysetRangePartitions creates gapless covering intervals from boundaries`() {
        val partitions = com.example.data.sql.OnlineSqlRepository.buildKeysetRangePartitions(
            listOf("id_0001", "id_2501", "id_5001", "id_7501")
        )
        assertEquals(4, partitions.size)
        assertEquals(null, partitions[0].startInclusive)
        assertEquals("id_2501", partitions[0].endExclusive)
        assertEquals("id_2501", partitions[1].startInclusive)
        assertEquals("id_5001", partitions[1].endExclusive)
        assertEquals("id_5001", partitions[2].startInclusive)
        assertEquals("id_7501", partitions[2].endExclusive)
        assertEquals("id_7501", partitions[3].startInclusive)
        assertEquals(null, partitions[3].endExclusive)
    }
}
