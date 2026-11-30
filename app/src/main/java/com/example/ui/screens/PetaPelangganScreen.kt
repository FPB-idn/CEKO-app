package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.Customer
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
import com.example.ui.components.CategoryBadge
import com.example.ui.components.CustomerAvatar
import com.example.ui.components.EmptyDatabaseStateCard
import com.example.ui.components.FullScreenPhotoDialog
import com.example.ui.components.HousePhotoPreviewBox
import com.example.ui.components.UserAvatar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WhatsAppGreen
import com.example.util.LocationAndIntentHelper
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File

@Composable
fun PetaPelangganScreen(
    uiState: CustomerUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectCustomer: (Customer?) -> Unit,
    onOpenCustomerDetail: (Customer) -> Unit,
    onRefreshSync: () -> Unit,
    onRefreshLocation: () -> Unit,
    onClearMapFocus: () -> Unit,
    onGoToDatabaseSetup: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAccountDialog: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Configure osmdroid tile cache strictly inside internal cacheDir (no storage permissions)
    remember(context) {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = context.cacheDir
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles").apply { mkdirs() }
        }
        true
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(11.5)
            // Default center: Jakarta, Indonesia until customer pins or user GPS loads
            controller.setCenter(GeoPoint(-6.2088, 106.8456))
        }
    }

    var hasCenteredInitialPins by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            onRefreshLocation()
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    val mappableCustomers = remember(uiState.filteredCustomers) {
        uiState.filteredCustomers.filter { it.hasValidCoordinates }
    }

    // Update map markers whenever filtered customers, selection, or user location changes
    LaunchedEffect(mappableCustomers, uiState.selectedCustomer?.id, uiState.userLocation) {
        mapView.overlays.clear()

        uiState.userLocation?.let { (lat, lng) ->
            val userMarker = Marker(mapView).apply {
                position = GeoPoint(lat, lng)
                title = "Lokasi Anda"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createUserLocationDrawable(context)
            }
            mapView.overlays.add(userMarker)
        }

        mappableCustomers.forEach { customer ->
            val isSelected = customer.id == uiState.selectedCustomer?.id
            val dlpdCategory = customer.effectiveDlpdCategory
            val marker = Marker(mapView).apply {
                position = GeoPoint(customer.latitude!!, customer.longitude!!)
                title = customer.name
                snippet = listOfNotNull(
                    customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" },
                    customer.tarifDayaSummary.takeIf { it.isNotBlank() },
                    customer.address.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = createCustomerPinDrawable(
                    context = context,
                    category = dlpdCategory,
                    initial = customer.name.firstOrNull()?.uppercaseChar()?.toString() ?: "P",
                    isSelected = isSelected
                )
                setOnMarkerClickListener { _, _ ->
                    onSelectCustomer(customer)
                    mapView.controller.animateTo(position)
                    true
                }
            }
            mapView.overlays.add(marker)
        }

        if (!hasCenteredInitialPins && mappableCustomers.isNotEmpty()) {
            fitMapToCustomers(mapView, mappableCustomers)
            hasCenteredInitialPins = true
        }
        mapView.invalidate()
    }

    // Focus specific customer when triggered from Customer List ("Lihat di Peta")
    LaunchedEffect(uiState.focusedMapCustomerId, mappableCustomers) {
        val targetId = uiState.focusedMapCustomerId ?: return@LaunchedEffect
        val target = mappableCustomers.find { it.id == targetId }
        if (target != null && target.hasValidCoordinates) {
            mapView.controller.setZoom(16.0)
            mapView.controller.animateTo(GeoPoint(target.latitude!!, target.longitude!!))
            onClearMapFocus()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("customer_osm_map")
        )

        // Floating Top Search + Category Filter Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .align(Alignment.TopCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                "Cari TO P2TL / IDPEL di peta…",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Bersihkan pencarian")
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("map_search_input")
                    )

                    IconButton(
                        onClick = onRefreshSync,
                        enabled = uiState.config.isConnected && uiState.syncState !is SyncUiState.Loading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("map_sync_button")
                    ) {
                        if (uiState.syncState is SyncUiState.Loading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Sinkronkan Database Online & SQL",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("map_notifications_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.unreadToNotificationCount > 0) {
                                    Badge {
                                        Text(uiState.unreadToNotificationCount.coerceAtMost(99).toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = "Notifikasi data TO baru",
                                tint = if (uiState.unreadToNotificationCount > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    if (!uiState.isAdmin) {
                        IconButton(
                            onClick = onOpenAccountDialog,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("map_viewer_account_button")
                        ) {
                            UserAvatar(
                                fullName = uiState.currentUser?.fullName ?: "U",
                                profilePhotoUri = uiState.currentUser?.profilePhotoUri.orEmpty(),
                                isAdmin = false,
                                size = 32.dp
                            )
                        }
                    }
                }
            }

            if (uiState.categories.size > 1) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.categories.forEach { cat ->
                        val selected = uiState.selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = FilterChipDefaults.filterChipElevation(elevation = 3.dp),
                            modifier = Modifier.testTag("map_chip_$cat")
                        )
                    }
                }
            }
        }

        // Right-Side Floating Map Controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallFloatingActionButton(
                onClick = {
                    if (LocationAndIntentHelper.hasLocationPermission(context)) {
                        onRefreshLocation()
                        uiState.userLocation?.let { (lat, lng) ->
                            mapView.controller.setZoom(15.5)
                            mapView.controller.animateTo(GeoPoint(lat, lng))
                        }
                    } else {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("map_my_location_button")
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "Pusatkan ke lokasi saya")
            }

            if (mappableCustomers.isNotEmpty()) {
                SmallFloatingActionButton(
                    onClick = { fitMapToCustomers(mapView, mappableCustomers) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    elevation = FloatingActionButtonDefaults.elevation(4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_fit_all_button")
                ) {
                    Icon(Icons.Rounded.ZoomOutMap, contentDescription = "Lihat semua pin pelanggan")
                }
            }
        }

        // Bottom Area: Empty Onboarding OR Selected Pin Preview OR Status Pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            if (!uiState.config.isConnected && uiState.allCustomers.isEmpty()) {
                EmptyDatabaseStateCard(
                    isAdmin = uiState.isAdmin,
                    onConnectClick = onGoToDatabaseSetup,
                    onLogoutClick = onLogout
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = uiState.selectedCustomer != null,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        uiState.selectedCustomer?.let { selected ->
                            val dist = if (uiState.userLocation != null && selected.hasValidCoordinates) {
                                LocationAndIntentHelper.distanceKm(
                                    uiState.userLocation.first,
                                    uiState.userLocation.second,
                                    selected.latitude!!,
                                    selected.longitude!!
                                )
                            } else null

                            MapSelectedCustomerCard(
                                customer = selected,
                                distanceKm = dist,
                                onClose = { onSelectCustomer(null) },
                                onOpenDetail = { onOpenCustomerDetail(selected) },
                                onNavigate = { LocationAndIntentHelper.openGoogleMapsNavigation(context, selected) },
                                onWhatsApp = { LocationAndIntentHelper.openWhatsApp(context, selected.phone, selected.name) },
                                onCall = { LocationAndIntentHelper.openDialer(context, selected.phone) }
                            )
                        }
                    }

                    if (uiState.selectedCustomer == null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = if (mappableCustomers.isEmpty()) {
                                    "Belum ada titik koordinat TO P2TL di Database Online"
                                } else {
                                    "${mappableCustomers.size} dari ${uiState.allCustomers.size} TO P2TL dipetakan • Ketuk pin"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapSelectedCustomerCard(
    customer: Customer,
    distanceKm: Double?,
    onClose: () -> Unit,
    onOpenDetail: () -> Unit,
    onNavigate: () -> Unit,
    onWhatsApp: () -> Unit,
    onCall: () -> Unit
) {
    var showZoomPhoto by remember { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_preview_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                HousePhotoPreviewBox(
                    housePhotoUrl = customer.housePhotoUrl,
                    customerName = customer.name,
                    onClick = if (customer.housePhotoUrl.isNotBlank()) {
                        { showZoomPhoto = true }
                    } else null,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = customer.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        CategoryBadge(customer.effectiveDlpdCategory)
                    }
                    if (customer.idPelanggan.isNotBlank() || customer.tarifDayaSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = listOfNotNull(
                                customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" },
                                customer.tarifDayaSummary.takeIf { it.isNotBlank() }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    val subtitle = buildString {
                        if (distanceKm != null) {
                            append(LocationAndIntentHelper.formatDistance(distanceKm))
                            append(" • ")
                        }
                        if (customer.garduTiangSummary.isNotBlank()) {
                            append(customer.garduTiangSummary)
                            if (customer.address.isNotBlank()) append(" • ")
                        }
                        append(customer.address.ifBlank { "Ketuk Info untuk rincian lengkap" })
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (customer.hasValidCoordinates) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Geotag: ${customer.geotagString}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup pratinjau")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onNavigate,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("preview_navigate_button")
                ) {
                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Navigasi", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onOpenDetail,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("preview_info_button")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Info", maxLines = 1)
                }
                if (customer.phone.isNotBlank()) {
                    Button(
                        onClick = onWhatsApp,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WhatsAppGreen,
                            contentColor = androidx.compose.ui.graphics.Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preview_wa_button")
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = "WhatsApp", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalButton(
                        onClick = onCall,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preview_call_button")
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Telepon", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showZoomPhoto && customer.housePhotoUrl.isNotBlank()) {
        FullScreenPhotoDialog(
            imagePathOrUrl = customer.housePhotoUrl,
            title = "Foto Lokasi • ${customer.name}",
            onDismiss = { showZoomPhoto = false }
        )
    }
}

private fun fitMapToCustomers(mapView: MapView, customers: List<Customer>) {
    if (customers.isEmpty()) return
    if (customers.size == 1) {
        val c = customers.first()
        mapView.controller.setZoom(15.0)
        mapView.controller.animateTo(GeoPoint(c.latitude!!, c.longitude!!))
        return
    }
    var minLat = 90.0
    var maxLat = -90.0
    var minLng = 180.0
    var maxLng = -180.0
    customers.forEach { c ->
        val lat = c.latitude!!
        val lng = c.longitude!!
        if (lat < minLat) minLat = lat
        if (lat > maxLat) maxLat = lat
        if (lng < minLng) minLng = lng
        if (lng > maxLng) maxLng = lng
    }
    val latPad = ((maxLat - minLat) * 0.18).coerceAtLeast(0.01)
    val lngPad = ((maxLng - minLng) * 0.18).coerceAtLeast(0.01)
    val box = BoundingBox(
        (maxLat + latPad).coerceAtMost(85.0),
        (maxLng + lngPad).coerceAtMost(180.0),
        (minLat - latPad).coerceAtLeast(-85.0),
        (minLng - lngPad).coerceAtLeast(-180.0)
    )
    mapView.post {
        runCatching { mapView.zoomToBoundingBox(box, true, 90) }
    }
}

private fun createCustomerPinDrawable(
    context: Context,
    category: String,
    initial: String,
    isSelected: Boolean
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = ((if (isSelected) 48 else 40) * density).toInt()
    val bitmap = Bitmap.createBitmap(sizePx, (sizePx * 1.2f).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val norm = category.trim().lowercase()
    val pinColor = when {
        norm.contains("macet") || norm.contains("rusak") || norm.contains("nol") ||
            norm.contains("anomali") || norm.contains("ilegal") || norm.contains("putus") -> 0xFFDC2626.toInt()
        norm.contains("drop") || norm.contains("turun") || norm.contains("lonjak") ||
            norm.contains("periksa") || norm.contains("dlpd") || norm.contains("vip") ||
            norm.contains("prioritas") || norm.contains("segel") -> 0xFFD97706.toInt()
        norm.contains("prospek") || norm.contains("baru") || norm.contains("pasang") ||
            norm.contains("jadwal") -> 0xFF3B5BDB.toInt()
        norm.contains("nonaktif") || norm.contains("tutup") || norm.contains("bongkar") -> 0xFF64748B.toInt()
        else -> 0xFF0F766E.toInt()
    }

    val cx = sizePx / 2f
    val cy = sizePx * 0.44f
    val radius = sizePx * 0.38f

    if (isSelected) {
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pinColor
            alpha = 70
        }
        canvas.drawCircle(cx, cy, radius * 1.28f, glowPaint)
    }

    val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pinColor
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }

    val tailPath = Path().apply {
        moveTo(cx - radius * 0.65f, cy + radius * 0.4f)
        lineTo(cx, sizePx * 1.15f)
        lineTo(cx + radius * 0.65f, cy + radius * 0.4f)
        close()
    }
    canvas.drawPath(tailPath, pinPaint)
    canvas.drawCircle(cx, cy, radius, pinPaint)
    canvas.drawCircle(cx, cy, radius, strokePaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = radius * 0.95f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textBounds = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
    val textY = textBounds.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(initial, cx, textY, textPaint)

    return BitmapDrawable(context.resources, bitmap)
}

private fun createUserLocationDrawable(context: Context): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val size = (28 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    canvas.drawCircle(c, c, c * 0.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x442563EB
    })
    canvas.drawCircle(c, c, c * 0.56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    })
    canvas.drawCircle(c, c, c * 0.40f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
    })
    return BitmapDrawable(context.resources, bitmap)
}
