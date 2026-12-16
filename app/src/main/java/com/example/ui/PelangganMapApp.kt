package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.BuildConfig
import com.example.data.update.GitHubReleaseInfo
import com.example.model.Customer
import com.example.ui.components.CustomerDetailBottomSheet
import com.example.ui.components.CustomerFormDialog
import com.example.ui.components.MarkToStatusDialog
import com.example.ui.components.PhotoSourcePickerDialog
import com.example.ui.components.SyncStatusDetailDialog
import com.example.ui.components.TopBarSyncStatusIndicator
import com.example.ui.components.UserAvatar
import com.example.ui.components.rememberPhotoPickerActions
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AdminMenuScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DaftarPelangganScreen
import com.example.ui.screens.KwhDeviationCalculatorScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.PengaturanSheetScreen
import com.example.ui.screens.PetaPelangganScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.LocationAndIntentHelper
import com.example.util.ToNotificationHelper
import kotlinx.coroutines.launch

private data class NavItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun PelangganMapApp(
    viewModel: CustomerViewModel = viewModel(),
    launchIntentSeq: Int = 0,
    requestedOpenTab: String? = null,
    requestedOpenUpdateDialog: Boolean = false,
    onConsumeLaunchIntent: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val loggedInUser = uiState.currentUser

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (loggedInUser == null) {
        LoginScreen(
            isOnline = uiState.isNetworkOnline,
            isAuthInitialized = uiState.isAuthInitialized,
            isLoading = uiState.isAuthLoading,
            hasAnyAdmin = uiState.hasAnyAdmin,
            authError = uiState.authError,
            sqlConfig = uiState.sqlConfig,
            syncState = uiState.syncState,
            syncedCustomersCount = uiState.allCustomers.size,
            syncedUsersCount = uiState.users.size,
            syncProgressMessage = uiState.datasetLoadProgress,
            syncProgressFraction = uiState.datasetLoadFraction,
            onRetryConnectivity = { viewModel.recheckNetworkConnection() },
            onLogin = viewModel::loginWithUsernameAndPassword,
            onBootstrapFirstAdmin = viewModel::bootstrapFirstAdmin
        )
        return
    }

    key(loggedInUser.id) {
        AuthenticatedPelangganShell(
            viewModel = viewModel,
            uiState = uiState,
            launchIntentSeq = launchIntentSeq,
            requestedOpenTab = requestedOpenTab,
            requestedOpenUpdateDialog = requestedOpenUpdateDialog,
            onConsumeLaunchIntent = onConsumeLaunchIntent,
            onLogout = viewModel::logout
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthenticatedPelangganShell(
    viewModel: CustomerViewModel,
    uiState: CustomerUiState,
    launchIntentSeq: Int,
    requestedOpenTab: String?,
    requestedOpenUpdateDialog: Boolean,
    onConsumeLaunchIntent: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    // Strict online enforcement blocker whenever network connectivity is lost
    if (!uiState.isNetworkOnline) {
        OfflineNetworkBlockerScreen(
            onRetry = { viewModel.recheckNetworkConnection() },
            onLogout = onLogout
        )
        return
    }

    val currentUser = uiState.currentUser ?: return

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    var detailCustomer by remember { mutableStateOf<Customer?>(null) }
    var markStatusTargetCustomer by remember { mutableStateOf<Customer?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<Customer?>(null) }
    var showViewerAccountDialog by remember { mutableStateOf(false) }
    var showViewerAvatarPickerDialog by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var showSyncStatusDialog by remember { mutableStateOf(false) }
    var hasRequestedNotificationPerm by remember { mutableStateOf(false) }

    fun openInspectionEditor(customer: Customer) {
        if (customer.isToCompleted && !uiState.isAdmin) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    "Hanya Admin yang dapat mengubah hasil pemeriksaan yang sudah selesai."
                )
            }
        } else {
            markStatusTargetCustomer = customer
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(currentUser.id) {
        if (!hasRequestedNotificationPerm &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ToNotificationHelper.hasNotificationPermission(context)
        ) {
            hasRequestedNotificationPerm = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val viewerAvatarActions = rememberPhotoPickerActions(cameraPrefix = "viewer_avatar") { uri ->
        viewModel.updateOwnProfilePhoto(uri)
    }

    val kwhNavItem = remember {
        NavItem(
            route = AppRoute.KwhDeviation,
            label = "Error kWh",
            selectedIcon = Icons.Rounded.Calculate,
            unselectedIcon = Icons.Outlined.Calculate,
            testTag = "nav_tab_kwh_deviation"
        )
    }

    val navItems = remember(uiState.isAdmin, kwhNavItem) {
        buildList {
            add(
                NavItem(
                    route = AppRoute.Map,
                    label = "Peta",
                    selectedIcon = Icons.Rounded.Map,
                    unselectedIcon = Icons.Outlined.Map,
                    testTag = "nav_tab_map"
                )
            )
            add(
                NavItem(
                    route = AppRoute.Customers,
                    label = "Data TO",
                    selectedIcon = Icons.Rounded.People,
                    unselectedIcon = Icons.Outlined.People,
                    testTag = "nav_tab_customers"
                )
            )
            add(
                NavItem(
                    route = AppRoute.Chat,
                    label = "Chat",
                    selectedIcon = Icons.Rounded.Forum,
                    unselectedIcon = Icons.Outlined.Forum,
                    testTag = "nav_tab_chat"
                )
            )
            if (uiState.isAdmin) {
                add(
                    NavItem(
                        route = AppRoute.Database,
                        label = "SQL DB",
                        selectedIcon = Icons.Rounded.Storage,
                        unselectedIcon = Icons.Outlined.Storage,
                        testTag = "nav_tab_database"
                    )
                )
                add(
                    NavItem(
                        route = AppRoute.Admin,
                        label = "Admin",
                        selectedIcon = Icons.Rounded.AdminPanelSettings,
                        unselectedIcon = Icons.Outlined.AdminPanelSettings,
                        testTag = "nav_tab_admin"
                    )
                )
            } else {
                add(kwhNavItem)
            }
        }
    }

    val railItems = remember(navItems, uiState.isAdmin, kwhNavItem) {
        if (uiState.isAdmin) navItems + kwhNavItem else navItems
    }

    fun navigateTopLevel(route: AppRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(launchIntentSeq, requestedOpenTab, requestedOpenUpdateDialog) {
        if (launchIntentSeq > 0 || requestedOpenTab != null || requestedOpenUpdateDialog) {
            if (requestedOpenTab == "chat") {
                navigateTopLevel(AppRoute.Chat)
            }
            if (requestedOpenUpdateDialog) {
                viewModel.openAppUpdateDialog()
            }
            onConsumeLaunchIntent()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp
        val isOnKwhCalculator = currentDestination?.hasRoute(AppRoute.KwhDeviation::class) == true
        val currentBarTitle = when {
            currentDestination?.hasRoute(AppRoute.Customers::class) == true -> "Data TO P2TL"
            currentDestination?.hasRoute(AppRoute.Chat::class) == true -> "Chat Tim P2TL"
            currentDestination?.hasRoute(AppRoute.Database::class) == true -> "Database SQL"
            currentDestination?.hasRoute(AppRoute.Admin::class) == true -> "Dasbor Admin"
            isOnKwhCalculator -> "Error kWh Meter"
            else -> "Peta Pelanggan"
        }

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("top_navigation_bar")
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (isOnKwhCalculator) {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("topbar_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Kembali"
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${CustomerUiState.appTitleWithVersion} • $currentBarTitle",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Versi ${BuildConfig.VERSION_NAME} • Kode ${BuildConfig.VERSION_CODE}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (!isOnKwhCalculator) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { navigateTopLevel(AppRoute.KwhDeviation) }
                                        .testTag("topbar_kwh_calculator_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Calculate,
                                            contentDescription = "Hitung Deviasi Error kWh Meter",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Error kWh",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (uiState.availableAppUpdate != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .clickable { viewModel.openAppUpdateDialog() }
                                        .testTag("topbar_update_badge")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdate,
                                            contentDescription = "Pembaruan tersedia",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Update",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TopBarSyncStatusIndicator(
                                uiState = uiState,
                                onClick = { showSyncStatusDialog = true }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        NavigationBar(
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            navItems.forEach { item ->
                                val selected = currentDestination?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        if (item.route == AppRoute.Chat && uiState.unreadChatCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge {
                                                        Text(uiState.unreadChatCount.coerceAtMost(99).toString())
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        }
                                    },
                                    label = { Text(item.label, maxLines = 1) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                        AppFooterCreditBar(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        railItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    if (item.route == AppRoute.Chat && uiState.unreadChatCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text(uiState.unreadChatCount.coerceAtMost(99).toString())
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "P2TL_CICURUG\n@2026",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.Map,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<AppRoute.Map> {
                        PetaPelangganScreen(
                            uiState = uiState,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onSelectCategory = viewModel::selectCategory,
                            onSelectStatusFilter = viewModel::selectStatusFilter,
                            onSelectCustomer = viewModel::selectCustomer,
                            onOpenCustomerDetail = { customer -> detailCustomer = customer },
                            onMarkCustomerStatus = ::openInspectionEditor,
                            onRefreshSync = viewModel::refreshSync,
                            onRefreshLocation = viewModel::refreshUserLocation,
                            onLiveLocationUpdate = viewModel::updateCurrentUserGpsLocation,
                            onClearMapFocus = viewModel::clearMapFocus,
                            onGoToDatabaseSetup = {
                                if (uiState.isAdmin) navigateTopLevel(AppRoute.Database)
                            },
                            onOpenNotifications = {
                                viewModel.markToNotificationsRead()
                                showNotificationsDialog = true
                            },
                            onOpenAccountDialog = { showViewerAccountDialog = true },
                            onLogout = onLogout
                        )
                    }

                    composable<AppRoute.Customers> {
                        DaftarPelangganScreen(
                            uiState = uiState,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onSelectCategory = viewModel::selectCategory,
                            onSelectStatusFilter = viewModel::selectStatusFilter,
                            onSelectSortOption = viewModel::selectSortOption,
                            onSelectCustomer = { customer -> detailCustomer = customer },
                            onViewCustomerOnMap = { customer ->
                                viewModel.focusCustomerOnMap(customer)
                                navigateTopLevel(AppRoute.Map)
                            },
                            onMarkCustomerStatus = ::openInspectionEditor,
                            onRefreshSync = viewModel::refreshSync,
                            onRefreshLocation = viewModel::refreshUserLocation,
                            onAddCustomerClick = {
                                if (uiState.isAdmin) {
                                    editingCustomer = null
                                    showFormDialog = true
                                }
                            },
                            onGoToDatabaseSetup = {
                                if (uiState.isAdmin) navigateTopLevel(AppRoute.Database)
                            },
                            onOpenNotifications = {
                                viewModel.markToNotificationsRead()
                                showNotificationsDialog = true
                            },
                            onOpenAccountDialog = { showViewerAccountDialog = true },
                            onLogout = onLogout
                        )
                    }

                    composable<AppRoute.Chat> {
                        ChatScreen(
                            uiState = uiState,
                            onSendMessage = viewModel::sendChatMessage,
                            onToggleChatDisabled = viewModel::setChatDisabled,
                            onClearAllChat = viewModel::clearAllChatMessages,
                            onRefreshChat = viewModel::refreshChatNow,
                            onOpenCustomerDetail = { customer -> detailCustomer = customer },
                            onChatVisibilityChange = viewModel::setChatScreenActive
                        )
                    }

                    composable<AppRoute.KwhDeviation> {
                        KwhDeviationCalculatorScreen(
                            onShowMessage = { msg ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }
                        )
                    }

                    if (uiState.isAdmin) {
                        composable<AppRoute.Database> {
                            PengaturanSheetScreen(
                                uiState = uiState,
                                onAddCustomerClick = {
                                    editingCustomer = null
                                    showFormDialog = true
                                },
                                onShareDatabaseFile = viewModel::shareCustomerDatabaseFile,
                                onImportCsv = viewModel::importCsvFromUri,
                                onExportCsv = viewModel::exportCsvToUri,
                                onExportSqlDump = viewModel::exportSqlDumpToUri,
                                onUpdateSqlConfig = { url, token, syncNow, onDone ->
                                    viewModel.updateSqlConfigAndSync(url, token, syncNow, onDone)
                                },
                                onSyncAllToSql = { viewModel.syncAllToOnlineSql() },
                                onPullFromSql = viewModel::pullCustomersFromOnlineSql,
                                onRefreshSync = viewModel::refreshSync
                            )
                        }

                        composable<AppRoute.Admin> {
                            AdminMenuScreen(
                                uiState = uiState,
                                onUpdateOwnProfilePhoto = viewModel::updateOwnProfilePhoto,
                                onCreateUser = viewModel::createUserByAdmin,
                                onUpdateUser = viewModel::updateUserByAdmin,
                                onToggleUserActive = viewModel::toggleUserActive,
                                onDeleteUser = viewModel::deleteUser,
                                onSyncAllToSql = { viewModel.syncAllToOnlineSql() },
                                onPullFromSql = viewModel::pullCustomersFromOnlineSql,
                                onExportSqlDump = viewModel::exportSqlDumpToUri,
                                onExportGoogleSheetToSql = viewModel::exportGoogleSheetLinkToSqlUri,
                                onExportCsvFileToSql = viewModel::exportCsvUriToSqlUri,
                                onExportAccountDb = viewModel::exportAccountDatabaseToUri,
                                onExportInspectedCustomers = viewModel::exportInspectedCustomersToUri,
                                onShareInspectedReport = viewModel::shareInspectedCustomersReport,
                                onUpdateSqlConfig = { url, token, syncNow, onDone ->
                                    viewModel.updateSqlConfigAndSync(url, token, syncNow, onDone)
                                },
                                onSaveGithubRepo = { repo -> viewModel.updateGithubRepoConfig(repo) },
                                onCheckAppUpdate = { viewModel.checkForGitHubAppUpdate(manual = true) },
                                onShareDatabaseFile = viewModel::shareCustomerDatabaseFile,
                                onRefreshSync = viewModel::refreshSync,
                                onAddCustomer = {
                                    editingCustomer = null
                                    showFormDialog = true
                                },
                                onEditCustomer = { customer ->
                                    editingCustomer = customer
                                    showFormDialog = true
                                },
                                onQuickMarkInspectedToday = viewModel::quickMarkInspectedToday,
                                onDeleteCustomer = { customer -> viewModel.deleteCustomer(customer) },
                                onOpenFullDatabaseSetup = { navigateTopLevel(AppRoute.Database) },
                                onLogout = onLogout
                            )
                        }
                    }
                }
            }
        }
    }

    // Viewer Account, Profile Photo Picker & Logout Dialog
    if (showViewerAccountDialog) {
        AlertDialog(
            onDismissRequest = { showViewerAccountDialog = false },
            title = { Text("Profil Pengguna") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            fullName = currentUser.fullName,
                            profilePhotoUri = currentUser.profilePhotoUri,
                            isAdmin = false,
                            size = 54.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentUser.fullName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "@${currentUser.username}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentUser.role.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showViewerAvatarPickerDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_change_avatar_button")
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Ganti Foto Profil", maxLines = 1)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showViewerAccountDialog = false
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("viewer_logout_confirm_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Keluar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showViewerAccountDialog = false }) {
                    Text("Tutup")
                }
            }
        )
    }

    if (showViewerAvatarPickerDialog) {
        PhotoSourcePickerDialog(
            title = "Ganti Foto Profil",
            onDismiss = { showViewerAvatarPickerDialog = false },
            onCamera = viewerAvatarActions.captureFromCamera,
            onGallery = viewerAvatarActions.pickFromGallery
        )
    }

    // Shared Customer Detail Modal Bottom Sheet (stays synced with latest status)
    val activeDetailCustomer = detailCustomer?.let { target ->
        uiState.allCustomers.find { it.id == target.id } ?: target
    }
    activeDetailCustomer?.let { customer ->
        val userLoc = uiState.userLocation
        val dist = if (userLoc != null && customer.hasValidCoordinates) {
            LocationAndIntentHelper.distanceKm(
                userLoc.first,
                userLoc.second,
                customer.latitude!!,
                customer.longitude!!
            )
        } else null

        CustomerDetailBottomSheet(
            customer = customer,
            distanceKm = dist,
            isAdmin = uiState.isAdmin,
            isSaving = uiState.isSavingMutation,
            onDismiss = { detailCustomer = null },
            onViewOnMap = {
                detailCustomer = null
                viewModel.focusCustomerOnMap(customer)
                navigateTopLevel(AppRoute.Map)
            },
            onNavigate = {
                LocationAndIntentHelper.openGoogleMapsNavigation(context, customer)
            },
            onCall = {
                LocationAndIntentHelper.openDialer(context, customer.phone)
            },
            onWhatsApp = {
                LocationAndIntentHelper.openWhatsApp(context, customer.phone, customer.name)
            },
            onMarkStatus = {
                openInspectionEditor(customer)
            },
            onCaptureLocationPhotoAfterInspection = { uri ->
                viewModel.addCameraLocationPhotoAfterInspection(customer, uri) { updated ->
                    detailCustomer = updated
                }
            },
            onCorrectGpsTagging = { lat, lng ->
                viewModel.correctCustomerGpsTagging(customer, lat, lng) { updated ->
                    detailCustomer = updated
                }
            },
            onEdit = {
                if (uiState.isAdmin) {
                    detailCustomer = null
                    editingCustomer = customer
                    showFormDialog = true
                }
            },
            onDelete = {
                if (uiState.isAdmin) {
                    viewModel.deleteCustomer(customer) {
                        detailCustomer = null
                    }
                }
            }
        )
    }

    markStatusTargetCustomer?.let { target ->
        MarkToStatusDialog(
            customer = target,
            isSaving = uiState.isSavingMutation,
            isAdmin = uiState.isAdmin,
            deviceLocation = uiState.userLocation,
            onDismiss = {
                if (!uiState.isSavingMutation) {
                    markStatusTargetCustomer = null
                }
            },
            onSubmit = { status, reason, inspectionPhotoUri, saveAsLocationPhoto, correctedGpsLatLng ->
                viewModel.submitCustomerInspection(
                    customer = target,
                    status = status,
                    reason = reason,
                    inspectionPhotoUri = inspectionPhotoUri,
                    saveAsLocationPhoto = saveAsLocationPhoto,
                    correctedGpsLatLng = correctedGpsLatLng
                ) { updated ->
                    markStatusTargetCustomer = null
                    if (detailCustomer?.id == updated.id) {
                        detailCustomer = updated
                    }
                }
            }
        )
    }

    if (showSyncStatusDialog) {
        SyncStatusDetailDialog(
            uiState = uiState,
            onSyncSqlNow = { viewModel.syncAllToOnlineSql() },
            onRefreshCloudNow = { viewModel.refreshSync() },
            onDismiss = { showSyncStatusDialog = false }
        )
    }

    if (showNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            title = { Text("Notifikasi TO & Laporan") },
            text = {
                if (uiState.toNotifications.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Belum ada notifikasi TO baru atau laporan pengerjaan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.toNotifications, key = { it.id }) { event ->
                            val linkedCustomer = remember(event.customerId, uiState.allCustomers) {
                                if (event.customerId.isNotBlank()) {
                                    uiState.allCustomers.find { it.id == event.customerId }
                                } else null
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (event.eventType == "TO_INSPECTED" || event.eventType == "APP_UPDATE") {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        when {
                                            event.eventType == "APP_UPDATE" -> Modifier.clickable {
                                                showNotificationsDialog = false
                                                viewModel.openAppUpdateDialog()
                                            }
                                            linkedCustomer != null -> Modifier.clickable {
                                                showNotificationsDialog = false
                                                detailCustomer = linkedCustomer
                                            }
                                            else -> Modifier
                                        }
                                    )
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = event.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (event.statusLabel.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = event.statusLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = event.message,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (event.actorName.isNotBlank() || event.reason.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val detailMeta = listOfNotNull(
                                            event.actorName.takeIf { it.isNotBlank() }?.let { "Petugas: $it" },
                                            event.reason.takeIf { it.isNotBlank() }?.let { "Alasan: $it" }
                                        ).joinToString(" • ")
                                        Text(
                                            text = detailMeta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = LocationAndIntentHelper.formatTimestamp(event.timestampMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (linkedCustomer != null) {
                                            Text(
                                                text = "Lihat TO →",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotificationsDialog = false }) {
                    Text("Tutup")
                }
            },
            dismissButton = {
                if (uiState.toNotifications.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            viewModel.clearToNotifications()
                            showNotificationsDialog = false
                        }
                    ) {
                        Text("Bersihkan")
                    }
                }
            }
        )
    }

    if (showFormDialog && uiState.isAdmin) {
        CustomerFormDialog(
            initialCustomer = editingCustomer,
            isSaving = uiState.isSavingMutation,
            onDismiss = {
                if (!uiState.isSavingMutation) {
                    showFormDialog = false
                    editingCustomer = null
                }
            },
            onSave = { customer ->
                viewModel.saveCustomer(
                    customer = customer,
                    isEdit = editingCustomer != null
                ) {
                    showFormDialog = false
                    editingCustomer = null
                }
            }
        )
    }

    val pendingUpdate = uiState.availableAppUpdate
    if (uiState.showAppUpdateDialog && pendingUpdate != null) {
        AppUpdateDialog(
            release = pendingUpdate,
            onDownloadApk = {
                val url = pendingUpdate.apkDownloadUrl.ifBlank { pendingUpdate.htmlUrl }
                if (url.isNotBlank()) {
                    LocationAndIntentHelper.openUrlInBrowser(context, url)
                }
            },
            onOpenReleasePage = {
                if (pendingUpdate.htmlUrl.isNotBlank()) {
                    LocationAndIntentHelper.openUrlInBrowser(context, pendingUpdate.htmlUrl)
                }
            },
            onDismiss = viewModel::dismissAppUpdateDialog
        )
    }
}

@Composable
private fun AppUpdateDialog(
    release: GitHubReleaseInfo,
    onDownloadApk: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Pembaruan Tersedia (${release.displayVersionLabel})")
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Versi terpasang: v${BuildConfig.VERSION_NAME} (Kode ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Catatan Perubahan (Bahasa Indonesia):",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = release.changelogIndonesian,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (release.htmlUrl.isNotBlank()) {
                    TextButton(
                        onClick = onOpenReleasePage,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Lihat Halaman Rilis GitHub")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadApk,
                modifier = Modifier.testTag("app_update_download_button")
            ) {
                Text("Unduh & Pasang APK")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("app_update_later_button")
            ) {
                Text("Nanti")
            }
        }
    )
}

@Composable
private fun OfflineNetworkBlockerScreen(
    onRetry: () -> Unit,
    onLogout: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Membutuhkan Koneksi Jaringan",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${CustomerUiState.appTitleWithVersion} adalah aplikasi online penuh. Hubungkan perangkat ke Wi-Fi atau data seluler untuk mengakses peta, chat, serta Database Online & SQL.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("offline_retry_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Periksa Koneksi Ulang")
                }
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Keluar Akun")
                }
            }
        }
    }
}

@Composable
private fun AppFooterCreditBar(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.testTag("app_footer_credit_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Text(
                text = "P2TL_CICURUG @2026",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )
        }
    }
}
