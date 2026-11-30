package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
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
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.firebase.FirestoreDatabaseRepository
import com.example.data.firebase.WorkspaceBootstrapResult
import com.example.model.Customer
import com.example.ui.components.CustomerDetailBottomSheet
import com.example.ui.components.CustomerFormDialog
import com.example.ui.components.UserAvatar
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AdminMenuScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DaftarPelangganScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.PengaturanSheetScreen
import com.example.ui.screens.PetaPelangganScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.LocationAndIntentHelper
import com.example.util.NetworkMonitor
import com.example.util.ToNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class NavItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun PelangganMapApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val networkMonitor = remember(context) { NetworkMonitor(context) }
    val rootIsOnline by networkMonitor.isOnline.collectAsStateWithLifecycle()

    DisposableEffect(networkMonitor) {
        onDispose { networkMonitor.unregister() }
    }

    var currentUid by remember { mutableStateOf(Firebase.auth.currentUser?.uid) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUid = auth.currentUser?.uid
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    fun performSignOut() {
        scope.launch {
            withContext(NonCancellable) {
                runCatching {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                }
                Firebase.auth.signOut()
            }
            currentUid = null
        }
    }

    val activeUid = currentUid
    if (activeUid.isNullOrBlank()) {
        LoginScreen(
            isOnline = rootIsOnline,
            onRetryConnectivity = { networkMonitor.checkConnectivityNow() },
            onAuthSuccess = {
                currentUid = Firebase.auth.currentUser?.uid
            }
        )
        return
    }

    key(activeUid) {
        val application = context.applicationContext as android.app.Application
        val firestoreRepo = remember(application) { FirestoreDatabaseRepository(application) }
        val viewModel: CustomerViewModel = viewModel(
            key = "ceko_vm_$activeUid",
            factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return CustomerViewModel(
                        application = application,
                        firestoreRepo = firestoreRepo,
                        authenticatedUid = activeUid
                    ) as T
                }
            }
        )

        AuthenticatedPelangganShell(
            viewModel = viewModel,
            onLogout = ::performSignOut
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthenticatedPelangganShell(
    viewModel: CustomerViewModel,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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

    if (!uiState.isAuthInitialized || uiState.isAuthLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text(
                    text = "Menghubungkan ke Database Online & SQL…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val pending = uiState.pendingWorkspaceApproval
    if (pending != null) {
        PendingWorkspaceApprovalScreen(
            pending = pending,
            authError = uiState.authError,
            onRefreshInviteCheck = viewModel::refreshWorkspaceBootstrap,
            onCreatePersonalWorkspace = viewModel::createPersonalWorkspace,
            onSignOut = onLogout
        )
        return
    }

    val currentUser = uiState.currentUser
    if (currentUser == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = uiState.authError ?: "Sesi Database Online belum siap.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Button(onClick = viewModel::refreshWorkspaceBootstrap) {
                    Text("Coba Lagi")
                }
                OutlinedButton(onClick = onLogout) {
                    Text("Ganti Akun Google")
                }
            }
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    var detailCustomer by remember { mutableStateOf<Customer?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<Customer?>(null) }
    var showViewerAccountDialog by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var hasRequestedNotificationPerm by remember { mutableStateOf(false) }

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

    val viewerAvatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.updateOwnProfilePhoto(uri)
    }

    val navItems = remember(uiState.isAdmin) {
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
            }
        }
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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                                        if (item.route == AppRoute.Chat && uiState.onlineUsersCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge {
                                                        Text(uiState.onlineUsersCount.toString())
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
                        navItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    if (item.route == AppRoute.Chat && uiState.onlineUsersCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text(uiState.onlineUsersCount.toString())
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
                            text = "app made\nby FPB",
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
                            onSelectCustomer = viewModel::selectCustomer,
                            onOpenCustomerDetail = { customer -> detailCustomer = customer },
                            onRefreshSync = viewModel::refreshSync,
                            onRefreshLocation = viewModel::refreshUserLocation,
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
                            onSelectSortOption = viewModel::selectSortOption,
                            onSelectCustomer = { customer -> detailCustomer = customer },
                            onViewCustomerOnMap = { customer ->
                                viewModel.focusCustomerOnMap(customer)
                                navigateTopLevel(AppRoute.Map)
                            },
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
                            onRefreshChat = viewModel::refreshChatNow,
                            onOpenCustomerDetail = { customer -> detailCustomer = customer }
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
                                onInviteMember = viewModel::inviteMemberByEmail,
                                onRevokeInvite = viewModel::revokeInvite,
                                onUpdateUser = viewModel::updateUserByAdmin,
                                onToggleUserActive = viewModel::toggleUserActive,
                                onDeleteUser = viewModel::deleteUser,
                                onSyncAllToSql = { viewModel.syncAllToOnlineSql() },
                                onPullFromSql = viewModel::pullCustomersFromOnlineSql,
                                onExportSqlDump = viewModel::exportSqlDumpToUri,
                                onExportAccountDb = viewModel::exportAccountDatabaseToUri,
                                onUpdateSqlConfig = { url, token, syncNow, onDone ->
                                    viewModel.updateSqlConfigAndSync(url, token, syncNow, onDone)
                                },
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
                        onClick = {
                            viewerAvatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_change_avatar_button")
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ubah Foto Profil")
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

    // Shared Customer Detail Modal Bottom Sheet
    detailCustomer?.let { customer ->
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

    if (showNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            title = { Text("Notifikasi Data TO Baru") },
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
                            text = "Belum ada penambahan TO baru di Database Online.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.toNotifications, key = { it.id }) { event ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = event.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = event.message,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = LocationAndIntentHelper.formatTimestamp(event.timestampMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
                    text = "CEKO - Cek TO adalah aplikasi online penuh. Hubungkan perangkat ke Wi-Fi atau data seluler untuk mengakses peta, chat, serta Database Online & SQL.",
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
private fun PendingWorkspaceApprovalScreen(
    pending: WorkspaceBootstrapResult.PendingAccess,
    authError: String?,
    onRefreshInviteCheck: () -> Unit,
    onCreatePersonalWorkspace: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 480.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.HourglassTop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Menunggu Otorisasi Admin",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Akun Google Anda (${pending.email}) belum terdaftar di tim ULP CICURUG. Minta Admin mengundang email Anda melalui menu Admin → User & Admin, lalu tekan 'Cek Undangan'.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
                Button(
                    onClick = onRefreshInviteCheck,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pending_check_invite_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cek Undangan Admin")
                }
                OutlinedButton(
                    onClick = onCreatePersonalWorkspace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pending_create_personal_ws_button")
                ) {
                    Text("Buat Workspace Database Mandiri")
                }
                TextButton(onClick = onSignOut) {
                    Text("Ganti Akun Google")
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
                text = "app made by FPB",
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
