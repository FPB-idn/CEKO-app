package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.gsheet.CsvParser
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.model.Customer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stores and maintains the fixed, non-removable customer database CSV file
 * (`ceko_pelanggan_database.csv`) directly in app internal storage.
 * Initialized automatically from the bundled asset `ceko_pelanggan_database.csv`.
 */
class CustomerDatabaseFileStore(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()

    val databaseFile: File = File(appContext.filesDir, CUSTOMER_DB_FILE_NAME)

    init {
        ensureDatabaseFileExistsSync()
    }

    fun ensureDatabaseFileExistsSync() {
        val existingHasRows = databaseFile.exists() &&
            databaseFile.length() > 0L &&
            hasDataRows(runCatching { databaseFile.readText(Charsets.UTF_8) }.getOrDefault(""))
        if (existingHasRows) return

        val candidateAssets = listOf(CUSTOMER_DB_FILE_NAME, ALT_CUSTOMER_DB_FILE_NAME)
        val bundledWithRows = candidateAssets.firstNotNullOfOrNull { assetName ->
            runCatching {
                appContext.assets.open(assetName)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                    .takeIf { hasDataRows(it) }
            }.getOrNull()
        }
        if (bundledWithRows != null) {
            runCatching { writeTextAtomic(databaseFile, bundledWithRows) }
            return
        }

        if (databaseFile.exists() && databaseFile.length() > 0L) return
        runCatching {
            val bundledContent = appContext.assets.open(CUSTOMER_DB_FILE_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
                .ifBlank { "${GoogleSheetsRepository.CSV_TEMPLATE_HEADER}\n" }
            writeTextAtomic(databaseFile, bundledContent)
        }.onFailure {
            runCatching {
                writeTextAtomic(databaseFile, "${GoogleSheetsRepository.CSV_TEMPLATE_HEADER}\n")
            }
        }
    }

    private fun hasDataRows(csvContent: String): Boolean {
        return csvContent.lineSequence().count { it.isNotBlank() } > 1
    }

    suspend fun readCustomersFromFile(): List<Customer> = mutex.withLock {
        withContext(Dispatchers.IO) {
            ensureDatabaseFileExistsSync()
            runCatching {
                val raw = databaseFile.readText(Charsets.UTF_8)
                CsvParser.parseCustomersCsv(raw).first
            }.getOrDefault(emptyList())
        }
    }

    suspend fun saveCustomersToFile(customers: List<Customer>) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val csv = if (customers.isEmpty()) {
                    "${GoogleSheetsRepository.CSV_TEMPLATE_HEADER}\n"
                } else {
                    CsvParser.exportCustomersToCsv(customers)
                }
                writeTextAtomic(databaseFile, csv)
            }
        }
    }

    fun getShareableUri(context: Context): Uri {
        ensureDatabaseFileExistsSync()
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            databaseFile
        )
    }

    private fun writeTextAtomic(target: File, content: String) {
        val parent = target.parentFile ?: appContext.filesDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val CUSTOMER_DB_FILE_NAME = "ceko_pelanggan_database.csv"
        const val ALT_CUSTOMER_DB_FILE_NAME = "topcer_pelanggan_database.csv"
    }
}
