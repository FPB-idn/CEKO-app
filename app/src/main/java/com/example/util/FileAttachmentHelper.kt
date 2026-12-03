package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

data class EncodedFileAttachment(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dataUrl: String
)

object FileAttachmentHelper {

    const val MAX_ATTACHMENT_BYTES: Long = 10L * 1024L * 1024L // 10 MB

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }

    fun inspectFileMetadata(context: Context, uri: Uri): Pair<String, Long> {
        var displayName = ""
        var reportedSize = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                }
            }
        }
        if (displayName.isBlank()) {
            displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "lampiran" } ?: "lampiran"
        }
        return displayName to reportedSize
    }

    suspend fun encodeAttachmentToDataUri(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_ATTACHMENT_BYTES
    ): Result<EncodedFileAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val (rawName, reportedSize) = inspectFileMetadata(context, uri)
            if (reportedSize > maxBytes) {
                throw IllegalArgumentException(
                    "Ukuran file '${rawName}' (${formatFileSize(reportedSize)}) melebihi batas maksimum 10 MB."
                )
            }

            val mimeType = resolver.getType(uri)?.takeIf { it.isNotBlank() }
                ?: guessMimeFromFileName(rawName)

            val buffer = ByteArrayOutputStream()
            resolver.openInputStream(uri)?.use { input ->
                val chunk = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalArgumentException(
                            "Ukuran file '${rawName}' melebihi batas maksimum 10 MB."
                        )
                    }
                    buffer.write(chunk, 0, read)
                }
            } ?: throw IllegalStateException("Tidak dapat membaca file '$rawName'.")

            val rawBytes = buffer.toByteArray()
            if (rawBytes.isEmpty()) {
                throw IllegalArgumentException("File '$rawName' kosong.")
            }

            val base64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            EncodedFileAttachment(
                fileName = sanitizeFileName(rawName),
                mimeType = mimeType,
                sizeBytes = rawBytes.size.toLong(),
                dataUrl = "data:$mimeType;base64,$base64"
            )
        }
    }

    suspend fun openAttachmentDataUrl(
        context: Context,
        fileName: String,
        mimeType: String,
        dataUrl: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base64Part = if (dataUrl.startsWith("data:", ignoreCase = true)) {
                dataUrl.substringAfter("base64,", "")
            } else {
                dataUrl
            }
            if (base64Part.isBlank()) {
                throw IllegalStateException("Data file lampiran kosong atau rusak.")
            }
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            val cacheDir = File(context.cacheDir, "chat_attachments").apply { mkdirs() }
            val safeName = sanitizeFileName(fileName.ifBlank { "lampiran_${System.currentTimeMillis()}" })
            val outFile = File(cacheDir, safeName)
            outFile.writeBytes(bytes)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val resolvedMime = mimeType.ifBlank { guessMimeFromFileName(safeName) }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(viewIntent, "Buka $safeName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Unit
        }
    }

    private fun guessMimeFromFileName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(120).ifBlank { "lampiran" }
    }
}
