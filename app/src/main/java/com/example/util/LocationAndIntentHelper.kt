package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.model.Customer
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class PreviewCandidate(
    val url: String,
    val isAutoMap: Boolean = true,
    val label: String = "Google Maps",
    val pinNormX: Float = 0.5f,
    val pinNormY: Float = 0.5f,
    val showPinOverlay: Boolean = false
)

object LocationAndIntentHelper {

    fun hasGoogleMapsApiKey(): Boolean {
        val key = BuildConfig.GOOGLE_MAPS_API_KEY.trim().trim('"')
        return key.isNotBlank() && key != "MY_GOOGLE_MAPS_API_KEY"
    }

    private fun latLngToTilePoint(lat: Double, lng: Double, zoom: Int): Triple<Int, Int, Pair<Float, Float>> {
        val n = (1 shl zoom).toDouble()
        val xExact = (lng + 180.0) / 360.0 * n
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val yExact = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        val maxIdx = (1 shl zoom) - 1
        val x = floor(xExact).toInt().coerceIn(0, maxIdx)
        val y = floor(yExact).toInt().coerceIn(0, maxIdx)
        val normX = (xExact - x).toFloat().coerceIn(0.08f, 0.92f)
        val normY = (yExact - y).toFloat().coerceIn(0.08f, 0.92f)
        return Triple(x, y, normX to normY)
    }

    fun buildLocationPreviewCandidates(customer: Customer): List<PreviewCandidate> {
        val candidates = mutableListOf<PreviewCandidate>()
        val explicit = customer.housePhotoUrl.trim()
        if (explicit.isNotBlank()) {
            candidates.add(
                PreviewCandidate(
                    url = explicit,
                    isAutoMap = false,
                    label = "Foto Lokasi",
                    showPinOverlay = false
                )
            )
        }

        if (customer.hasValidCoordinates) {
            val lat = customer.latitude!!
            val lng = customer.longitude!!
            if (hasGoogleMapsApiKey()) {
                val key = BuildConfig.GOOGLE_MAPS_API_KEY.trim().trim('"')
                candidates.add(
                    PreviewCandidate(
                        url = String.format(
                            Locale.US,
                            "https://maps.googleapis.com/maps/api/streetview?size=800x480&location=%.6f,%.6f&fov=80&pitch=5&source=outdoor&return_error_code=true&key=%s",
                            lat,
                            lng,
                            key
                        ),
                        isAutoMap = true,
                        label = "Street View",
                        showPinOverlay = false
                    )
                )
                candidates.add(
                    PreviewCandidate(
                        url = String.format(
                            Locale.US,
                            "https://maps.googleapis.com/maps/api/staticmap?center=%.6f,%.6f&zoom=18&size=800x480&maptype=hybrid&markers=color:red%%7C%.6f,%.6f&key=%s",
                            lat,
                            lng,
                            lat,
                            lng,
                            key
                        ),
                        isAutoMap = true,
                        label = "Google Maps",
                        showPinOverlay = false
                    )
                )
            }

            // Tiered zero-key aerial & street tiles (ArcGIS zoom 17 -> zoom 16 -> ArcGIS Street -> OSM)
            val (x17, y17, norm17) = latLngToTilePoint(lat, lng, 17)
            candidates.add(
                PreviewCandidate(
                    url = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/17/$y17/$x17",
                    isAutoMap = true,
                    label = "Satelit Peta",
                    pinNormX = norm17.first,
                    pinNormY = norm17.second,
                    showPinOverlay = true
                )
            )

            val (x16, y16, norm16) = latLngToTilePoint(lat, lng, 16)
            candidates.add(
                PreviewCandidate(
                    url = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/16/$y16/$x16",
                    isAutoMap = true,
                    label = "Satelit Area",
                    pinNormX = norm16.first,
                    pinNormY = norm16.second,
                    showPinOverlay = true
                )
            )
            candidates.add(
                PreviewCandidate(
                    url = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/16/$y16/$x16",
                    isAutoMap = true,
                    label = "Peta Jalan",
                    pinNormX = norm16.first,
                    pinNormY = norm16.second,
                    showPinOverlay = true
                )
            )
            candidates.add(
                PreviewCandidate(
                    url = "https://tile.openstreetmap.org/16/$x16/$y16.png",
                    isAutoMap = true,
                    label = "Peta OSM",
                    pinNormX = norm16.first,
                    pinNormY = norm16.second,
                    showPinOverlay = true
                )
            )
        }
        return candidates
    }

    fun buildGoogleMapsPhotoPreviewUrl(customer: Customer): String? {
        return buildLocationPreviewCandidates(customer).firstOrNull()?.url
    }

    /**
     * Returns pair of (resolved photo URL/path, isAutoGoogleMapsPreview).
     */
    fun resolveEffectiveLocationPhoto(customer: Customer): Pair<String, Boolean> {
        val explicit = customer.housePhotoUrl.trim()
        if (explicit.isNotBlank()) return explicit to false
        val mapsPreview = buildGoogleMapsPhotoPreviewUrl(customer).orEmpty()
        return mapsPreview to mapsPreview.isNotBlank()
    }

    fun openGoogleMapsStreetView(context: Context, customer: Customer) {
        if (!customer.hasValidCoordinates) {
            openGoogleMapsNavigation(context, customer)
            return
        }
        val lat = customer.latitude!!
        val lng = customer.longitude!!
        val streetViewUri = Uri.parse(
            String.format(Locale.US, "google.streetview:cbll=%.6f,%.6f", lat, lng)
        )
        val mapsAppIntent = Intent(Intent.ACTION_VIEW, streetViewUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val webPanoUri = Uri.parse(
            String.format(
                Locale.US,
                "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=%.6f,%.6f",
                lat,
                lng
            )
        )
        try {
            context.startActivity(mapsAppIntent)
        } catch (_: Exception) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, webPanoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                Toast.makeText(context, "Tidak dapat membuka Google Maps Street View.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(
        context: Context,
        intervalMs: Long = 10_000L,
        minDistanceMeters: Float = 10f
    ): Flow<Pair<Double, Double>> = callbackFlow {
        if (!hasLocationPermission(context)) {
            close()
            return@callbackFlow
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(3_000L))
            .setMinUpdateDistanceMeters(minDistanceMeters)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                if (!(loc.latitude == 0.0 && loc.longitude == 0.0)) {
                    trySend(loc.latitude to loc.longitude)
                }
            }
        }

        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null && !(loc.latitude == 0.0 && loc.longitude == 0.0)) {
                trySend(loc.latitude to loc.longitude)
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())

        awaitClose {
            client.removeLocationUpdates(callback)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val tokenSource = CancellationTokenSource()

        val fresh = suspendCancellableCoroutine<Pair<Double, Double>?> { cont ->
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
                .addOnSuccessListener { location ->
                    if (cont.isActive) {
                        cont.resume(location?.let { it.latitude to it.longitude })
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
            cont.invokeOnCancellation { tokenSource.cancel() }
        }
        if (fresh != null) return fresh

        return suspendCancellableCoroutine { cont ->
            client.lastLocation
                .addOnSuccessListener { location ->
                    if (cont.isActive) {
                        cont.resume(location?.let { it.latitude to it.longitude })
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
    }

    fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    /**
     * Filters mapped customers within [maxRadiusKm] of ([centerLat], [centerLng]) using a fast
     * bounding-box rejection pass before exact Haversine distance computation.
     */
    fun filterCustomersWithinRadiusKm(
        customers: List<Customer>,
        centerLat: Double,
        centerLng: Double,
        maxRadiusKm: Double = 1.0
    ): List<Customer> {
        if (customers.isEmpty() || maxRadiusKm <= 0.0) return emptyList()
        val latDelta = maxRadiusKm / 110.5
        val cosLat = cos(Math.toRadians(centerLat)).coerceAtLeast(0.15)
        val lngDelta = maxRadiusKm / (111.32 * cosLat)
        val minLat = centerLat - latDelta
        val maxLat = centerLat + latDelta
        val minLng = centerLng - lngDelta
        val maxLng = centerLng + lngDelta

        val result = ArrayList<Customer>(minOf(customers.size, 512))
        for (c in customers) {
            val lat = c.latitude ?: continue
            val lng = c.longitude ?: continue
            if (!c.hasValidCoordinates) continue
            if (lat < minLat || lat > maxLat || lng < minLng || lng > maxLng) continue
            if (distanceKm(centerLat, centerLng, lat, lng) <= maxRadiusKm) {
                result.add(c)
            }
        }
        return result
    }

    fun formatDistance(km: Double): String {
        return if (km < 1.0) {
            "${(km * 1000).toInt()} m"
        } else {
            String.format(Locale("id", "ID"), "%.1f km", km)
        }
    }

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "Belum pernah"
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))
        return sdf.format(Date(epochMs))
    }

    fun openGoogleMapsNavigation(context: Context, customer: Customer) {
        val geoUri = when {
            customer.hasValidCoordinates -> {
                val label = Uri.encode(customer.name)
                Uri.parse("geo:${customer.latitude},${customer.longitude}?q=${customer.latitude},${customer.longitude}($label)")
            }
            customer.mapsUrl.startsWith("https://", ignoreCase = true) -> Uri.parse(customer.mapsUrl)
            customer.address.isNotBlank() -> Uri.parse("geo:0,0?q=${Uri.encode(customer.address)}")
            else -> {
                Toast.makeText(context, "Alamat dan koordinat pelanggan belum tersedia.", Toast.LENGTH_SHORT).show()
                return
            }
        }

        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackUri = when {
            customer.hasValidCoordinates ->
                Uri.parse("https://www.google.com/maps/search/?api=1&query=${customer.latitude},${customer.longitude}")
            customer.mapsUrl.startsWith("https://", ignoreCase = true) ->
                Uri.parse(customer.mapsUrl)
            else ->
                Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(customer.address)}")
        }

        try {
            context.startActivity(mapIntent)
        } catch (_: Exception) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, fallbackUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                Toast.makeText(context, "Tidak dapat membuka aplikasi peta.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openWhatsApp(context: Context, phone: String, customerName: String) {
        val digits = phone.filter { it.isDigit() }
        if (digits.isBlank()) {
            Toast.makeText(context, "Nomor WhatsApp tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        val normalized = when {
            digits.startsWith("0") -> "62" + digits.drop(1)
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
        val text = Uri.encode("Halo $customerName, ")
        val uri = Uri.parse("https://wa.me/$normalized?text=$text")
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka WhatsApp.", Toast.LENGTH_SHORT).show()
        }
    }

    fun openDialer(context: Context, phone: String) {
        val cleaned = phone.trim()
        if (cleaned.isBlank()) {
            Toast.makeText(context, "Nomor telepon tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = Uri.parse("tel:${Uri.encode(cleaned)}")
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka dialer.", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label disalin ke clipboard", Toast.LENGTH_SHORT).show()
    }

    fun openUrlInBrowser(context: Context, url: String) {
        val clean = url.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(context, "Link database HTTPS belum tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka tautan database.", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareCsvFile(context: Context, fileUri: Uri, fileName: String) {
        shareReportFile(
            context = context,
            fileUri = fileUri,
            fileName = fileName,
            mimeType = "text/csv"
        )
    }

    fun shareReportFile(
        context: Context,
        fileUri: Uri,
        fileName: String,
        mimeType: String
    ) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, fileUri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka atau membagikan file.", Toast.LENGTH_SHORT).show()
        }
    }
}
