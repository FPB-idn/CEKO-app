package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

data class SavedImageResult(
    val internalPath: String,
    val exifGeotag: Pair<Double, Double>?
)

data class StampedImageResult(
    val dataUri: String,
    val timestampMs: Long,
    val latitude: Double?,
    val longitude: Double?
)

object ImageStorageHelper {

    private val DRIVE_FILE_REGEX = Regex("""drive\.google\.com/file/d/([a-zA-Z0-9_-]+)""")
    private val DRIVE_OPEN_REGEX = Regex("""drive\.google\.com/open\?id=([a-zA-Z0-9_-]+)""")

    fun createCameraCaptureUri(context: Context, prefix: String = "cam"): Uri {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val photoFile = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
    }

    suspend fun encodeImageToDataUri(
        context: Context,
        sourceUri: Uri,
        maxDimensionPx: Int = 640,
        quality: Int = 70
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var orientation = ExifInterface.ORIENTATION_NORMAL
            resolver.openInputStream(sourceUri)?.use { exifStream ->
                runCatching {
                    val exif = ExifInterface(exifStream)
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }

            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxSide / sampleSize > maxDimensionPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membaca gambar."))

            val oriented = applyExifOrientation(decoded, orientation)
            val scaled = scaleDownIfNeeded(oriented, maxDimensionPx)
            if (oriented !== decoded) decoded.recycle()
            if (scaled !== oriented) oriented.recycle()

            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 92), baos)
            scaled.recycle()

            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            Result.success("data:image/jpeg;base64,$encoded")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readExifLatLng(
        context: Context,
        sourceUri: Uri
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { exifStream ->
                val exif = ExifInterface(exifStream)
                val latLng = exif.latLong
                if (latLng != null && latLng.size == 2 && !(latLng[0] == 0.0 && latLng[1] == 0.0)) {
                    latLng[0] to latLng[1]
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    suspend fun encodeStampedInspectionImageToDataUri(
        context: Context,
        sourceUri: Uri,
        latitude: Double?,
        longitude: Double?,
        timestampMs: Long = System.currentTimeMillis(),
        tagTitle: String = "HASIL PERIKSA P2TL",
        maxDimensionPx: Int = 800,
        quality: Int = 74
    ): Result<StampedImageResult> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var orientation = ExifInterface.ORIENTATION_NORMAL
            var exifCoords: Pair<Double, Double>? = null

            resolver.openInputStream(sourceUri)?.use { exifStream ->
                runCatching {
                    val exif = ExifInterface(exifStream)
                    exif.latLong?.let { latLng ->
                        if (latLng.size == 2 && !(latLng[0] == 0.0 && latLng[1] == 0.0)) {
                            exifCoords = latLng[0] to latLng[1]
                        }
                    }
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }

            val resolvedLat = latitude ?: exifCoords?.first
            val resolvedLng = longitude ?: exifCoords?.second

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }

            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxSide / sampleSize > maxDimensionPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membaca foto dari kamera/galeri."))

            val oriented = applyExifOrientation(decoded, orientation)
            val scaled = scaleDownIfNeeded(oriented, maxDimensionPx)
            if (oriented !== decoded) decoded.recycle()
            if (scaled !== oriented) oriented.recycle()

            val stamped = drawGeotagTimestampWatermark(
                source = scaled,
                tagTitle = tagTitle,
                timestampMs = timestampMs,
                latitude = resolvedLat,
                longitude = resolvedLng
            )
            if (stamped !== scaled) scaled.recycle()

            val baos = ByteArrayOutputStream()
            stamped.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(35, 92), baos)
            stamped.recycle()

            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            Result.success(
                StampedImageResult(
                    dataUri = "data:image/jpeg;base64,$encoded",
                    timestampMs = timestampMs,
                    latitude = resolvedLat,
                    longitude = resolvedLng
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun drawGeotagTimestampWatermark(
        source: Bitmap,
        tagTitle: String,
        timestampMs: Long,
        latitude: Double?,
        longitude: Double?
    ): Bitmap {
        val mutable = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val canvas = android.graphics.Canvas(mutable)
        val width = mutable.width.toFloat()
        val height = mutable.height.toFloat()

        val textSize = (width * 0.028f).coerceIn(13f, 26f)
        val pad = textSize * 0.75f
        val lineGap = textSize * 1.28f

        val sdf = java.text.SimpleDateFormat("dd MMM yyyy HH:mm:ss", java.util.Locale("id", "ID"))
        val timeText = "Waktu: ${sdf.format(java.util.Date(timestampMs))}"
        val gpsText = if (latitude != null && longitude != null) {
            String.format(java.util.Locale.US, "Geotag: %.6f, %.6f", latitude, longitude)
        } else {
            "Geotag: GPS tidak tersedia"
        }
        val headerText = "$tagTitle • P2TL_CICURUG @2026"

        val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF86EFAC.toInt()
            this.textSize = textSize * 0.92f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            this.textSize = textSize
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }

        val barHeight = pad * 2f + lineGap * 2.85f
        val barTop = (height - barHeight).coerceAtLeast(0f)

        val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB8090E16.toInt()
            style = android.graphics.Paint.Style.FILL
        }
        canvas.drawRect(0f, barTop, width, height, bgPaint)

        val accentPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF16A34A.toInt()
            style = android.graphics.Paint.Style.FILL
        }
        canvas.drawRect(0f, barTop, width, barTop + 3f, accentPaint)

        var y = barTop + pad + textSize * 0.85f
        canvas.drawText(headerText, pad, y, titlePaint)
        y += lineGap
        canvas.drawText(timeText, pad, y, bodyPaint)
        y += lineGap
        canvas.drawText(gpsText, pad, y, bodyPaint)

        return mutable
    }

    suspend fun savePickedImage(
        context: Context,
        sourceUri: Uri,
        subDir: String,
        fileNamePrefix: String,
        maxDimensionPx: Int = 960
    ): Result<SavedImageResult> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var exifCoords: Pair<Double, Double>? = null
            var orientation = ExifInterface.ORIENTATION_NORMAL

            resolver.openInputStream(sourceUri)?.use { exifStream ->
                runCatching {
                    val exif = ExifInterface(exifStream)
                    exif.latLong?.let { latLng ->
                        if (latLng.size == 2 && !(latLng[0] == 0.0 && latLng[1] == 0.0)) {
                            exifCoords = latLng[0] to latLng[1]
                        }
                    }
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }

            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxSide / sampleSize > maxDimensionPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membaca file foto."))

            val oriented = applyExifOrientation(decoded, orientation)
            val scaled = scaleDownIfNeeded(oriented, maxDimensionPx)
            if (oriented !== decoded) decoded.recycle()
            if (scaled !== oriented) oriented.recycle()

            val dir = File(context.filesDir, subDir).apply { mkdirs() }
            val outFile = File(dir, "${fileNamePrefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            }
            scaled.recycle()

            Result.success(
                SavedImageResult(
                    internalPath = outFile.absolutePath,
                    exifGeotag = exifCoords
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun resolveDisplayImageModel(rawPathOrUrl: String): Any? {
        val trimmed = rawPathOrUrl.trim()
        if (trimmed.isBlank()) return null

        if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            val commaIdx = trimmed.indexOf("base64,")
            if (commaIdx >= 0) {
                val b64 = trimmed.substring(commaIdx + "base64,".length)
                return runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
            }
        }

        if (trimmed.startsWith("content://", ignoreCase = true)) {
            return runCatching { Uri.parse(trimmed) }.getOrNull()
        }

        if (trimmed.startsWith("https://", ignoreCase = true)) {
            DRIVE_FILE_REGEX.find(trimmed)?.let { match ->
                return "https://drive.google.com/uc?export=view&id=${match.groupValues[1]}"
            }
            DRIVE_OPEN_REGEX.find(trimmed)?.let { match ->
                return "https://drive.google.com/uc?export=view&id=${match.groupValues[1]}"
            }
            return trimmed
        }

        val file = File(trimmed)
        return if (file.exists()) file else null
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val maxCurrent = max(w, h)
        if (maxCurrent <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / maxCurrent.toFloat()
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
