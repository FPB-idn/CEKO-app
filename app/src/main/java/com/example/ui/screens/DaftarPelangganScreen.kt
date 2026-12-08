package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import com.example.model.Customer
import com.example.model.CustomerSortOption
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
import com.example.ui.components.CustomerCard
import com.example.ui.components.CustomerCardSkeleton
import com.example.ui.components.EmptyDatabaseStateCard
import com.example.ui.components.LargeDatasetProgressBanner
import com.example.ui.components.UserAvatar
import com.example.ui.components.rememberShimmerBrush
import com.example.util.LocationAndIntentHelper

@Composable
fun DaftarPelangganScreen(
    uiState: CustomerUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectStatusFilter: (String) -> Unit,
    onSelectSortOption: (CustomerSortOption) -> Unit,
    onSelectCustomer: (Customer) -> Unit,
    onViewCustomerOnMap: (Customer) -> Unit,
    onMarkCustomerStatus: (Customer) -> Unit,
    onRefreshSync: () -> Unit,
    onRefreshLocation: () -> Unit,
    onAddCustomerClick: () -> Unit,
    onGoToDatabaseSetup: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAccountDialog: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var statusDropdownExpanded by remember { mutableStateOf(false) }
    var dlpdDropdownExpanded by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            onRefreshLocation()
            onSelectSortOption(CustomerSortOption.NEAREST)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Data TO P2TL",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    val syncTimeLabel = remember(uiState.config.isConnected, uiState.config.lastSyncEpochMs) {
                        if (uiState.config.isConnected) {
                            "ULP CICURUG • Sinkron: ${LocationAndIntentHelper.formatTimestamp(uiState.config.lastSyncEpochMs)}"
                        } else {
                            "Peta dan database TO P2TL ULP CICURUG"
                        }
                    }
                    Text(
                        text = syncTimeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.config.isConnected) {
                        IconButton(
                            onClick = onRefreshSync,
                            enabled = uiState.syncState !is SyncUiState.Loading,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("list_sync_button")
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
                    }
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("list_notifications_button")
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
                                .testTag("list_viewer_account_button")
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

            val isFetchingDataset = uiState.isInitialCustomersLoading ||
                uiState.isLoadingLargeDataset ||
                uiState.syncState is SyncUiState.Loading

            if (!uiState.config.isConnected && uiState.allCustomers.isEmpty() && !isFetchingDataset) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyDatabaseStateCard(
                        isAdmin = uiState.isAdmin,
                        onConnectClick = onGoToDatabaseSetup,
                        onLogoutClick = onLogout
                    )
                }
            } else {
                // Summary Strip (ringkas & mudah dipahami)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatPill(
                        icon = Icons.Rounded.People,
                        label = "Total TO",
                        value = if (uiState.isInitialCustomersLoading && uiState.allCustomers.isEmpty()) {
                            "…"
                        } else {
                            uiState.allCustomers.size.toString()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatPill(
                        icon = Icons.Rounded.LocationOn,
                        label = "Terpetakan",
                        value = if (uiState.isInitialCustomersLoading && uiState.allCustomers.isEmpty()) {
                            "…"
                        } else {
                            uiState.mappedCount.toString()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatPill(
                        icon = Icons.Rounded.CheckCircle,
                        label = "Selesai",
                        value = if (uiState.isInitialCustomersLoading && uiState.allCustomers.isEmpty()) {
                            "…"
                        } else {
                            uiState.completedCount.toString()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isFetchingDataset) {
                    val bannerTitle = when {
                        uiState.isInitialCustomersLoading && uiState.allCustomers.isEmpty() ->
                            "Mengambil data pelanggan dari Database Online…"
                        uiState.datasetLoadProgress.isNotBlank() ->
                            "Memuat Database Skala Besar"
                        else ->
                            "Menyinkronkan Database Pelanggan…"
                    }
                    val bannerSubtitle = uiState.datasetLoadProgress.ifBlank {
                        if (uiState.allCustomers.isEmpty()) {
                            "Menyiapkan daftar TO P2TL dan titik koordinat…"
                        } else {
                            "${uiState.allCustomers.size} data sudah siap ditampilkan, melanjutkan sinkronisasi…"
                        }
                    }
                    LargeDatasetProgressBanner(
                        title = bannerTitle,
                        subtitle = bannerSubtitle,
                        progressFraction = uiState.datasetLoadFraction,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Search & Sort Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Cari nama, IDPEL, alamat, gardu…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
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
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("list_search_input")
                    )

                    Box {
                        AssistChip(
                            onClick = { sortMenuExpanded = true },
                            label = { Text(uiState.sortOption.label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "Urutkan",
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("list_sort_button")
                        )
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            CustomerSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        sortMenuExpanded = false
                                        if (option == CustomerSortOption.NEAREST && uiState.userLocation == null) {
                                            if (LocationAndIntentHelper.hasLocationPermission(context)) {
                                                onRefreshLocation()
                                                onSelectSortOption(option)
                                            } else {
                                                locationPermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                        } else {
                                            onSelectSortOption(option)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Filter Status TO & Kategori DLPD (Dropdown, tidak ke samping)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (uiState.statusFilter != "Semua") MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("list_status_dropdown_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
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
                                    modifier = Modifier.testTag("list_status_chip_$statusOption")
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
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isDlpdFiltered) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("list_dlpd_dropdown_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = if (isDlpdFiltered) "DLPD: ${uiState.selectedCategory}" else "DLPD: Semua",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDlpdFiltered) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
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
                                    modifier = Modifier.testTag("list_chip_$cat")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (uiState.filteredCustomers.isEmpty() && isFetchingDataset) {
                    val shimmerBrush = rememberShimmerBrush()
                    LazyColumn(
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("customer_list_skeleton"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(count = 6, key = { idx -> "skeleton_$idx" }) {
                            CustomerCardSkeleton(brush = shimmerBrush)
                        }
                    }
                } else if (uiState.filteredCustomers.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tidak ada pelanggan ditemukan",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Coba ubah kata kunci pencarian atau pilih kategori lain.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (uiState.searchQuery.isNotBlank() ||
                            uiState.selectedCategory != "Semua" ||
                            uiState.statusFilter != "Semua"
                        ) {
                            Spacer(modifier = Modifier.height(10.dp))
                            TextButton(
                                onClick = {
                                    onSearchQueryChange("")
                                    onSelectCategory("Semua")
                                    onSelectStatusFilter("Semua")
                                }
                            ) {
                                Text("Reset Filter")
                            }
                        }
                    }
                } else {
                    val listState = rememberLazyListState()
                    var visibleLimit by remember(
                        uiState.searchQuery,
                        uiState.selectedCategory,
                        uiState.statusFilter,
                        uiState.sortOption
                    ) {
                        mutableIntStateOf(150)
                    }
                    val visibleCustomers = remember(uiState.filteredCustomers, visibleLimit) {
                        if (uiState.filteredCustomers.size <= visibleLimit) {
                            uiState.filteredCustomers
                        } else {
                            uiState.filteredCustomers.take(visibleLimit)
                        }
                    }
                    val hasMoreRows = visibleCustomers.size < uiState.filteredCustomers.size
                    val shouldAutoLoadMore by remember(visibleCustomers.size, uiState.filteredCustomers.size) {
                        derivedStateOf {
                            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            visibleCustomers.size < uiState.filteredCustomers.size &&
                                lastVisible >= (visibleCustomers.size - 20).coerceAtLeast(0)
                        }
                    }
                    LaunchedEffect(shouldAutoLoadMore) {
                        if (shouldAutoLoadMore) {
                            visibleLimit = (visibleLimit + 150).coerceAtMost(uiState.filteredCustomers.size)
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("customers_lazy_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = visibleCustomers,
                            key = { it.id },
                            contentType = { "customer_card" }
                        ) { customer ->
                            val userLoc = uiState.userLocation
                            val dist = remember(customer.id, customer.latitude, customer.longitude, userLoc) {
                                if (userLoc != null && customer.hasValidCoordinates) {
                                    LocationAndIntentHelper.distanceKm(
                                        userLoc.first,
                                        userLoc.second,
                                        customer.latitude!!,
                                        customer.longitude!!
                                    )
                                } else null
                            }

                            CustomerCard(
                                customer = customer,
                                distanceKm = dist,
                                isAdmin = uiState.isAdmin,
                                onClick = { onSelectCustomer(customer) },
                                onViewOnMap = { onViewCustomerOnMap(customer) },
                                onNavigate = { LocationAndIntentHelper.openGoogleMapsNavigation(context, customer) },
                                onCall = { LocationAndIntentHelper.openDialer(context, customer.phone) },
                                onWhatsApp = { LocationAndIntentHelper.openWhatsApp(context, customer.phone, customer.name) },
                                onMarkStatus = { onMarkCustomerStatus(customer) }
                            )
                        }

                        if (hasMoreRows) {
                            item(key = "load_more_customers_footer") {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Menampilkan ${visibleCustomers.size} dari ${uiState.filteredCustomers.size} data TO",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                visibleLimit = (visibleLimit + 150)
                                                    .coerceAtMost(uiState.filteredCustomers.size)
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("Muat +150 Data Lagi")
                                        }
                                    }
                                }
                            }
                        } else if (uiState.isLoadingLargeDataset) {
                            item(key = "streaming_more_skeleton_footer") {
                                val shimmerBrush = rememberShimmerBrush()
                                CustomerCardSkeleton(brush = shimmerBrush)
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isAdmin) {
            ExtendedFloatingActionButton(
                onClick = onAddCustomerClick,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Tambah Pelanggan") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_customer_fab")
            )
        }
    }
}

@Composable
private fun SummaryStatPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
