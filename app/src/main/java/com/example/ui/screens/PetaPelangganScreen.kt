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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Streetview
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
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
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.min

private const val MAX_RENDERED_MAP_ITEMS = 180
private const val DEFAULT_MAP_RADIUS_KM = 0.1
private const val INITIAL_USER_AUTO_ZOOM = 17.5

private data class MapFilteredPins(
    val allMappable: List<Customer> = emptyList(),
    val visibleOnMap: List<Customer> = emptyList(),
    val isRadiusFiltered: Boolean = false
)

private enum class MapLayerStyle(val label: String) {
    GOOGLE_STREETS("Google Maps"),
    GOOGLE_HYBRID("Google Satelit"),
    OSM("Peta OSM")
}

private val GoogleStreetsTileSource: OnlineTileSourceBase = object : OnlineTileSourceBase(
    "GoogleStreets",
    0,
    20,
    256,
    ".png",
    arrayOf("https://mt0.google.com/vt/", "https://mt1.google.com/vt/", "https://mt2.google.com/vt/", "https://mt3.google.com/vt/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val mirror = (x + y) and 3
        return "https://mt$mirror.google.com/vt/lyrs=m&hl=id&x=$x&y=$y&z=$z"
    }
}

private val GoogleHybridTileSource: OnlineTileSourceBase = object : OnlineTileSourceBase(
    "GoogleHybrid",
    0,
    20,
    256,
    ".png",
    arrayOf("https://mt0.google.com/vt/", "https://mt1.google.com/vt/", "https://mt2.google.com/vt/", "https://mt3.google.com/vt/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val mirror = (x + y) and 3
        return "https://mt$mirror.google.com/vt/lyrs=y&hl=id&x=$x&y=$y&z=$z"
    }
}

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
    onLiveLocationUpdate: (Double, Double) -> Unit = { _, _ -> },
    onClearMapFocus: () -> Unit,
    onGoToDatabaseSetup: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAccountDialog: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Configure osmdroid tile cache strictly inside internal cacheDir with low-end friendly bounds
    remember(context) {
        Configuration.getInstance().apply {
            userAgentValue = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 TOPCER/2.1"
            osmdroidBasePath = context.cacheDir
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles").apply { mkdirs() }
            tileFileSystemCacheMaxBytes = 48L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 32L * 1024L * 1024L
            tileDownloadThreads = 3
            tileFileSystemThreads = 2
        }
        true
    }

    var selectedMapLayer by remember { mutableStateOf(MapLayerStyle.GOOGLE_STREETS) }
    var layerMenuExpanded by remember { mutableStateOf(false) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(GoogleStreetsTileSource)
            setMultiTouchControls(true)
            setFlingEnabled(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(12.5)
            // Default center: Cicurug until customer pins or user GPS loads
            controller.setCenter(GeoPoint(-6.783, 106.783))
        }
    }

    LaunchedEffect(selectedMapLayer) {
        val nextSource = when (selectedMapLayer) {
            MapLayerStyle.GOOGLE_STREETS -> GoogleStreetsTileSource
            MapLayerStyle.GOOGLE_HYBRID -> GoogleHybridTileSource
            MapLayerStyle.OSM -> TileSourceFactory.MAPNIK
        }
        mapView.setTileSource(nextSource)
        mapView.invalidate()
    }

    var showAllCustomersOnMap by remember { mutableStateOf(false) }
    var hasAutoZoomedToUser by remember { mutableStateOf(false) }
    var hasCenteredInitialPins by remember { mutableStateOf(false) }
    var hasPromptedLocationPermission by remember { mutableStateOf(false) }
    var currentBoundingBox by remember { mutableStateOf<BoundingBox?>(null) }
    var currentZoom by remember { mutableDoubleStateOf(12.5) }
    var renderedPinCount by remember { mutableIntStateOf(0) }
    val drawableCache = remember { LruCache<String, BitmapDrawable>(140) }
    val userMarkerDrawable = remember(context) { createUserLocationDrawable(context) }

    var dlpdDropdownExpanded by remember { mutableStateOf(false) }
    var statusDropdownExpanded by remember { mutableStateOf(false) }
    var selectedOnlineUser by remember { mutableStateOf<UserAccount?>(null) }
    var showOnlineUsersDialog by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(LocationAndIntentHelper.hasLocationPermission(context))
    }

    LaunchedEffect(uiState.selectedCustomer?.id) {
        if (uiState.selectedCustomer != null) {
            selectedOnlineUser = null
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            onRefreshLocation()
        }
    }

    // Prompt once on initial map entry if GPS permission isn't granted yet so 5 km radius & auto-zoom work immediately
    LaunchedEffect(Unit) {
        if (!hasLocationPermission && !hasPromptedLocationPermission) {
            hasPromptedLocationPermission = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Fetch current fix + stream continuous live GPS coordinates
    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            onRefreshLocation()
            LocationAndIntentHelper.observeLocationUpdates(context).collect { (lat, lng) ->
                onLiveLocationUpdate(lat, lng)
            }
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
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    hasLocationPermission = LocationAndIntentHelper.hasLocationPermission(context)
                }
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

    // Offload mappable + <= 5 km radius spatial filtering to Dispatchers.Default so UI thread stays fluid on low-end devices.
    val mapFilteredPins by produceState(
        initialValue = MapFilteredPins(),
        uiState.filteredCustomers,
        uiState.userLocation,
        showAllCustomersOnMap,
        uiState.searchQuery,
        uiState.selectedCustomer?.id
    ) {
        val customers = uiState.filteredCustomers
        val userLoc = uiState.userLocation
        val showAll = showAllCustomersOnMap
        val hasSearch = uiState.searchQuery.isNotBlank()
        val selectedId = uiState.selectedCustomer?.id

        value = withContext(Dispatchers.Default) {
            val allMappable = customers.filter { it.hasValidCoordinates }
            if (showAll || hasSearch) {
                MapFilteredPins(
                    allMappable = allMappable,
                    visibleOnMap = allMappable,
                    isRadiusFiltered = false
                )
            } else if (userLoc != null) {
                val nearby = LocationAndIntentHelper.filterCustomersWithinRadiusKm(
                    customers = allMappable,
                    centerLat = userLoc.first,
                    centerLng = userLoc.second,
                    maxRadiusKm = DEFAULT_MAP_RADIUS_KM
                )
                val visible = if (selectedId != null && nearby.none { it.id == selectedId }) {
                    val focused = allMappable.find { it.id == selectedId }
                    if (focused != null) nearby + focused else nearby
                } else {
                    nearby
                }
                MapFilteredPins(
                    allMappable = allMappable,
                    visibleOnMap = visible,
                    isRadiusFiltered = true
                )
            } else {
                val visible = if (selectedId != null) {
                    listOfNotNull(allMappable.find { it.id == selectedId })
                } else {
                    emptyList()
                }
                MapFilteredPins(
                    allMappable = allMappable,
                    visibleOnMap = visible,
                    isRadiusFiltered = true
                )
            }
        }
    }
    val allMappableCustomers = mapFilteredPins.allMappable
    val displayedMappableCustomers = mapFilteredPins.visibleOnMap

    // Auto-zoom directly to the user's GPS position as soon as GPS location becomes available
    LaunchedEffect(uiState.userLocation, showAllCustomersOnMap, uiState.focusedMapCustomerId) {
        val userLoc = uiState.userLocation ?: return@LaunchedEffect
        if (!hasAutoZoomedToUser && !showAllCustomersOnMap && uiState.focusedMapCustomerId == null) {
            mapView.controller.setZoom(INITIAL_USER_AUTO_ZOOM)
            mapView.controller.animateTo(GeoPoint(userLoc.first, userLoc.second))
            hasAutoZoomedToUser = true
            hasCenteredInitialPins = true
        }
    }

    // Center all pins only when user explicitly chooses "Lihat Semua TO" and initial auto-zoom hasn't happened
    LaunchedEffect(showAllCustomersOnMap, allMappableCustomers.isNotEmpty()) {
        if (showAllCustomersOnMap && !hasCenteredInitialPins && allMappableCustomers.isNotEmpty()) {
            fitMapToCustomers(mapView, allMappableCustomers)
            hasCenteredInitialPins = true
        }
    }

    // Viewport bounding-box filtering + spatial grid clustering on Dispatchers.Default for 100k scalability.
    // Separated from frequent GPS / online-user presence updates so pins are never re-clustered on GPS ticks.
    var renderNodes by remember { mutableStateOf<List<MapRenderNode>>(emptyList()) }
    LaunchedEffect(
        displayedMappableCustomers,
        currentBoundingBox,
        currentZoom,
        uiState.selectedCustomer?.id
    ) {
        val selectedId = uiState.selectedCustomer?.id
        val computed = withContext(Dispatchers.Default) {
            buildClusteredMapNodes(
                customers = displayedMappableCustomers,
                viewport = currentBoundingBox,
                selectedCustomerId = selectedId
            )
        }
        renderNodes = computed
        renderedPinCount = computed.size
    }

    LaunchedEffect(
        renderNodes,
        uiState.selectedCustomer?.id,
        uiState.userLocation,
        uiState.onlineUsers,
        uiState.currentUser?.id,
        selectedOnlineUser?.id
    ) {
        val selectedId = uiState.selectedCustomer?.id
        mapView.overlays.clear()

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
                            selectedOnlineUser = null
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
                            selectedOnlineUser = null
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

        // Real-time online team users (rendered above customer pins with distinct avatar capsule markers)
        val selfId = uiState.currentUser?.id
        uiState.onlineUsers
            .filter { it.id != selfId && it.hasValidLocation }
            .forEach { onlineUser ->
                val isSelectedUser = selectedOnlineUser?.id == onlineUser.id
                val isAdminUser = onlineUser.role == UserRole.ADMIN
                val cacheKey = "team_${onlineUser.id}_${onlineUser.username}_${isAdminUser}_$isSelectedUser"
                val teamPinIcon = drawableCache.get(cacheKey) ?: createOnlineUserPinDrawable(
                    context = context,
                    fullName = onlineUser.fullName,
                    username = onlineUser.username,
                    isAdmin = isAdminUser,
                    isSelected = isSelectedUser
                ).also { drawableCache.put(cacheKey, it) }

                val teamMarker = Marker(mapView).apply {
                    position = GeoPoint(onlineUser.latitude!!, onlineUser.longitude!!)
                    title = "${onlineUser.fullName} (@${onlineUser.username})"
                    snippet = "${onlineUser.role.shortLabel} • Tim Online Real-time"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = teamPinIcon
                    setOnMarkerClickListener { _, _ ->
                        onSelectCustomer(null)
                        selectedOnlineUser = onlineUser
                        mapView.controller.animateTo(position)
                        true
                    }
                }
                mapView.overlays.add(teamMarker)
            }

        uiState.userLocation?.let { (lat, lng) ->
            val userMarker = Marker(mapView).apply {
                position = GeoPoint(lat, lng)
                title = "Lokasi Anda" + (uiState.currentUser?.username?.let { " (@$it)" } ?: "")
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = userMarkerDrawable
            }
            mapView.overlays.add(userMarker)
        }

        mapView.invalidate()
    }

    // Focus specific customer when triggered from Customer List ("Lihat di Peta")
    LaunchedEffect(uiState.focusedMapCustomerId, allMappableCustomers) {
        val targetId = uiState.focusedMapCustomerId ?: return@LaunchedEffect
        val target = allMappableCustomers.find { it.id == targetId }
        if (target != null && target.hasValidCoordinates) {
            val userLoc = uiState.userLocation
            val outsideRadius = userLoc == null || LocationAndIntentHelper.distanceKm(
                userLoc.first,
                userLoc.second,
                target.latitude!!,
                target.longitude!!
            ) > DEFAULT_MAP_RADIUS_KM
            if (outsideRadius && !showAllCustomersOnMap) {
                showAllCustomersOnMap = true
            }
            hasAutoZoomedToUser = true
            hasCenteredInitialPins = true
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    val statusLabel = when (uiState.statusFilter) {
                        "Belum" -> "Belum (${uiState.pendingCount})"
                        "Selesai" -> "Selesai (${uiState.completedCount})"
                        else -> "Status: Semua"
                    }
                    Surface(
                        onClick = { statusDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = if (uiState.statusFilter != "Semua") {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                        },
                        shadowElevation = 3.dp,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.statusFilter != "Semua") MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("map_status_dropdown_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (uiState.statusFilter != "Semua") {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = "Pilih status TO",
                                tint = if (uiState.statusFilter != "Semua") {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = statusDropdownExpanded,
                        onDismissRequest = { statusDropdownExpanded = false }
                    ) {
                        listOf("Semua", "Belum", "Selesai").forEach { statusOption ->
                            val isSelected = uiState.statusFilter == statusOption
                            val optLabel = when (statusOption) {
                                "Belum" -> "Belum Diperiksa (${uiState.pendingCount})"
                                "Selesai" -> "Sudah Diperiksa (${uiState.completedCount})"
                                else -> "Semua Status TO"
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = optLabel,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSelectStatusFilter(statusOption)
                                    statusDropdownExpanded = false
                                },
                                modifier = Modifier.testTag("map_status_chip_$statusOption")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    val isDlpdFiltered = uiState.selectedCategory != "Semua"
                    Surface(
                        onClick = { dlpdDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDlpdFiltered) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                        },
                        shadowElevation = 3.dp,
                        border = BorderStroke(
                            1.dp,
                            if (isDlpdFiltered) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("map_dlpd_dropdown_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = null,
                                    tint = if (isDlpdFiltered) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isDlpdFiltered) uiState.selectedCategory else "DLPD: Semua",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDlpdFiltered) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = "Pilih kategori DLPD",
                                tint = if (isDlpdFiltered) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = dlpdDropdownExpanded,
                        onDismissRequest = { dlpdDropdownExpanded = false },
                        modifier = Modifier.heightIn(max = 320.dp)
                    ) {
                        uiState.categories.forEach { cat ->
                            val isSelected = uiState.selectedCategory == cat
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (cat == "Semua") "Semua Kategori DLPD" else cat,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSelectCategory(cat)
                                    dlpdDropdownExpanded = false
                                },
                                modifier = Modifier.testTag("map_dlpd_item_$cat")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isNearbyActive = !showAllCustomersOnMap
                Surface(
                    onClick = {
                        showAllCustomersOnMap = false
                        val loc = uiState.userLocation
                        if (loc != null) {
                            hasAutoZoomedToUser = true
                            mapView.controller.setZoom(INITIAL_USER_AUTO_ZOOM)
                            mapView.controller.animateTo(GeoPoint(loc.first, loc.second))
                        } else if (LocationAndIntentHelper.hasLocationPermission(context)) {
                            hasLocationPermission = true
                            onRefreshLocation()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isNearbyActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                    },
                    shadowElevation = 3.dp,
                    border = BorderStroke(
                        1.dp,
                        if (isNearbyActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("map_mode_nearby_100m")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = if (isNearbyActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isNearbyActive && uiState.userLocation != null) {
                                "Terdekat ≤ 100 m (${displayedMappableCustomers.size})"
                            } else {
                                "Terdekat ≤ 100 m"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isNearbyActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = {
                        showAllCustomersOnMap = true
                        if (allMappableCustomers.isNotEmpty()) {
                            fitMapToCustomers(mapView, allMappableCustomers)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (showAllCustomersOnMap) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                    },
                    shadowElevation = 3.dp,
                    border = BorderStroke(
                        1.dp,
                        if (showAllCustomersOnMap) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("map_mode_all_to")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomOutMap,
                            contentDescription = null,
                            tint = if (showAllCustomersOnMap) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (allMappableCustomers.isNotEmpty()) {
                                "Lihat Semua TO (${allMappableCustomers.size})"
                            } else {
                                "Lihat Semua TO"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (showAllCustomersOnMap) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Right-Side Floating Google Maps-Style Controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box {
                SmallFloatingActionButton(
                    onClick = { layerMenuExpanded = true },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    elevation = FloatingActionButtonDefaults.elevation(4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_layer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = "Ganti tampilan peta (${selectedMapLayer.label})"
                    )
                }

                DropdownMenu(
                    expanded = layerMenuExpanded,
                    onDismissRequest = { layerMenuExpanded = false }
                ) {
                    MapLayerStyle.entries.forEach { style ->
                        val isSelected = selectedMapLayer == style
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = style.label,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                selectedMapLayer = style
                                layerMenuExpanded = false
                            },
                            modifier = Modifier.testTag("map_layer_option_${style.name}")
                        )
                    }
                }
            }

            SmallFloatingActionButton(
                onClick = { showOnlineUsersDialog = true },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = androidx.compose.ui.graphics.Color(0xFF4338CA),
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("map_online_users_button")
            ) {
                BadgedBox(
                    badge = {
                        if (uiState.onlineUsersCount > 0) {
                            Badge(
                                containerColor = androidx.compose.ui.graphics.Color(0xFF16A34A),
                                contentColor = androidx.compose.ui.graphics.Color.White
                            ) {
                                Text(uiState.onlineUsersCount.coerceAtMost(99).toString())
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = "Lihat User Tim Online di Peta"
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { mapView.controller.zoomIn() },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("map_zoom_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Perbesar peta",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.width(26.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    IconButton(
                        onClick = { mapView.controller.zoomOut() },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("map_zoom_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Perkecil peta",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            SmallFloatingActionButton(
                onClick = {
                    if (LocationAndIntentHelper.hasLocationPermission(context)) {
                        hasLocationPermission = true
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

            if (displayedMappableCustomers.isNotEmpty()) {
                SmallFloatingActionButton(
                    onClick = { fitMapToCustomers(mapView, displayedMappableCustomers) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    elevation = FloatingActionButtonDefaults.elevation(4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_fit_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomOutMap,
                        contentDescription = if (showAllCustomersOnMap) {
                            "Lihat semua pin pelanggan"
                        } else {
                            "Paskan pin TO dalam radius 100 m"
                        }
                    )
                }
            }
        }

        // Bottom Area: Empty Onboarding OR Selected Pin Preview OR Online Team Card OR Status Pill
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
                                isAdmin = uiState.isAdmin,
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

                    AnimatedVisibility(
                        visible = uiState.selectedCustomer == null && selectedOnlineUser != null,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        selectedOnlineUser?.let { teamUser ->
                            val dist = if (uiState.userLocation != null && teamUser.hasValidLocation) {
                                LocationAndIntentHelper.distanceKm(
                                    uiState.userLocation.first,
                                    uiState.userLocation.second,
                                    teamUser.latitude!!,
                                    teamUser.longitude!!
                                )
                            } else null
                            MapSelectedOnlineUserCard(
                                user = teamUser,
                                distanceKm = dist,
                                onClose = { selectedOnlineUser = null },
                                onFocus = {
                                    if (teamUser.hasValidLocation) {
                                        mapView.controller.setZoom(16.0)
                                        mapView.controller.animateTo(
                                            GeoPoint(teamUser.latitude!!, teamUser.longitude!!)
                                        )
                                    }
                                }
                            )
                        }
                    }

                    if (uiState.selectedCustomer == null && selectedOnlineUser == null) {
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
                                val onlineGpsCount = uiState.onlineUsers.count { it.hasValidLocation }
                                val statusSummary = when {
                                    allMappableCustomers.isEmpty() ->
                                        "Belum ada titik koordinat TO P2TL • ${uiState.onlineUsersCount} tim online"
                                    !showAllCustomersOnMap && uiState.searchQuery.isBlank() && uiState.userLocation == null ->
                                        "Menunggu GPS untuk TO radius 100 m • Pilih Lihat Semua TO jika perlu"
                                    !showAllCustomersOnMap && uiState.searchQuery.isBlank() ->
                                        "Radius 100 m: ${displayedMappableCustomers.size} dari ${allMappableCustomers.size} TO • ${uiState.completedCount} selesai • $onlineGpsCount tim GPS"
                                    else ->
                                        "Semua TO: ${displayedMappableCustomers.size} terpetakan • ${uiState.completedCount} TO selesai • $onlineGpsCount tim GPS"
                                }
                                Text(
                                    text = statusSummary,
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

    if (showOnlineUsersDialog) {
        OnlineUsersMapDialog(
            onlineUsers = uiState.onlineUsers,
            currentUserId = uiState.currentUser?.id,
            myLocation = uiState.userLocation,
            onDismiss = { showOnlineUsersDialog = false },
            onSelectUserOnMap = { user ->
                showOnlineUsersDialog = false
                onSelectCustomer(null)
                if (user.id == uiState.currentUser?.id) {
                    uiState.userLocation?.let { (lat, lng) ->
                        mapView.controller.setZoom(16.0)
                        mapView.controller.animateTo(GeoPoint(lat, lng))
                    }
                } else if (user.hasValidLocation) {
                    selectedOnlineUser = user
                    mapView.controller.setZoom(16.0)
                    mapView.controller.animateTo(GeoPoint(user.latitude!!, user.longitude!!))
                }
            }
        )
    }
}

@Composable
private fun MapSelectedCustomerCard(
    customer: Customer,
    distanceKm: Double?,
    isAdmin: Boolean,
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
    val canEditInspection = !customer.isToCompleted || isAdmin
    val headerTitle = if (customer.idPelanggan.isNotBlank()) {
        "${customer.idPelanggan} - ${customer.name}"
    } else {
        customer.name
    }
    val dlpdSummary = buildString {
        append("DLPD: ${customer.effectiveDlpdCategory}")
        if (customer.subDlpd.isNotBlank()) {
            append(" - ${customer.subDlpd}")
        }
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
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = dlpdSummary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (customer.tarifDayaSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = customer.tarifDayaSummary,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("map_preview_epm_metadata")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = "Upload TO: ${customer.displayUploadToDate} • Periksa: ${customer.displayTerakhirDiperiksaDatabase}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = Customer.EPM_SOURCE_NOTE,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (customer.isToCompleted) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = androidx.compose.ui.graphics.Color(0xFF16A34A).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xFF16A34A).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "PASTIKAN SUDAH DIPERIKSA & SUDAH ENTRI EPM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = androidx.compose.ui.graphics.Color(0xFF15803D),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canEditInspection) {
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
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preview_locked_to_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Terkunci (Admin)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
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

@Composable
private fun MapSelectedOnlineUserCard(
    user: UserAccount,
    distanceKm: Double?,
    onClose: () -> Unit,
    onFocus: () -> Unit
) {
    val isAdminRole = user.role == UserRole.ADMIN
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, androidx.compose.ui.graphics.Color(0xFF4338CA).copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_online_user_preview_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                UserAvatar(
                    fullName = user.fullName,
                    profilePhotoUri = user.profilePhotoUri,
                    isAdmin = isAdminRole,
                    size = 46.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = user.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = androidx.compose.ui.graphics.Color(0xFF16A34A).copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Tim Online",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = androidx.compose.ui.graphics.Color(0xFF15803D),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "@${user.username} • ${user.role.shortLabel}" +
                            (distanceKm?.let { " • ${LocationAndIntentHelper.formatDistance(it)}" } ?: ""),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = androidx.compose.ui.graphics.Color(0xFF4338CA)
                    )
                    if (user.hasValidLocation) {
                        val updatedLabel = if (user.locationUpdatedAtMs > 0L) {
                            LocationAndIntentHelper.formatTimestamp(user.locationUpdatedAtMs)
                        } else "Real-time"
                        Text(
                            text = "GPS: %.5f, %.5f • %s".format(
                                java.util.Locale.US,
                                user.latitude,
                                user.longitude,
                                updatedLabel
                            ),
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
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup pratinjau user")
                }
            }

            if (user.hasValidLocation) {
                FilledTonalButton(
                    onClick = onFocus,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.LocationSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pusatkan Peta ke Lokasi ${user.fullName}")
                }
            }
        }
    }
}

@Composable
private fun OnlineUsersMapDialog(
    onlineUsers: List<UserAccount>,
    currentUserId: String?,
    myLocation: Pair<Double, Double>?,
    onDismiss: () -> Unit,
    onSelectUserOnMap: (UserAccount) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Group,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color(0xFF4338CA)
                )
                Text("Tim Online Real-time (${onlineUsers.size})")
            }
        },
        text = {
            if (onlineUsers.isEmpty()) {
                Text(
                    text = "Belum ada user tim lain yang terdeteksi online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(onlineUsers, key = { it.id }) { user ->
                        val isSelf = user.id == currentUserId
                        val hasGps = if (isSelf) myLocation != null || user.hasValidLocation else user.hasValidLocation
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (hasGps) Modifier.clickable { onSelectUserOnMap(user) } else Modifier)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                UserAvatar(
                                    fullName = user.fullName,
                                    profilePhotoUri = user.profilePhotoUri,
                                    isAdmin = user.role == UserRole.ADMIN,
                                    size = 38.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.fullName + if (isSelf) " (Anda)" else "",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "@${user.username} • ${user.role.shortLabel}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (hasGps) "GPS Real-time Aktif • Ketuk untuk lihat" else "GPS belum tersedia",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasGps) {
                                            androidx.compose.ui.graphics.Color(0xFF15803D)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                if (hasGps) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocationSearching,
                                        contentDescription = "Fokus di peta",
                                        tint = androidx.compose.ui.graphics.Color(0xFF4338CA),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

/**
 * Distinct team member marker icon on OSM Map (indigo/purple rounded diamond/badge + "@username" pill)
 * so live team positions are unmistakably separate from circular/teardrop TO customer pins.
 */
private fun createOnlineUserPinDrawable(
    context: Context,
    fullName: String,
    username: String,
    isAdmin: Boolean,
    isSelected: Boolean
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val badgeSize = (if (isSelected) 38 else 32) * density
    val labelText = "@${username.ifBlank { fullName }.take(12)}"

    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 10f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val labelTextWidth = labelPaint.measureText(labelText)
    val pillW = (labelTextWidth + 14f * density).coerceAtLeast(badgeSize + 10f * density)
    val pillH = 18f * density
    val totalW = kotlin.math.ceil(maxOf(badgeSize * 1.4f, pillW + 6f * density).toDouble()).toInt()
    val totalH = kotlin.math.ceil((badgeSize + pillH + 10f * density).toDouble()).toInt()

    val bitmap = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = totalW / 2f
    val cy = badgeSize * 0.56f
    val primaryColor = if (isAdmin) 0xFF7C3AED.toInt() else 0xFF4338CA.toInt()

    // Outer glow for selected team user
    if (isSelected) {
        canvas.drawCircle(cx, cy, badgeSize * 0.68f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            alpha = 80
        })
    }

    // Rounded square avatar container (distinct shape vs customer circular teardrop)
    val half = badgeSize * 0.45f
    val rect = RectF(cx - half, cy - half, cx + half, cy + half)
    val corner = 9f * density
    canvas.drawRoundRect(rect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = primaryColor
    })
    canvas.drawRoundRect(rect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    })

    val initial = fullName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
    val initialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = badgeSize * 0.46f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val iy = cy - (initialPaint.descent() + initialPaint.ascent()) / 2f
    canvas.drawText(initial, cx, iy, initialPaint)

    // Bright green live online dot in top-right corner
    val dotR = 4.6f * density
    val dotX = cx + half - 1f * density
    val dotY = cy - half + 1f * density
    canvas.drawCircle(dotX, dotY, dotR + 1.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    })
    canvas.drawCircle(dotX, dotY, dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF22C55E.toInt()
    })

    // Pill label with @username underneath
    val pillTop = cy + half + 3f * density
    val pillRect = RectF(cx - pillW / 2f, pillTop, cx + pillW / 2f, pillTop + pillH)
    canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1E1B4B.toInt()
    })
    canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    })
    val ly = pillRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
    canvas.drawText(labelText, cx, ly, labelPaint)

    return BitmapDrawable(context.resources, bitmap)
}
