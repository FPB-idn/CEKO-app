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
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

/**
 * Stores and maintains the fixed, non-removable customer database CSV file
 * (`ceko_pelanggan_database.csv`) directly in app internal storage.
 * Initialized lazily on background IO from the bundled asset `ceko_pelanggan_database.csv`.
 */
class CustomerDatabaseFileStore(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()

    val databaseFile: File = File(appContext.filesDir, CUSTOMER_DB_FILE_NAME)

    fun hasPopulatedLocalDatabase(): Boolean =
        databaseFile.exists() && databaseFile.length() > 0L && fileHasDataRows(databaseFile)

    fun ensureDatabaseFileExistsSync() {
        if (databaseFile.exists() && databaseFile.length() > 0L && fileHasDataRows(databaseFile)) {
            return
        }

        val candidateAssets = listOf(CUSTOMER_DB_FILE_NAME, ALT_CUSTOMER_DB_FILE_NAME)
        for (assetName in candidateAssets) {
            val copied = runCatching {
                val parent = databaseFile.parentFile ?: appContext.filesDir
                if (!parent.exists()) parent.mkdirs()
                val tmp = File(parent, "${databaseFile.name}.tmp")
                appContext.assets.open(assetName).use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                if (fileHasDataRows(tmp)) {
                    if (!tmp.renameTo(databaseFile)) {
                        tmp.copyTo(databaseFile, overwrite = true)
                        tmp.delete()
                    }
                    true
                } else {
                    tmp.delete()
                    false
                }
            }.getOrDefault(false)
            if (copied) return
        }

        if (databaseFile.exists() && databaseFile.length() > 0L) return
        runCatching {
            writeTextAtomic(databaseFile, "${GoogleSheetsRepository.CSV_TEMPLATE_HEADER}\n")
        }
    }

    private fun fileHasDataRows(file: File): Boolean {
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                var nonBlankCount = 0
                while (nonBlankCount < 2) {
                    val line = reader.readLine() ?: break
                    if (line.isNotBlank()) nonBlankCount++
                }
                nonBlankCount > 1
            }
        }.getOrDefault(false)
    }

    suspend fun readCustomersFromFile(): List<Customer> = mutex.withLock {
        withContext(Dispatchers.IO) {
            ensureDatabaseFileExistsSync()
            runCatching {
                databaseFile.bufferedReader(Charsets.UTF_8).use { reader ->
                    CsvParser.parseCustomersCsvStream(reader).first
                }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun saveCustomersToFile(customers: List<Customer>) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val parent = databaseFile.parentFile ?: appContext.filesDir
                if (!parent.exists()) parent.mkdirs()
                val tmp = File(parent, "${databaseFile.name}.tmp")
                BufferedWriter(OutputStreamWriter(FileOutputStream(tmp), Charsets.UTF_8), 32 * 1024).use { writer ->
                    if (customers.isEmpty()) {
                        writer.write("${GoogleSheetsRepository.CSV_TEMPLATE_HEADER}\n")
                    } else {
                        CsvParser.writeCustomersToCsv(customers, writer)
                    }
                }
                if (!tmp.renameTo(databaseFile)) {
                    tmp.copyTo(databaseFile, overwrite = true)
                    tmp.delete()
                }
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
