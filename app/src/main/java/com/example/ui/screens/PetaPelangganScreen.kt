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
import android.util.LruCache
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Streetview
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.ui.components.InspectionStatusBadge
import com.example.ui.components.UserAvatar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.WhatsAppGreen
import com.example.util.LocationAndIntentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.min

private const val MAX_RENDERED_MAP_ITEMS = 180

private sealed interface MapRenderNode {
    data class Single(val customer: Customer) : MapRenderNode
    data class Cluster(
        val lat: Double,
        val lng: Double,
        val count: Int
    ) : MapRenderNode
}

@Composable
fun PetaPelangganScreen(
    uiState: CustomerUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectStatusFilter: (String) -> Unit,
    onSelectCustomer: (Customer?) -> Unit,
    onOpenCustomerDetail: (Customer) -> Unit,
    onMarkCustomerStatus: (Customer) -> Unit,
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
    var currentBoundingBox by remember { mutableStateOf<BoundingBox?>(null) }
    var currentZoom by remember { mutableDoubleStateOf(11.5) }
    var renderedPinCount by remember { mutableIntStateOf(0) }
    val drawableCache = remember { LruCache<String, BitmapDrawable>(180) }
    val userMarkerDrawable = remember(context) { createUserLocationDrawable(context) }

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
        val updateViewportRunnable = Runnable {
            runCatching {
                val bb = mapView.boundingBox
                if (bb.latitudeSpan > 0.00001 && bb.longitudeSpan > 0.00001) {
                    currentBoundingBox = bb
                }
                currentZoom = mapView.zoomLevelDouble
            }
        }
        val mapListener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                mapView.removeCallbacks(updateViewportRunnable)
                mapView.postDelayed(updateViewportRunnable, 130L)
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                mapView.removeCallbacks(updateViewportRunnable)
                mapView.postDelayed(updateViewportRunnable, 130L)
                return false
            }
        }
        mapView.addMapListener(mapListener)
        mapView.post { updateViewportRunnable.run() }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mapView.removeCallbacks(updateViewportRunnable)
            mapView.removeMapListener(mapListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    val mappableCustomers = remember(uiState.filteredCustomers) {
        uiState.filteredCustomers.filter { it.hasValidCoordinates }
    }

    // Center map once when customer pins first load
    LaunchedEffect(mappableCustomers.isNotEmpty()) {
        if (!hasCenteredInitialPins && mappableCustomers.isNotEmpty()) {
            fitMapToCustomers(mapView, mappableCustomers)
            hasCenteredInitialPins = true
        }
    }

    // Viewport bounding-box filtering + spatial grid clustering on Dispatchers.Default for 100k scalability
    LaunchedEffect(
        mappableCustomers,
        currentBoundingBox,
        currentZoom,
        uiState.selectedCustomer?.id,
        uiState.userLocation
    ) {
        val selectedId = uiState.selectedCustomer?.id
        val renderNodes = withContext(Dispatchers.Default) {
            buildClusteredMapNodes(
                customers = mappableCustomers,
                viewport = currentBoundingBox,
                selectedCustomerId = selectedId
            )
        }
        renderedPinCount = renderNodes.size

        mapView.overlays.clear()

        uiState.userLocation?.let { (lat, lng) ->
            val userMarker = Marker(mapView).apply {
                position = GeoPoint(lat, lng)
                title = "Lokasi Anda"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = userMarkerDrawable
            }
            mapView.overlays.add(userMarker)
        }

        renderNodes.forEach { node ->
            when (node) {
                is MapRenderNode.Single -> {
                    val customer = node.customer
                    val isSelected = customer.id == selectedId
                    val isCompleted = customer.isToCompleted
                    val dlpdCategory = customer.effectiveDlpdCategory
                    val initial = customer.name.firstOrNull()?.uppercaseChar()?.toString() ?: "P"
                    val cacheKey = "pin_${dlpdCategory.lowercase()}_${initial}_${isSelected}_$isCompleted"
                    val pinIcon = drawableCache.get(cacheKey) ?: createCustomerPinDrawable(
                        context = context,
                        category = dlpdCategory,
                        initial = initial,
                        isSelected = isSelected,
                        isCompleted = isCompleted
                    ).also { drawableCache.put(cacheKey, it) }

                    val marker = Marker(mapView).apply {
                        position = GeoPoint(customer.latitude!!, customer.longitude!!)
                        title = if (isCompleted) "✓ ${customer.name}" else customer.name
                        snippet = listOfNotNull(
                            if (isCompleted) "Status: ${customer.resolvedInspectionStatus.label}" else null,
                            customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" },
                            customer.tarifDayaSummary.takeIf { it.isNotBlank() },
                            customer.address.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = pinIcon
                        setOnMarkerClickListener { _, _ ->
                            onSelectCustomer(customer)
                            mapView.controller.animateTo(position)
                            true
                        }
                    }
                    mapView.overlays.add(marker)
                }

                is MapRenderNode.Cluster -> {
                    val label = formatClusterCount(node.count)
                    val cacheKey = "cluster_$label"
                    val clusterIcon = drawableCache.get(cacheKey) ?: createClusterPinDrawable(
                        context = context,
                        label = label
                    ).also { drawableCache.put(cacheKey, it) }

                    val marker = Marker(mapView).apply {
                        position = GeoPoint(node.lat, node.lng)
                        title = "${node.count} pelanggan TO"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = clusterIcon
                        setOnMarkerClickListener { _, _ ->
                            onSelectCustomer(null)
                            val targetZoom = min(currentZoom + 2.5, 17.5)
                            mapView.controller.setZoom(targetZoom)
                            mapView.controller.animateTo(position)
                            true
                        }
                    }
                    mapView.overlays.add(marker)
                }
            }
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

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Belum", "Selesai").forEach { statusOption ->
                    val selected = uiState.statusFilter == statusOption
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectStatusFilter(statusOption) },
                        label = {
                            Text(
                                when (statusOption) {
                                    "Belum" -> "Belum (${uiState.pendingCount})"
                                    "Selesai" -> "Selesai (${uiState.completedCount})"
                                    else -> "Semua"
                                }
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        elevation = FilterChipDefaults.filterChipElevation(elevation = 3.dp),
                        modifier = Modifier.testTag("map_status_chip_$statusOption")
                    )
                }
                if (uiState.categories.size > 1) {
                    uiState.categories.filterNot { it == "Semua" }.forEach { cat ->
                        val selected = uiState.selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(if (selected) "Semua" else cat) },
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
                                onMarkStatus = { onMarkCustomerStatus(selected) },
                                onStreetView = { LocationAndIntentHelper.openGoogleMapsStreetView(context, selected) },
                                onNavigate = { LocationAndIntentHelper.openGoogleMapsNavigation(context, selected) },
                                onWhatsApp = { LocationAndIntentHelper.openWhatsApp(context, selected.phone, selected.name) },
                                onCall = { LocationAndIntentHelper.openDialer(context, selected.phone) }
                            )
                        }
                    }

                    if (uiState.selectedCustomer == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (uiState.isLoadingLargeDataset && uiState.datasetLoadProgress.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                                    shadowElevation = 4.dp
                                ) {
                                    Text(
                                        text = uiState.datasetLoadProgress,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                                shadowElevation = 4.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = if (mappableCustomers.isEmpty()) {
                                        "Belum ada titik koordinat TO P2TL"
                                    } else {
                                        "${mappableCustomers.size} terpetakan • ${uiState.completedCount} TO selesai • $renderedPinCount titik"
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
}

@Composable
private fun MapSelectedCustomerCard(
    customer: Customer,
    distanceKm: Double?,
    onClose: () -> Unit,
    onOpenDetail: () -> Unit,
    onMarkStatus: () -> Unit,
    onStreetView: () -> Unit,
    onNavigate: () -> Unit,
    onWhatsApp: () -> Unit,
    onCall: () -> Unit
) {
    var showZoomPhoto by remember { mutableStateOf(false) }
    val (effectivePhotoUrl, _) = remember(customer.housePhotoUrl, customer.latitude, customer.longitude) {
        LocationAndIntentHelper.resolveEffectiveLocationPhoto(customer)
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_preview_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                HousePhotoPreviewBox(
                    housePhotoUrl = customer.housePhotoUrl,
                    customerName = customer.name,
                    customer = customer,
                    onClick = if (effectivePhotoUrl.isNotBlank()) {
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
                    if (customer.isToCompleted) {
                        Spacer(modifier = Modifier.height(4.dp))
                        InspectionStatusBadge(status = customer.resolvedInspectionStatus)
                        if (customer.inspectionReason.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Alasan: ${customer.inspectionReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup pratinjau")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onMarkStatus,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (customer.isToCompleted) {
                            androidx.compose.ui.graphics.Color(0xFF16A34A).copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (customer.isToCompleted) {
                            androidx.compose.ui.graphics.Color(0xFF15803D)
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("preview_mark_to_button")
                ) {
                    Icon(
                        imageVector = if (customer.isToCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (customer.isToCompleted) "Ubah Status" else "Tandai TO",
                        maxLines = 1
                    )
                }
                Button(
                    onClick = onNavigate,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("preview_navigate_button")
                ) {
                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Navigasi", maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenDetail,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("preview_info_button")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Info Detail", maxLines = 1)
                }
                FilledTonalIconButton(
                    onClick = onStreetView,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("preview_streetview_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Streetview,
                        contentDescription = "Buka Google Maps Street View"
                    )
                }
                if (customer.phone.isNotBlank()) {
                    FilledTonalIconButton(
                        onClick = onWhatsApp,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = WhatsAppGreen.copy(alpha = 0.14f),
                            contentColor = WhatsAppGreen
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preview_wa_button")
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = "WhatsApp")
                    }
                    FilledTonalIconButton(
                        onClick = onCall,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preview_call_button")
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Telepon")
                    }
                }
            }
        }
    }

    if (showZoomPhoto && effectivePhotoUrl.isNotBlank()) {
        FullScreenPhotoDialog(
            imagePathOrUrl = effectivePhotoUrl,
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
    // Sample evenly if huge dataset so bounding calculation stays instant
    val step = (customers.size / 4_000).coerceAtLeast(1)
    var i = 0
    while (i < customers.size) {
        val c = customers[i]
        val lat = c.latitude!!
        val lng = c.longitude!!
        if (lat < minLat) minLat = lat
        if (lat > maxLat) maxLat = lat
        if (lng < minLng) minLng = lng
        if (lng > maxLng) maxLng = lng
        i += step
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

private fun buildClusteredMapNodes(
    customers: List<Customer>,
    viewport: BoundingBox?,
    selectedCustomerId: String?
): List<MapRenderNode> {
    if (customers.isEmpty()) return emptyList()

    val inView: List<Customer>
    val minLat: Double
    val maxLat: Double
    val minLng: Double
    val maxLng: Double

    if (viewport != null && viewport.latitudeSpan > 0.0001 && viewport.longitudeSpan > 0.0001) {
        val padLat = viewport.latitudeSpan * 0.25
        val padLng = viewport.longitudeSpan * 0.25
        minLat = (viewport.latSouth - padLat).coerceAtLeast(-85.0)
        maxLat = (viewport.latNorth + padLat).coerceAtMost(85.0)
        minLng = (viewport.lonWest - padLng).coerceAtLeast(-180.0)
        maxLng = (viewport.lonEast + padLng).coerceAtMost(180.0)

        val list = ArrayList<Customer>(min(customers.size, 512))
        for (c in customers) {
            val lat = c.latitude!!
            val lng = c.longitude!!
            if (c.id == selectedCustomerId || (lat in minLat..maxLat && lng in minLng..maxLng)) {
                list.add(c)
            }
        }
        inView = list
    } else {
        inView = customers
        var sMinLat = 90.0
        var sMaxLat = -90.0
        var sMinLng = 180.0
        var sMaxLng = -180.0
        for (c in customers) {
            val lat = c.latitude!!
            val lng = c.longitude!!
            if (lat < sMinLat) sMinLat = lat
            if (lat > sMaxLat) sMaxLat = lat
            if (lng < sMinLng) sMinLng = lng
            if (lng > sMaxLng) sMaxLng = lng
        }
        minLat = sMinLat
        maxLat = sMaxLat
        minLng = sMinLng
        maxLng = sMaxLng
    }

    if (inView.size <= MAX_RENDERED_MAP_ITEMS) {
        return inView.map { MapRenderNode.Single(it) }
    }

    val latSpan = (maxLat - minLat).coerceAtLeast(0.0005)
    val lngSpan = (maxLng - minLng).coerceAtLeast(0.0005)
    val gridCols = 11
    val gridRows = 11

    class CellAccumulator {
        var count = 0
        var sumLat = 0.0
        var sumLng = 0.0
        var firstCustomer: Customer? = null
    }

    val cells = HashMap<Int, CellAccumulator>(128)
    var selectedCustomer: Customer? = null

    for (c in inView) {
        if (c.id == selectedCustomerId) {
            selectedCustomer = c
            continue
        }
        val lat = c.latitude!!
        val lng = c.longitude!!
        val r = (((lat - minLat) / latSpan) * gridRows).toInt().coerceIn(0, gridRows - 1)
        val col = (((lng - minLng) / lngSpan) * gridCols).toInt().coerceIn(0, gridCols - 1)
        val key = r * gridCols + col
        val acc = cells.getOrPut(key) { CellAccumulator() }
        if (acc.count == 0) acc.firstCustomer = c
        acc.count++
        acc.sumLat += lat
        acc.sumLng += lng
    }

    val result = ArrayList<MapRenderNode>(cells.size + 1)
    for (acc in cells.values) {
        if (acc.count == 1 && acc.firstCustomer != null) {
            result.add(MapRenderNode.Single(acc.firstCustomer!!))
        } else {
            result.add(
                MapRenderNode.Cluster(
                    lat = acc.sumLat / acc.count,
                    lng = acc.sumLng / acc.count,
                    count = acc.count
                )
            )
        }
    }
    if (selectedCustomer != null) {
        result.add(MapRenderNode.Single(selectedCustomer))
    }
    return result
}

private fun formatClusterCount(count: Int): String = when {
    count >= 1000 -> String.format("%.1fK", count / 1000.0).replace(".0K", "K")
    else -> count.toString()
}

private fun createClusterPinDrawable(
    context: Context,
    label: String
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (44 * density).toInt()
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = sizePx / 2f

    canvas.drawCircle(c, c, c * 0.94f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x330F766E
    })
    canvas.drawCircle(c, c, c * 0.78f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0F766E.toInt()
    })
    canvas.drawCircle(c, c, c * 0.78f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    })
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = (if (label.length >= 4) 11f else 13f) * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textY = c - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, c, textY, textPaint)
    return BitmapDrawable(context.resources, bitmap)
}

private fun createCustomerPinDrawable(
    context: Context,
    category: String,
    initial: String,
    isSelected: Boolean,
    isCompleted: Boolean
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = ((if (isSelected) 48 else 40) * density).toInt()
    val bitmap = Bitmap.createBitmap(sizePx, (sizePx * 1.2f).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val norm = category.trim().lowercase()
    val pinColor = if (isCompleted) {
        0xFF16A34A.toInt()
    } else {
        when {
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
    canvas.drawText(if (isCompleted) "✓" else initial, cx, textY, textPaint)

    if (isCompleted) {
        val badgeRadius = radius * 0.36f
        val bx = cx + radius * 0.72f
        val by = cy - radius * 0.72f
        canvas.drawCircle(bx, by, badgeRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        })
        canvas.drawCircle(bx, by, badgeRadius * 0.78f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF15803D.toInt()
            style = Paint.Style.FILL
        })
    }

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
