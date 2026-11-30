package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.ui.platform.LocalContext
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
import com.example.ui.components.CategoryBadge
import com.example.ui.components.UserAvatar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.LocationAndIntentHelper

private enum class AdminDashboardTab(val label: String) {
    GSHEET("Database GSheet"),
    USERS("Kelola User")
}

private enum class UserFilterOption(val label: String) {
    ALL("Semua"),
    ADMIN("Admin"),
    VIEWER("Lihat Peta")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminMenuScreen(
    uiState: CustomerUiState,
    onUpdateOwnProfilePhoto: (Uri) -> Unit,
    onCreateUser: (fullName: String, username: String, password: String, role: UserRole, onDone: () -> Unit) -> Unit,
    onUpdateUser: (target: UserAccount, fullName: String, role: UserRole, newPhotoUri: Uri?, onDone: () -> Unit) -> Unit,
    onToggleUserActive: (UserAccount) -> Unit,
    onResetUserPassword: (UserAccount, String, () -> Unit) -> Unit,
    onDeleteUser: (UserAccount) -> Unit,
    onSyncUsersToSheet: () -> Unit,
    onExportAccountDb: (Uri) -> Unit,
    onImportAccountDb: (Uri) -> Unit,
    onConnectAccountSheet: (String) -> Unit,
    onChangeOwnPassword: (oldPass: String, newPass: String, onDone: () -> Unit) -> Unit,
    onUpdateDatabaseLinks: (sheetUrl: String, appsScriptUrl: String, syncNow: Boolean, onDone: () -> Unit) -> Unit,
    onShareDatabaseFile: () -> Unit,
    onRefreshSyncSheet: () -> Unit,
    onPushAllToSheet: () -> Unit,
    onAddCustomer: () -> Unit,
    onEditCustomer: (Customer) -> Unit,
    onQuickMarkInspectedToday: (Customer) -> Unit,
    onDeleteCustomer: (Customer) -> Unit,
    onOpenFullDatabaseSetup: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Explicit defense-in-depth authorization check
    if (!uiState.isAdmin) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "Akses Ditolak",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Dasbor Admin hanya dapat diakses oleh akun dengan otorisasi Admin Penuh.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(onClick = onLogout) {
                        Text("Kembali ke Login")
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(AdminDashboardTab.GSHEET) }
    var sheetSearchQuery by remember { mutableStateOf("") }
    var userSearchQuery by remember { mutableStateOf("") }
    var userFilter by remember { mutableStateOf(UserFilterOption.ALL) }
    var isEditingCustomerLink by remember { mutableStateOf(false) }
    var sheetLinkDraft by remember { mutableStateOf(uiState.config.displayDatabaseLink) }
    var appsScriptDraft by remember { mutableStateOf(uiState.config.appsScriptUrl) }
    var accountSheetUrlDraft by remember { mutableStateOf(uiState.accountDbConfig.accountAppsScriptUrl) }
    var showAccountCloudConfig by remember { mutableStateOf(false) }

    var showAddUserDialog by remember { mutableStateOf(false) }
    var editUserTarget by remember { mutableStateOf<UserAccount?>(null) }
    var resetPasswordTarget by remember { mutableStateOf<UserAccount?>(null) }
    var deleteUserTarget by remember { mutableStateOf<UserAccount?>(null) }
    var deleteCustomerTarget by remember { mutableStateOf<Customer?>(null) }
    var showChangeOwnPasswordDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.config.displayDatabaseLink, uiState.config.appsScriptUrl, isEditingCustomerLink) {
        if (!isEditingCustomerLink) {
            sheetLinkDraft = uiState.config.displayDatabaseLink
            appsScriptDraft = uiState.config.appsScriptUrl
        }
    }
    LaunchedEffect(uiState.accountDbConfig.accountAppsScriptUrl) {
        if (uiState.accountDbConfig.accountAppsScriptUrl.isNotBlank() && accountSheetUrlDraft.isBlank()) {
            accountSheetUrlDraft = uiState.accountDbConfig.accountAppsScriptUrl
        }
    }

    val ownAvatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUpdateOwnProfilePhoto(uri)
    }

    val exportAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) onExportAccountDb(uri)
    }

    val importAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportAccountDb(uri)
    }

    val activeViewersCount = remember(uiState.users) {
        uiState.users.count { it.role == UserRole.VIEWER && it.isActive }
    }
    val adminCount = remember(uiState.users) {
        uiState.users.count { it.role == UserRole.ADMIN && it.isActive }
    }
    val dlpdIssueCount = remember(uiState.allCustomers) {
        uiState.allCustomers.count { c ->
            val cat = c.effectiveDlpdCategory.trim().lowercase()
            cat.isNotBlank() && cat != "normal" && cat != "aktif" && cat != "aman" && cat != "sesuai"
        }
    }

    val dashboardSheetRows = remember(uiState.allCustomers, sheetSearchQuery) {
        val q = sheetSearchQuery.trim().lowercase()
        if (q.isBlank()) {
            uiState.allCustomers
        } else {
            uiState.allCustomers.filter { c ->
                c.name.lowercase().contains(q) ||
                    c.idPelanggan.lowercase().contains(q) ||
                    c.no.lowercase().contains(q) ||
                    c.gardu.lowercase().contains(q) ||
                    c.tiang.lowercase().contains(q) ||
                    c.nomorKwh.lowercase().contains(q) ||
                    c.merekKwh.lowercase().contains(q) ||
                    c.effectiveDlpdCategory.lowercase().contains(q) ||
                    c.subDlpd.lowercase().contains(q) ||
                    c.address.lowercase().contains(q)
            }
        }
    }

    val filteredUsers = remember(uiState.users, userSearchQuery, userFilter) {
        val q = userSearchQuery.trim().lowercase()
        uiState.users.filter { u ->
            val matchesRole = when (userFilter) {
                UserFilterOption.ALL -> true
                UserFilterOption.ADMIN -> u.role == UserRole.ADMIN
                UserFilterOption.VIEWER -> u.role == UserRole.VIEWER
            }
            val matchesQuery = q.isBlank() ||
                u.fullName.lowercase().contains(q) ||
                u.username.lowercase().contains(q)
            matchesRole && matchesQuery
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Dashboard Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dasbor Admin • CEKO",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Pusat kendali terotorisasi P2TL ULP CICURUG untuk file akun & database Google Sheet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Terotorisasi",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Authorized Admin Session & Profile Card
            item {
                val me = uiState.currentUser
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            UserAvatar(
                                fullName = me?.fullName ?: "Admin",
                                profilePhotoUri = me?.profilePhotoUri.orEmpty(),
                                isAdmin = true,
                                size = 52.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = me?.fullName ?: "Admin",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "@${me?.username.orEmpty()} • Hak Akses Penuh",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    ownAvatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_change_avatar_button")
                            ) {
                                Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Foto", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showChangeOwnPasswordDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_change_password_button")
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ganti Password")
                            }
                            OutlinedButton(
                                onClick = onLogout,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_logout_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Keluar")
                            }
                        }
                    }
                }
            }

            // 2x2 Dashboard KPI Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AdminStatCard(
                            icon = Icons.Rounded.TableChart,
                            value = "${uiState.allCustomers.size}",
                            label = "Baris (${uiState.mappedCount} geotag)",
                            modifier = Modifier.weight(1f)
                        )
                        AdminStatCard(
                            icon = Icons.Rounded.WarningAmber,
                            value = dlpdIssueCount.toString(),
                            label = "Perhatian DLPD",
                            containerColor = if (dlpdIssueCount > 0) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (dlpdIssueCount > 0) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AdminStatCard(
                            icon = Icons.Rounded.People,
                            value = "${activeViewersCount + adminCount}",
                            label = "$adminCount Admin • $activeViewersCount Viewer",
                            modifier = Modifier.weight(1f)
                        )
                        AdminStatCard(
                            icon = Icons.Rounded.CloudDone,
                            value = when (uiState.config.mode) {
                                ConnectionMode.APPS_SCRIPT -> "2-Arah"
                                ConnectionMode.PUBLIC_SHEET -> "Publik"
                                ConnectionMode.LOCAL_ADMIN_SHEET -> "Lokal"
                                ConnectionMode.NONE -> "Kosong"
                            },
                            label = "Status GSheet",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Segmented Switcher between Direct GSheet Database Interface & User Management
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    AdminDashboardTab.entries.forEachIndexed { index, tab ->
                        SegmentedButton(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = AdminDashboardTab.entries.size
                            ),
                            icon = {
                                SegmentedButtonDefaults.Icon(active = activeTab == tab) {
                                    Icon(
                                        imageVector = if (tab == AdminDashboardTab.GSHEET) {
                                            Icons.Rounded.TableChart
                                        } else {
                                            Icons.Rounded.People
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            modifier = Modifier.testTag(
                                if (tab == AdminDashboardTab.GSHEET) "dashboard_tab_gsheet" else "dashboard_tab_users"
                            )
                        ) {
                            Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (activeTab == AdminDashboardTab.GSHEET) {
                // Fixed Customer Database File + Admin View/Edit Database Link Card
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderShared,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Database Pelanggan Tetap",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "${uiState.customerDbFileName} • Terkunci (Tidak Dapat Dihapus)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = onOpenFullDatabaseSetup,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "Pengaturan File & Template"
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onShareDatabaseFile,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_share_db_file_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Buka / Bagikan File", maxLines = 1)
                                }
                                if (uiState.config.isWriteEnabled) {
                                    OutlinedButton(
                                        onClick = onPushAllToSheet,
                                        enabled = !uiState.isSavingMutation,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_push_all_button")
                                    ) {
                                        if (uiState.isSavingMutation) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                        } else {
                                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text("Dorong ke GSheet", maxLines = 1)
                                    }
                                } else if (uiState.config.hasCloudLink && uiState.config.mode != ConnectionMode.LOCAL_ADMIN_SHEET) {
                                    OutlinedButton(
                                        onClick = onRefreshSyncSheet,
                                        enabled = uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Muat Ulang", maxLines = 1)
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Link Database (Khusus Admin)",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                if (!isEditingCustomerLink) {
                                    FilledTonalButton(
                                        onClick = {
                                            sheetLinkDraft = uiState.config.displayDatabaseLink
                                            appsScriptDraft = uiState.config.appsScriptUrl
                                            isEditingCustomerLink = true
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_edit_link_button")
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit Link")
                                    }
                                }
                            }

                            if (!isEditingCustomerLink) {
                                val sheetUrl = uiState.config.displayDatabaseLink
                                val scriptUrl = uiState.config.appsScriptUrl

                                DatabaseLinkReadOnlyBox(
                                    label = "Link Google Sheets",
                                    url = sheetUrl,
                                    emptyText = "Belum ditautkan (aktif memakai file tetap ${uiState.customerDbFileName})",
                                    onCopy = {
                                        LocationAndIntentHelper.copyToClipboard(context, "Link Google Sheets", sheetUrl)
                                    },
                                    onOpen = {
                                        LocationAndIntentHelper.openUrlInBrowser(context, sheetUrl)
                                    },
                                    copyTag = "dashboard_copy_sheet_link_button",
                                    openTag = "dashboard_open_sheet_link_button"
                                )

                                if (scriptUrl.isNotBlank()) {
                                    DatabaseLinkReadOnlyBox(
                                        label = "Link Apps Script (/exec)",
                                        url = scriptUrl,
                                        emptyText = "",
                                        onCopy = {
                                            LocationAndIntentHelper.copyToClipboard(context, "Link Apps Script", scriptUrl)
                                        },
                                        onOpen = {
                                            LocationAndIntentHelper.openUrlInBrowser(context, scriptUrl)
                                        },
                                        copyTag = "dashboard_copy_script_link_button",
                                        openTag = "dashboard_open_script_link_button"
                                    )
                                }
                            } else {
                                OutlinedTextField(
                                    value = sheetLinkDraft,
                                    onValueChange = { sheetLinkDraft = it },
                                    label = { Text("Link Google Sheets (https://docs.google.com/spreadsheets/d/...)") },
                                    placeholder = { Text("https://docs.google.com/spreadsheets/d/...") },
                                    singleLine = true,
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                                if (!clipText.isNullOrBlank()) {
                                                    sheetLinkDraft = clipText.trim()
                                                }
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Tempel link Google Sheets")
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_gsheet_url_input")
                                )

                                OutlinedTextField(
                                    value = appsScriptDraft,
                                    onValueChange = { appsScriptDraft = it },
                                    label = { Text("Link Apps Script /exec (Opsional 2-Arah)") },
                                    placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                                    singleLine = true,
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                                if (!clipText.isNullOrBlank()) {
                                                    appsScriptDraft = clipText.trim()
                                                }
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Tempel link Apps Script")
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_apps_script_url_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            isEditingCustomerLink = false
                                            sheetLinkDraft = uiState.config.displayDatabaseLink
                                            appsScriptDraft = uiState.config.appsScriptUrl
                                        },
                                        enabled = uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_cancel_link_button")
                                    ) {
                                        Text("Batal")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onUpdateDatabaseLinks(sheetLinkDraft, appsScriptDraft, false) {
                                                isEditingCustomerLink = false
                                            }
                                        },
                                        enabled = uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_save_link_only_button")
                                    ) {
                                        Text("Simpan Link")
                                    }
                                }

                                Button(
                                    onClick = {
                                        onUpdateDatabaseLinks(sheetLinkDraft, appsScriptDraft, true) {
                                            isEditingCustomerLink = false
                                        }
                                    },
                                    enabled = uiState.syncState !is SyncUiState.Loading &&
                                        (sheetLinkDraft.isNotBlank() || appsScriptDraft.isNotBlank()),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_gsheet_sync_button")
                                ) {
                                    if (uiState.syncState is SyncUiState.Loading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Menyinkronkan…")
                                    } else {
                                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Simpan & Sinkronkan")
                                    }
                                }
                            }

                            if (uiState.config.lastSyncEpochMs > 0L) {
                                Text(
                                    text = "Terakhir diperbarui: ${LocationAndIntentHelper.formatTimestamp(uiState.config.lastSyncEpochMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Direct Row Search + Add Row Toolbar
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = sheetSearchQuery,
                            onValueChange = { sheetSearchQuery = it },
                            placeholder = { Text("Cari IDPEL, nama, gardu, DLPD…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onAddCustomer,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_add_row_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Baris")
                        }
                    }
                }

                if (dashboardSheetRows.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TableChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (uiState.allCustomers.isEmpty()) {
                                        "Belum ada baris pelanggan"
                                    } else {
                                        "Tidak ada baris cocok dengan pencarian"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Tambahkan baris baru, impor file .CSV, atau hubungkan Google Sheets Anda.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = dashboardSheetRows,
                        key = { "dash-row-${it.id}" }
                    ) { customer ->
                        SheetRowAdminCard(
                            customer = customer,
                            isSaving = uiState.isSavingMutation,
                            isWriteEnabled = uiState.config.isWriteEnabled,
                            onEdit = { onEditCustomer(customer) },
                            onQuickMarkInspectedToday = { onQuickMarkInspectedToday(customer) },
                            onDelete = { deleteCustomerTarget = customer }
                        )
                    }
                }
            } else {
                // User Management Tools Tab
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Alat Manajemen User",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Tambahkan user baru, atur peran (Admin Penuh / Lihat Peta), nonaktifkan akses, atau reset kata sandi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = { showAddUserDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_add_user_button")
                            ) {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Tambah User Baru")
                            }

                            if (uiState.config.isWriteEnabled) {
                                OutlinedButton(
                                    onClick = onSyncUsersToSheet,
                                    enabled = !uiState.isSavingMutation,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_sync_users_gsheet_button")
                                ) {
                                    if (uiState.isSavingMutation) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    } else {
                                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text("Sinkronkan Akun ke GSheet")
                                }
                            }
                        }
                    }
                }

                // Separate Account Database File (Admin Only)
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderShared,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "File Database Akun (Khusus Admin)",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "${uiState.accountDbFileName} • ${uiState.users.size} akun tersimpan",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "Admin Only",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Database akun terpisah dari spreadsheet TO P2TL. Hanya Admin yang dapat mengedit, mengekspor/impor file akun, dan menghapus user.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { exportAccountLauncher.launch("ceko_accounts_database.csv") },
                                    enabled = !uiState.isSavingMutation,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_export_accounts_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ekspor Akun", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        importAccountLauncher.launch(
                                            arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain")
                                        )
                                    },
                                    enabled = !uiState.isSavingMutation,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_import_accounts_button")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Impor File", maxLines = 1)
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Google Sheet Akun Terpisah",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                TextButton(
                                    onClick = { showAccountCloudConfig = !showAccountCloudConfig },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(if (showAccountCloudConfig) "Tutup" else "Atur")
                                    Icon(
                                        imageVector = if (showAccountCloudConfig) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showAccountCloudConfig) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = accountSheetUrlDraft,
                                        onValueChange = { accountSheetUrlDraft = it },
                                        label = { Text("URL Apps Script Akun Terpisah (/exec)") },
                                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_account_sheet_url_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onConnectAccountSheet(accountSheetUrlDraft) },
                                            enabled = accountSheetUrlDraft.isNotBlank() && !uiState.isSavingMutation,
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("admin_connect_account_sheet_button")
                                        ) {
                                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Hubungkan", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(
                                                    ClipData.newPlainText(
                                                        "Apps Script Akun CEKO",
                                                        GoogleSheetsRepository.ACCOUNT_APPS_SCRIPT_TEMPLATE
                                                    )
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("admin_copy_account_script_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Salin Script", maxLines = 1)
                                        }
                                    }
                                    if (uiState.accountDbConfig.lastSyncEpochMs > 0L) {
                                        Text(
                                            text = "Sinkron sheet akun: ${LocationAndIntentHelper.formatTimestamp(uiState.accountDbConfig.lastSyncEpochMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // User Search & Role Filter
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = userSearchQuery,
                            onValueChange = { userSearchQuery = it },
                            placeholder = { Text("Cari nama atau username…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UserFilterOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = userFilter == opt,
                                    onClick = { userFilter = opt },
                                    label = { Text(opt.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                )
                            }
                        }
                    }
                }

                // User Account List
                items(
                    items = filteredUsers,
                    key = { it.id }
                ) { user ->
                    val isSelf = user.id == uiState.currentUser?.id
                    UserAccountCard(
                        user = user,
                        isSelf = isSelf,
                        onToggleActive = { onToggleUserActive(user) },
                        onEditUser = { editUserTarget = user },
                        onResetPassword = { resetPasswordTarget = user },
                        onDelete = { deleteUserTarget = user }
                    )
                }
            }
        }
    }

    if (showAddUserDialog) {
        AddUserDialog(
            onDismiss = { showAddUserDialog = false },
            onCreate = { fullName, username, password, role ->
                onCreateUser(fullName, username, password, role) {
                    showAddUserDialog = false
                }
            }
        )
    }

    editUserTarget?.let { target ->
        EditUserDialog(
            user = target,
            onDismiss = { editUserTarget = null },
            onSave = { newName, newRole, newPhotoUri ->
                onUpdateUser(target, newName, newRole, newPhotoUri) {
                    editUserTarget = null
                }
            }
        )
    }

    resetPasswordTarget?.let { target ->
        ResetPasswordDialog(
            title = "Reset Password @${target.username}",
            requireOldPassword = false,
            onDismiss = { resetPasswordTarget = null },
            onConfirm = { _, newPass ->
                onResetUserPassword(target, newPass) {
                    resetPasswordTarget = null
                }
            }
        )
    }

    if (showChangeOwnPasswordDialog) {
        ResetPasswordDialog(
            title = "Ganti Password Admin",
            requireOldPassword = true,
            onDismiss = { showChangeOwnPasswordDialog = false },
            onConfirm = { oldPass, newPass ->
                onChangeOwnPassword(oldPass, newPass) {
                    showChangeOwnPasswordDialog = false
                }
            }
        )
    }

    deleteUserTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteUserTarget = null },
            title = { Text("Hapus User?") },
            text = { Text("Akun '${target.fullName}' (@${target.username}) akan dihapus dan tidak dapat masuk lagi.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteUser(target)
                        deleteUserTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteUserTarget = null }) {
                    Text("Batal")
                }
            }
        )
    }

    deleteCustomerTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCustomerTarget = null },
            title = { Text("Hapus Baris Data?") },
            text = {
                Text(
                    "Data '${target.name}'" +
                        (if (target.idPelanggan.isNotBlank()) " (IDPEL ${target.idPelanggan})" else "") +
                        " akan dihapus dari database spreadsheet."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomer(target)
                        deleteCustomerTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCustomerTarget = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetRowAdminCard(
    customer: Customer,
    isSaving: Boolean,
    isWriteEnabled: Boolean,
    onEdit: () -> Unit,
    onQuickMarkInspectedToday: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_row_card_${customer.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = customer.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        CategoryBadge(customer.effectiveDlpdCategory)
                    }
                    val meta = listOfNotNull(
                        customer.no.takeIf { it.isNotBlank() }?.let { "#$it" },
                        customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" },
                        customer.tarifDayaSummary.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (customer.garduTiangSummary.isNotBlank()) {
                    DashboardMetaChip(customer.garduTiangSummary)
                }
                if (customer.merekKwh.isNotBlank() || customer.nomorKwh.isNotBlank()) {
                    val kwh = listOf(customer.merekKwh, customer.nomorKwh)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    DashboardMetaChip("KWH: $kwh", mono = true)
                }
                if (customer.subDlpd.isNotBlank()) {
                    DashboardMetaChip("Sub DLPD: ${customer.subDlpd}")
                }
                if (customer.tanggalTerakhirDiperiksa.isNotBlank()) {
                    DashboardMetaChip("Periksa: ${customer.tanggalTerakhirDiperiksa}", mono = true)
                }
                if (customer.hasValidCoordinates) {
                    DashboardMetaChip("Geotag: ${customer.geotagString}", mono = true)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onQuickMarkInspectedToday,
                    enabled = !isSaving,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_row_inspect_${customer.id}")
                ) {
                    Icon(Icons.Rounded.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Periksa Hari Ini", style = MaterialTheme.typography.labelMedium)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onEdit,
                        enabled = !isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_row_edit_${customer.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isWriteEnabled) "Update GSheet" else "Edit", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = !isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_row_delete_${customer.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Hapus ${customer.name}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardMetaChip(
    text: String,
    mono: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = if (mono) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AdminStatCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = containerColor,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun UserAccountCard(
    user: UserAccount,
    isSelf: Boolean,
    onToggleActive: () -> Unit,
    onEditUser: () -> Unit,
    onResetPassword: () -> Unit,
    onDelete: () -> Unit
) {
    val isAdminRole = user.role == UserRole.ADMIN
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("user_card_${user.username}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                UserAvatar(
                    fullName = user.fullName,
                    profilePhotoUri = user.profilePhotoUri,
                    isAdmin = isAdminRole,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = user.fullName + if (isSelf) " (Anda)" else "",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isAdminRole) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = user.role.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAdminRole) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = "@${user.username}" + if (!user.isActive) " • Nonaktif" else "",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Switch(
                    checked = user.isActive,
                    enabled = !isSelf,
                    onCheckedChange = { onToggleActive() },
                    modifier = Modifier.testTag("user_active_switch_${user.username}")
                )
            }

            if (!isSelf) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onEditUser,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("user_edit_button_${user.username}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }
                    TextButton(
                        onClick = onResetPassword,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Password")
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("user_delete_button_${user.username}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Hapus user ${user.fullName}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditUserDialog(
    user: UserAccount,
    onDismiss: () -> Unit,
    onSave: (fullName: String, role: UserRole, newPhotoUri: Uri?) -> Unit
) {
    var fullName by remember { mutableStateOf(user.fullName) }
    var selectedRole by remember { mutableStateOf(user.role) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedPhotoUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit User @${user.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(
                        fullName = fullName.ifBlank { user.fullName },
                        profilePhotoUri = pickedPhotoUri?.toString() ?: user.profilePhotoUri,
                        isAdmin = selectedRole == UserRole.ADMIN,
                        size = 48.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ubah Foto Profil")
                    }
                }
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nama Lengkap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Hak Akses",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRole == UserRole.VIEWER,
                        onClick = { selectedRole = UserRole.VIEWER },
                        label = { Text("Lihat Peta") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = selectedRole == UserRole.ADMIN,
                        onClick = { selectedRole = UserRole.ADMIN },
                        label = { Text("Admin Penuh") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                        )
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(fullName, selectedRole, pickedPhotoUri) }) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun AddUserDialog(
    onDismiss: () -> Unit,
    onCreate: (fullName: String, username: String, password: String, role: UserRole) -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var selectedRole by remember { mutableStateOf(UserRole.VIEWER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah User Baru") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nama Lengkap") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_user_fullname_input")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    placeholder = { Text("contoh: petugas_lapangan") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_user_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (min. 6 karakter)") },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Tampilkan password"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_user_password_input")
                )

                Text(
                    text = "Hak Akses",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRole == UserRole.VIEWER,
                        onClick = { selectedRole = UserRole.VIEWER },
                        label = { Text("Lihat Peta") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("role_chip_viewer")
                    )
                    FilterChip(
                        selected = selectedRole == UserRole.ADMIN,
                        onClick = { selectedRole = UserRole.ADMIN },
                        label = { Text("Admin Penuh") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier.testTag("role_chip_admin")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(fullName, username, password, selectedRole) },
                modifier = Modifier.testTag("add_user_confirm_button")
            ) {
                Text("Simpan User")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun ResetPasswordDialog(
    title: String,
    requireOldPassword: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (oldPassword: String, newPassword: String) -> Unit
) {
    var oldPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (requireOldPassword) {
                    OutlinedTextField(
                        value = oldPass,
                        onValueChange = { oldPass = it },
                        label = { Text("Password Lama") },
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text("Password Baru (min. 6 karakter)") },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPass = !showPass },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Tampilkan password"
                            )
                        }
                    },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(oldPass, newPass) }) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
