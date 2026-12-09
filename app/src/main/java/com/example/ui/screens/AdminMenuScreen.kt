package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.sql.OnlineSqlRepository
import com.example.model.Customer
import com.example.model.ToInspectionStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
import com.example.ui.components.CategoryBadge
import com.example.ui.components.InspectionStatusBadge
import com.example.ui.components.PhotoSourcePickerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.rememberPhotoPickerActions
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.LocationAndIntentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AdminDashboardTab(val label: String) {
    SQL_DATABASE("Database SQL"),
    INSPECTION_REPORT("Report TO"),
    USERS("User & Admin")
}

private enum class UserFilterOption(val label: String) {
    ALL("Semua"),
    ADMIN("Admin"),
    VIEWER("Lihat Peta")
}

private data class InspectorReportStat(
    val inspectorName: String,
    val totalCount: Int,
    val sudahPeriksaCount: Int,
    val tidakKetemuCount: Int,
    val alasanLainCount: Int
)

private data class DlpdReportStat(
    val dlpd: String,
    val inspectedCount: Int
)

private data class InspectionReportSummary(
    val totalCustomers: Int = 0,
    val completedCount: Int = 0,
    val pendingCount: Int = 0,
    val sudahPeriksaCount: Int = 0,
    val tidakKetemuCount: Int = 0,
    val alasanLainCount: Int = 0,
    val gpsCorrectedCount: Int = 0,
    val withPhotoCount: Int = 0,
    val perInspector: List<InspectorReportStat> = emptyList(),
    val perDlpd: List<DlpdReportStat> = emptyList(),
    val filteredInspected: List<Customer> = emptyList()
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminMenuScreen(
    uiState: CustomerUiState,
    onUpdateOwnProfilePhoto: (Uri) -> Unit,
    onCreateUser: (fullName: String, username: String, password: String, role: UserRole, onDone: () -> Unit) -> Unit,
    onUpdateUser: (target: UserAccount, fullName: String, role: UserRole, newPassword: String, newPhotoUri: Uri?, onDone: () -> Unit) -> Unit,
    onToggleUserActive: (UserAccount) -> Unit,
    onDeleteUser: (UserAccount) -> Unit,
    onSyncAllToSql: () -> Unit,
    onPullFromSql: () -> Unit,
    onExportSqlDump: (Uri) -> Unit,
    onExportGoogleSheetToSql: (sheetUrl: String, targetSqlUri: Uri, includeAccounts: Boolean, alsoSyncToOnlineDb: Boolean) -> Unit,
    onExportCsvFileToSql: (sourceCsvUri: Uri, targetSqlUri: Uri, includeAccounts: Boolean, alsoSyncToOnlineDb: Boolean) -> Unit,
    onExportAccountDb: (Uri) -> Unit,
    onExportInspectedCustomers: (Uri, Boolean) -> Unit = { _, _ -> },
    onShareInspectedReport: (Boolean) -> Unit = {},
    onUpdateSqlConfig: (endpointUrl: String, authToken: String, syncNow: Boolean, onDone: () -> Unit) -> Unit,
    onSaveGithubRepo: (String) -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onShareDatabaseFile: () -> Unit,
    onRefreshSync: () -> Unit,
    onAddCustomer: () -> Unit,
    onEditCustomer: (Customer) -> Unit,
    onQuickMarkInspectedToday: (Customer) -> Unit,
    onDeleteCustomer: (Customer) -> Unit,
    onOpenFullDatabaseSetup: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!uiState.isAdmin) {
        Box(
            modifier = modifier
                .fillMaxSize()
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
    var activeTab by remember { mutableStateOf(AdminDashboardTab.SQL_DATABASE) }
    var sheetSearchQuery by remember { mutableStateOf("") }
    var userSearchQuery by remember { mutableStateOf("") }
    var userFilter by remember { mutableStateOf(UserFilterOption.ALL) }
    var isEditingSqlEndpoint by remember { mutableStateOf(false) }
    var sqlUrlDraft by remember { mutableStateOf(uiState.sqlConfig.endpointUrl) }
    var sqlTokenDraft by remember { mutableStateOf(uiState.sqlConfig.authToken) }
    var showTokenPlain by remember { mutableStateOf(false) }

    var showCreateUserDialog by remember { mutableStateOf(false) }
    var editUserTarget by remember { mutableStateOf<UserAccount?>(null) }
    var deleteUserTarget by remember { mutableStateOf<UserAccount?>(null) }
    var deleteCustomerTarget by remember { mutableStateOf<Customer?>(null) }

    // Google Sheet -> .SQL converter states
    var gsheetUrlForSql by remember { mutableStateOf(uiState.config.displayDatabaseLink) }
    var includeAccountsInGsheetSql by remember { mutableStateOf(true) }
    var alsoSyncGsheetToOnlineDb by remember { mutableStateOf(false) }
    var pendingGsheetUrl by remember { mutableStateOf<String?>(null) }
    var pendingCsvUriForSql by remember { mutableStateOf<Uri?>(null) }

    // GitHub Auto-Update Repo draft
    var githubRepoDraft by remember(uiState.githubRepo) { mutableStateOf(uiState.githubRepo) }

    LaunchedEffect(uiState.sqlConfig.endpointUrl, uiState.sqlConfig.authToken, isEditingSqlEndpoint) {
        if (!isEditingSqlEndpoint) {
            sqlUrlDraft = uiState.sqlConfig.endpointUrl
            sqlTokenDraft = uiState.sqlConfig.authToken
        }
    }

    var showOwnAvatarSourceDialog by remember { mutableStateOf(false) }
    val ownAvatarActions = rememberPhotoPickerActions(cameraPrefix = "admin_avatar") { uri ->
        onUpdateOwnProfilePhoto(uri)
    }

    var reportSearchQuery by remember { mutableStateOf("") }
    var reportStatusFilter by remember { mutableStateOf<ToInspectionStatus?>(null) }
    var reportVisibleLimit by remember(reportSearchQuery, reportStatusFilter) { mutableIntStateOf(80) }
    var shareReportMenuExpanded by remember { mutableStateOf(false) }

    val exportInspectedExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.ms-excel")
    ) { uri ->
        if (uri != null) onExportInspectedCustomers(uri, true)
    }

    val exportInspectedCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) onExportInspectedCustomers(uri, false)
    }

    val exportAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) onExportAccountDb(uri)
    }

    val exportSqlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/sql")
    ) { uri ->
        if (uri != null) onExportSqlDump(uri)
    }

    val gsheetExportSqlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/sql")
    ) { uri ->
        val url = pendingGsheetUrl
        pendingGsheetUrl = null
        if (uri != null && !url.isNullOrBlank()) {
            onExportGoogleSheetToSql(url, uri, includeAccountsInGsheetSql, alsoSyncGsheetToOnlineDb)
        }
    }

    val csvCreateSqlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/sql")
    ) { uri ->
        val src = pendingCsvUriForSql
        pendingCsvUriForSql = null
        if (uri != null && src != null) {
            onExportCsvFileToSql(src, uri, includeAccountsInGsheetSql, alsoSyncGsheetToOnlineDb)
        }
    }

    val pickCsvForSqlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { sourceUri ->
        if (sourceUri != null) {
            pendingCsvUriForSql = sourceUri
            csvCreateSqlLauncher.launch("topcer_gsheet_export.sql")
        }
    }

    val reportSummary by produceState(
        initialValue = InspectionReportSummary(totalCustomers = uiState.allCustomers.size),
        key1 = uiState.allCustomers,
        key2 = reportSearchQuery,
        key3 = reportStatusFilter
    ) {
        value = withContext(Dispatchers.Default) {
            val all = uiState.allCustomers
            val inspected = all.filter { it.isToCompleted }
            var sudah = 0
            var tidakKetemu = 0
            var alasanLain = 0
            var gpsCorrected = 0
            var withPhoto = 0
            val inspectorCounts = HashMap<String, IntArray>() // [total, sudah, tdkKetemu, alasanLain]
            val dlpdCounts = HashMap<String, Int>()

            for (c in inspected) {
                val st = c.resolvedInspectionStatus
                when (st) {
                    ToInspectionStatus.SUDAH_PERIKSA -> sudah++
                    ToInspectionStatus.TIDAK_KETEMU -> tidakKetemu++
                    ToInspectionStatus.ALASAN_LAIN -> alasanLain++
                    else -> Unit
                }
                if (c.gpsCorrected) gpsCorrected++
                if (c.inspectionPhotoUrl.isNotBlank()) withPhoto++

                val inspector = c.inspectedBy.trim().ifBlank { "Belum Tercatat" }
                val arr = inspectorCounts.getOrPut(inspector) { IntArray(4) }
                arr[0]++
                when (st) {
                    ToInspectionStatus.SUDAH_PERIKSA -> arr[1]++
                    ToInspectionStatus.TIDAK_KETEMU -> arr[2]++
                    ToInspectionStatus.ALASAN_LAIN -> arr[3]++
                    else -> Unit
                }

                val dlpdKey = c.effectiveDlpdCategory.ifBlank { "Lainnya" }
                dlpdCounts[dlpdKey] = (dlpdCounts[dlpdKey] ?: 0) + 1
            }

            val q = reportSearchQuery.trim().lowercase(Locale.ROOT)
            val filtered = inspected.filter { c ->
                val matchesStatus = reportStatusFilter == null || c.resolvedInspectionStatus == reportStatusFilter
                val matchesQuery = q.isBlank() ||
                    c.name.lowercase(Locale.ROOT).contains(q) ||
                    c.idPelanggan.lowercase(Locale.ROOT).contains(q) ||
                    c.inspectedBy.lowercase(Locale.ROOT).contains(q) ||
                    c.inspectionReason.lowercase(Locale.ROOT).contains(q) ||
                    c.effectiveDlpdCategory.lowercase(Locale.ROOT).contains(q)
                matchesStatus && matchesQuery
            }.sortedByDescending { it.inspectedAtMs }

            InspectionReportSummary(
                totalCustomers = all.size,
                completedCount = inspected.size,
                pendingCount = (all.size - inspected.size).coerceAtLeast(0),
                sudahPeriksaCount = sudah,
                tidakKetemuCount = tidakKetemu,
                alasanLainCount = alasanLain,
                gpsCorrectedCount = gpsCorrected,
                withPhotoCount = withPhoto,
                perInspector = inspectorCounts.entries
                    .map { (name, arr) ->
                        InspectorReportStat(
                            inspectorName = name,
                            totalCount = arr[0],
                            sudahPeriksaCount = arr[1],
                            tidakKetemuCount = arr[2],
                            alasanLainCount = arr[3]
                        )
                    }
                    .sortedByDescending { it.totalCount },
                perDlpd = dlpdCounts.entries
                    .map { (dlpd, count) -> DlpdReportStat(dlpd, count) }
                    .sortedByDescending { it.inspectedCount },
                filteredInspected = filtered
            )
        }
    }

    val activeViewersCount = remember(uiState.users) {
        uiState.users.count { it.role == UserRole.VIEWER && it.isActive }
    }
    val adminCount = remember(uiState.users) {
        uiState.users.count { it.role == UserRole.ADMIN && it.isActive }
    }
    val dlpdIssueCount by produceState(initialValue = 0, key1 = uiState.allCustomers) {
        value = withContext(Dispatchers.Default) {
            uiState.allCustomers.count { c ->
                val cat = c.effectiveDlpdCategory.trim().lowercase()
                cat.isNotBlank() && cat != "normal" && cat != "aktif" && cat != "aman" && cat != "sesuai"
            }
        }
    }

    var dashboardRows by remember { mutableStateOf(uiState.allCustomers) }
    LaunchedEffect(uiState.allCustomers, sheetSearchQuery) {
        val q = sheetSearchQuery.trim().lowercase()
        if (q.isNotBlank()) delay(180L)
        dashboardRows = withContext(Dispatchers.Default) {
            if (q.isBlank()) {
                uiState.allCustomers
            } else {
                uiState.allCustomers.filter { c ->
                    c.name.lowercase().contains(q) ||
                        c.idPelanggan.lowercase().contains(q) ||
                        c.no.lowercase().contains(q) ||
                        c.gardu.lowercase().contains(q) ||
                        c.tiang.lowercase().contains(q) ||
                        c.effectiveDlpdCategory.lowercase().contains(q) ||
                        c.subDlpd.lowercase().contains(q) ||
                        c.address.lowercase().contains(q)
                }
            }
        }
    }

    var visibleRowLimit by remember(sheetSearchQuery) { mutableIntStateOf(100) }
    val visibleDashboardRows = remember(dashboardRows, visibleRowLimit) {
        if (dashboardRows.size <= visibleRowLimit) dashboardRows
        else dashboardRows.take(visibleRowLimit)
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
                            text = "Dasbor Admin • TOPCER v2.1",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Pusat kendali online P2TL ULP CICURUG untuk Database SQL, data TO, user & admin terdaftar.",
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
                                    text = "@${me?.username.orEmpty()} • Admin Online",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { showOwnAvatarSourceDialog = true },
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
                                onClick = onSyncAllToSql,
                                enabled = uiState.isNetworkOnline && uiState.sqlConfig.isConfigured && uiState.syncState !is SyncUiState.Loading,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_quick_sql_sync_button")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sinkron SQL", maxLines = 1)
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
                            label = "Data TO (${uiState.mappedCount} geotag)",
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
                            label = "$adminCount Admin • $activeViewersCount User (${uiState.onlineUsersCount} online)",
                            modifier = Modifier.weight(1f)
                        )
                        AdminStatCard(
                            icon = Icons.Rounded.CloudDone,
                            value = if (uiState.sqlConfig.isConfigured) "SQL+Cloud" else "Online",
                            label = if (uiState.isNetworkOnline) "Jaringan Aktif" else "Offline",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Segmented Switcher between Online SQL Database, Inspection Report TO, & User/Admin Management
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
                                        imageVector = when (tab) {
                                            AdminDashboardTab.SQL_DATABASE -> Icons.Rounded.Storage
                                            AdminDashboardTab.INSPECTION_REPORT -> Icons.Rounded.Assessment
                                            AdminDashboardTab.USERS -> Icons.Rounded.People
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            modifier = Modifier.testTag(
                                when (tab) {
                                    AdminDashboardTab.SQL_DATABASE -> "dashboard_tab_sql"
                                    AdminDashboardTab.INSPECTION_REPORT -> "dashboard_tab_report"
                                    AdminDashboardTab.USERS -> "dashboard_tab_users"
                                }
                            )
                        ) {
                            Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (activeTab == AdminDashboardTab.SQL_DATABASE) {
                // Online SQL Endpoint & Fixed Backup File Card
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
                                            text = "Database Online & SQL",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "${uiState.customerDbFileName} • ${OnlineSqlRepository.SQL_DUMP_FILE_NAME}",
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
                                        contentDescription = "Pengaturan Database & Skema SQL"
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
                                    Text("Bagikan .CSV", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { exportSqlLauncher.launch(OnlineSqlRepository.SQL_DUMP_FILE_NAME) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_export_sql_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ekspor .SQL", maxLines = 1)
                                }
                            }

                            if (uiState.sqlConfig.isConfigured) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onSyncAllToSql,
                                        enabled = uiState.isNetworkOnline && uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_push_sql_button")
                                    ) {
                                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Sinkron SQL", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onPullFromSql,
                                        enabled = uiState.isNetworkOnline && uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_pull_sql_button")
                                    ) {
                                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Tarik SQL", maxLines = 1)
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onRefreshSync,
                                    enabled = uiState.isNetworkOnline && uiState.syncState !is SyncUiState.Loading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Segarkan Sinkronisasi Online")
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
                                        imageVector = Icons.Rounded.Storage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Koneksi Server SQL Online",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                if (!isEditingSqlEndpoint) {
                                    FilledTonalButton(
                                        onClick = {
                                            sqlUrlDraft = uiState.sqlConfig.endpointUrl
                                            sqlTokenDraft = uiState.sqlConfig.authToken
                                            isEditingSqlEndpoint = true
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("dashboard_edit_sql_button")
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Atur SQL")
                                    }
                                }
                            }

                            if (!isEditingSqlEndpoint) {
                                DatabaseLinkReadOnlyBox(
                                    label = "Endpoint SQL Online (admins, users, customers)",
                                    url = uiState.sqlConfig.endpointUrl,
                                    emptyText = "Belum dihubungkan ke server SQL eksternal. Gunakan 'Atur SQL' untuk menyambungkan URL LibSQL/Turso atau ekspor file .SQL.",
                                    onCopy = {
                                        LocationAndIntentHelper.copyToClipboard(
                                            context,
                                            "Endpoint SQL Online",
                                            uiState.sqlConfig.endpointUrl
                                        )
                                    },
                                    onOpen = {
                                        val normalized = uiState.sqlConfig.endpointUrl
                                            .replaceFirst("libsql://", "https://", ignoreCase = true)
                                        LocationAndIntentHelper.openUrlInBrowser(context, normalized)
                                    },
                                    copyTag = "dashboard_copy_sql_url_button",
                                    openTag = "dashboard_open_sql_url_button"
                                )
                            } else {
                                OutlinedTextField(
                                    value = sqlUrlDraft,
                                    onValueChange = { sqlUrlDraft = it },
                                    label = { Text("URL SQL Online (https://...turso.io atau libsql://...)") },
                                    placeholder = { Text("https://topcer-p2tl.turso.io") },
                                    singleLine = true,
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                                if (!clipText.isNullOrBlank()) {
                                                    sqlUrlDraft = clipText.trim()
                                                }
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Tempel URL SQL Online")
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_sql_url_input")
                                )

                                OutlinedTextField(
                                    value = sqlTokenDraft,
                                    onValueChange = { sqlTokenDraft = it },
                                    label = { Text("Auth Token SQL Online") },
                                    singleLine = true,
                                    visualTransformation = if (showTokenPlain) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showTokenPlain = !showTokenPlain },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = if (showTokenPlain) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = "Tampilkan / sembunyikan token"
                                            )
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_sql_token_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            isEditingSqlEndpoint = false
                                            sqlUrlDraft = uiState.sqlConfig.endpointUrl
                                            sqlTokenDraft = uiState.sqlConfig.authToken
                                        },
                                        enabled = uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text("Batal")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onUpdateSqlConfig(sqlUrlDraft, sqlTokenDraft, false) {
                                                isEditingSqlEndpoint = false
                                            }
                                        },
                                        enabled = uiState.syncState !is SyncUiState.Loading,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text("Simpan")
                                    }
                                }

                                Button(
                                    onClick = {
                                        onUpdateSqlConfig(sqlUrlDraft, sqlTokenDraft, true) {
                                            isEditingSqlEndpoint = false
                                        }
                                    },
                                    enabled = uiState.isNetworkOnline &&
                                        uiState.syncState !is SyncUiState.Loading &&
                                        sqlUrlDraft.isNotBlank() &&
                                        sqlTokenDraft.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_sql_sync_save_button")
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
                                        Text("Simpan & Sinkronkan ke SQL")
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

                // GitHub Auto-Update & Indonesian Changelog Configuration Card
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Auto-Update GitHub & Changelog",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Setiap rilis APK baru di GitHub akan memicu notifikasi pembaruan & changelog Bahasa Indonesia ke seluruh petugas.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = githubRepoDraft,
                                onValueChange = { githubRepoDraft = it },
                                label = { Text("Repositori GitHub (owner/repo atau URL)") },
                                placeholder = { Text("contoh: p2tl-cicurug/topcer-app") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_github_repo_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onSaveGithubRepo(githubRepoDraft) },
                                    enabled = uiState.isNetworkOnline && !uiState.isCheckingAppUpdate,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_save_github_repo_button")
                                ) {
                                    Text("Simpan ke Turso", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onCheckAppUpdate,
                                    enabled = uiState.isNetworkOnline && !uiState.isCheckingAppUpdate,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_check_github_update_button")
                                ) {
                                    if (uiState.isCheckingAppUpdate) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Memeriksa…", maxLines = 1)
                                    } else {
                                        Text("Cek Update GitHub", maxLines = 1)
                                    }
                                }
                            }

                            if (uiState.lastAppUpdateCheckMs > 0L) {
                                Text(
                                    text = "Terakhir cek GitHub: ${LocationAndIntentHelper.formatTimestamp(uiState.lastAppUpdateCheckMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Dedicated Google Sheet -> .SQL Export Converter Card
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.TableChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Konverter Google Sheet → File .SQL",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Ekspor data TO dari link Google Sheet atau file CSV menjadi skrip .SQL siap impor (mendukung hingga 100.000 data).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = gsheetUrlForSql,
                                onValueChange = { gsheetUrlForSql = it },
                                label = { Text("Link Google Sheet (publik / CSV)") },
                                placeholder = { Text("https://docs.google.com/spreadsheets/d/...") },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                            if (!clipText.isNullOrBlank()) {
                                                gsheetUrlForSql = clipText.trim()
                                            }
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Tempel Link Google Sheet")
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_gsheet_to_sql_url_input")
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = includeAccountsInGsheetSql,
                                    onCheckedChange = { includeAccountsInGsheetSql = it }
                                )
                                Text(
                                    text = "Sertakan tabel admins & users terdaftar",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = alsoSyncGsheetToOnlineDb,
                                    onCheckedChange = { alsoSyncGsheetToOnlineDb = it }
                                )
                                Text(
                                    text = "Sekaligus sinkronkan hasil ke Database Online & SQL",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Button(
                                onClick = {
                                    pendingGsheetUrl = gsheetUrlForSql.trim()
                                    gsheetExportSqlLauncher.launch("topcer_gsheet_export.sql")
                                },
                                enabled = gsheetUrlForSql.isNotBlank() &&
                                    uiState.isNetworkOnline &&
                                    !uiState.isConvertingGsheetToSql,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_convert_gsheet_link_sql_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ekspor Link Google Sheet → .SQL")
                            }

                            OutlinedButton(
                                onClick = {
                                    pickCsvForSqlLauncher.launch(
                                        arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                                    )
                                },
                                enabled = !uiState.isConvertingGsheetToSql,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_convert_csv_to_sql_button")
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Konversi File CSV Google Sheet → .SQL")
                            }

                            if (uiState.isConvertingGsheetToSql) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            if (uiState.gsheetToSqlStatus.isNotBlank()) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = uiState.gsheetToSqlStatus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.isLoadingLargeDataset) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = uiState.datasetLoadProgress.ifBlank { "Memproses dataset pelanggan skala besar…" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                            enabled = uiState.isNetworkOnline,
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

                if (dashboardRows.isEmpty()) {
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
                                        "Belum ada baris pelanggan TO"
                                    } else {
                                        "Tidak ada baris cocok dengan pencarian"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Tambahkan data TO baru, impor file .CSV, atau tarik data dari server Database SQL Online.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = visibleDashboardRows,
                        key = { "dash-row-${it.id}" }
                    ) { customer ->
                        CustomerAdminRowCard(
                            customer = customer,
                            isSaving = uiState.isSavingMutation,
                            isOnline = uiState.isNetworkOnline,
                            onEdit = { onEditCustomer(customer) },
                            onQuickMarkInspectedToday = { onQuickMarkInspectedToday(customer) },
                            onDelete = { deleteCustomerTarget = customer }
                        )
                    }

                    if (visibleDashboardRows.size < dashboardRows.size) {
                        item(key = "admin_load_more_rows_footer") {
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
                                        text = "Menampilkan ${visibleDashboardRows.size} dari ${dashboardRows.size} baris data TO",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            visibleRowLimit = (visibleRowLimit + 100)
                                                .coerceAtMost(dashboardRows.size)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Muat +100 Baris Lagi")
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeTab == AdminDashboardTab.INSPECTION_REPORT) {
                // Report & Export of Inspected Customers
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Assessment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Report Rincian TO Terperiksa",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Rekap jumlah pelanggan sudah diperiksa beserta rincian petugas, DLPD, foto, dan ekspor Excel / CSV.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            val progressPct = if (reportSummary.totalCustomers > 0) {
                                (reportSummary.completedCount * 100.0) / reportSummary.totalCustomers
                            } else 0.0
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${reportSummary.completedCount} / ${reportSummary.totalCustomers} Pelanggan Terperiksa",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.1f%%", progressPct),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = Color(0xFF15803D)
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = {
                                        if (reportSummary.totalCustomers > 0) {
                                            (reportSummary.completedCount.toFloat() / reportSummary.totalCustomers).coerceIn(0f, 1f)
                                        } else 0f
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportMetricTile(
                                    label = "Sudah Periksa",
                                    value = reportSummary.sudahPeriksaCount.toString(),
                                    accentColor = Color(0xFF15803D),
                                    modifier = Modifier.weight(1f)
                                )
                                ReportMetricTile(
                                    label = "Tidak Ketemu",
                                    value = reportSummary.tidakKetemuCount.toString(),
                                    accentColor = Color(0xFFD97706),
                                    modifier = Modifier.weight(1f)
                                )
                                ReportMetricTile(
                                    label = "Alasan Lain",
                                    value = reportSummary.alasanLainCount.toString(),
                                    accentColor = Color(0xFF2563EB),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportMetricTile(
                                    label = "Belum Diperiksa",
                                    value = reportSummary.pendingCount.toString(),
                                    accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportMetricTile(
                                    label = "Foto Hasil",
                                    value = reportSummary.withPhotoCount.toString(),
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportMetricTile(
                                    label = "Koreksi GPS",
                                    value = reportSummary.gpsCorrectedCount.toString(),
                                    accentColor = Color(0xFF7C3AED),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            val dateStamp = remember {
                                SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        exportInspectedExcelLauncher.launch("report_to_terperiksa_$dateStamp.xls")
                                    },
                                    enabled = reportSummary.completedCount > 0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("report_export_excel_button")
                                ) {
                                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ekspor Excel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        exportInspectedCsvLauncher.launch("report_to_terperiksa_$dateStamp.csv")
                                    },
                                    enabled = reportSummary.completedCount > 0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("report_export_csv_button")
                                ) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ekspor CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                FilledTonalButton(
                                    onClick = { shareReportMenuExpanded = true },
                                    enabled = reportSummary.completedCount > 0,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("report_share_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Bagikan Laporan (Excel / CSV)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DropdownMenu(
                                    expanded = shareReportMenuExpanded,
                                    onDismissRequest = { shareReportMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Bagikan sebagai Excel (.xls)") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.TableChart, contentDescription = null)
                                        },
                                        onClick = {
                                            shareReportMenuExpanded = false
                                            onShareInspectedReport(true)
                                        },
                                        modifier = Modifier.testTag("report_share_excel_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Bagikan sebagai CSV (.csv)") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Description, contentDescription = null)
                                        },
                                        onClick = {
                                            shareReportMenuExpanded = false
                                            onShareInspectedReport(false)
                                        },
                                        modifier = Modifier.testTag("report_share_csv_item")
                                    )
                                }
                            }

                            Text(
                                text = "File ekspor & bagikan sudah memuat Rekap Total TO (${reportSummary.totalCustomers}), Total Diperiksa (${reportSummary.completedCount}), dan rincian Kriteria Periksa.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (reportSummary.perInspector.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Rincian Jumlah Per Petugas (${reportSummary.perInspector.size} petugas)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                reportSummary.perInspector.forEach { stat ->
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stat.inspectorName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Sudah: ${stat.sudahPeriksaCount} • Tdk Ketemu: ${stat.tidakKetemuCount} • Lain: ${stat.alasanLainCount}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "${stat.totalCount} TO",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (reportSummary.perDlpd.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Rincian Pelanggan Terperiksa Per DLPD",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    reportSummary.perDlpd.forEach { d ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = d.dlpd,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${d.inspectedCount}",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = reportSearchQuery,
                            onValueChange = { reportSearchQuery = it },
                            placeholder = { Text("Cari nama, IDPEL, petugas, alasan pemeriksaan…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_search_input")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = reportStatusFilter == null,
                                onClick = { reportStatusFilter = null },
                                label = { Text("Semua (${reportSummary.completedCount})") }
                            )
                            listOf(
                                ToInspectionStatus.SUDAH_PERIKSA to reportSummary.sudahPeriksaCount,
                                ToInspectionStatus.TIDAK_KETEMU to reportSummary.tidakKetemuCount,
                                ToInspectionStatus.ALASAN_LAIN to reportSummary.alasanLainCount
                            ).forEach { (st, cnt) ->
                                FilterChip(
                                    selected = reportStatusFilter == st,
                                    onClick = { reportStatusFilter = if (reportStatusFilter == st) null else st },
                                    label = { Text("${st.label} ($cnt)") }
                                )
                            }
                        }
                    }
                }

                val visibleReportRows = reportSummary.filteredInspected.take(reportVisibleLimit)
                if (visibleReportRows.isEmpty()) {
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
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Belum ada data TO terperiksa yang cocok",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Tandai pelanggan dari Peta atau Daftar Pelanggan sebagai Sudah Periksa / Tidak Ketemu / Alasan Lain untuk melihat rincian di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = visibleReportRows,
                        key = { "report-row-${it.id}" }
                    ) { customer ->
                        InspectedReportCustomerCard(
                            customer = customer,
                            onEdit = { onEditCustomer(customer) }
                        )
                    }
                    if (visibleReportRows.size < reportSummary.filteredInspected.size) {
                        item(key = "report_load_more") {
                            OutlinedButton(
                                onClick = { reportVisibleLimit += 80 },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Muat +80 Data Terperiksa (${visibleReportRows.size}/${reportSummary.filteredInspected.size})")
                            }
                        }
                    }
                }
            } else {
                // User & Admin Management Tab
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
                                    text = "Manajemen User & Admin Terdaftar",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Akun User hanya dapat dibuat oleh Admin. Setiap akun User & Admin langsung tersimpan ke tabel SQL 'users' & 'admins' untuk login username & password.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = { showCreateUserDialog = true },
                                enabled = uiState.isNetworkOnline,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_add_user_button")
                            ) {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Buat Akun User / Admin Baru")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSyncAllToSql,
                                    enabled = uiState.isNetworkOnline && uiState.sqlConfig.isConfigured && !uiState.isSavingMutation,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_sync_users_sql_button")
                                ) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sinkron ke SQL", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { exportSqlLauncher.launch(OnlineSqlRepository.SQL_DUMP_FILE_NAME) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_export_sql_users_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ekspor .SQL", maxLines = 1)
                                }
                            }

                            OutlinedButton(
                                onClick = { exportAccountLauncher.launch("topcer_accounts_database.csv") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("admin_export_accounts_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ekspor Daftar User & Admin (.CSV)")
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
                            placeholder = { Text("Cari nama atau handle user…") },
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

                // Registered User & Admin List
                items(
                    items = filteredUsers,
                    key = { it.id }
                ) { user ->
                    val isSelf = user.id == uiState.currentUser?.id
                    val isOnline = uiState.onlineUserIds.contains(user.id)
                    UserAccountCard(
                        user = user,
                        isSelf = isSelf,
                        isOnline = isOnline,
                        isNetworkOnline = uiState.isNetworkOnline,
                        onToggleActive = { onToggleUserActive(user) },
                        onEditUser = { editUserTarget = user },
                        onDelete = { deleteUserTarget = user }
                    )
                }
            }
        }
    }

    if (showOwnAvatarSourceDialog) {
        PhotoSourcePickerDialog(
            title = "Ubah Foto Profil Admin",
            onDismiss = { showOwnAvatarSourceDialog = false },
            onCamera = ownAvatarActions.captureFromCamera,
            onGallery = ownAvatarActions.pickFromGallery
        )
    }

    if (showCreateUserDialog) {
        CreateUserAccountDialog(
            isSaving = uiState.isSavingMutation,
            onDismiss = { showCreateUserDialog = false },
            onCreate = { fullName, username, password, role ->
                onCreateUser(fullName, username, password, role) {
                    showCreateUserDialog = false
                }
            }
        )
    }

    editUserTarget?.let { target ->
        EditUserDialog(
            user = target,
            onDismiss = { editUserTarget = null },
            onSave = { newName, newRole, newPassword, newPhotoUri ->
                onUpdateUser(target, newName, newRole, newPassword, newPhotoUri) {
                    editUserTarget = null
                }
            }
        )
    }

    deleteUserTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteUserTarget = null },
            title = { Text("Hapus User?") },
            text = { Text("Akun '${target.fullName}' (@${target.username}) akan dihapus dari Database Online & tabel SQL.") },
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
            title = { Text("Hapus Data TO?") },
            text = {
                Text(
                    "Data '${target.name}'" +
                        (if (target.idPelanggan.isNotBlank()) " (IDPEL ${target.idPelanggan})" else "") +
                        " akan dihapus dari Database Online & tabel SQL."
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
private fun CustomerAdminRowCard(
    customer: Customer,
    isSaving: Boolean,
    isOnline: Boolean,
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
                    enabled = isOnline && !isSaving,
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
                        enabled = isOnline && !isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_row_edit_${customer.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = isOnline && !isSaving,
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
    isOnline: Boolean,
    isNetworkOnline: Boolean,
    onToggleActive: () -> Unit,
    onEditUser: () -> Unit,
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
                        text = "@${user.username}" +
                            (if (isOnline) " • Online" else " • Offline") +
                            (if (!user.isActive) " • Nonaktif" else ""),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (isOnline) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Switch(
                    checked = user.isActive,
                    enabled = isNetworkOnline && !isSelf,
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
                        enabled = isNetworkOnline,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("user_edit_button_${user.username}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit / Promosi")
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = isNetworkOnline,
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
    onSave: (fullName: String, role: UserRole, newPassword: String, newPhotoUri: Uri?) -> Unit
) {
    var fullName by remember { mutableStateOf(user.fullName) }
    var selectedRole by remember { mutableStateOf(user.role) }
    var newPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var showPhotoSourceDialog by remember { mutableStateOf(false) }

    val photoActions = rememberPhotoPickerActions(cameraPrefix = "user_${user.id}") { uri ->
        pickedPhotoUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit User @${user.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    UserAvatar(
                        fullName = fullName.ifBlank { user.fullName },
                        profilePhotoUri = pickedPhotoUri?.toString() ?: user.profilePhotoUri,
                        isAdmin = selectedRole == UserRole.ADMIN,
                        size = 48.dp
                    )
                    OutlinedButton(
                        onClick = { showPhotoSourceDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("edit_user_photo_button")
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ubah Foto", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nama Lengkap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Reset Password Baru (Opsional)") },
                    placeholder = { Text("Kosongkan jika tidak diubah") },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Sembunyikan" else "Tampilkan"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Hak Akses (Tersinkron ke Tabel SQL admins/users)",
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
            Button(onClick = { onSave(fullName, selectedRole, newPassword, pickedPhotoUri) }) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )

    if (showPhotoSourceDialog) {
        PhotoSourcePickerDialog(
            title = "Ubah Foto @${user.username}",
            onDismiss = { showPhotoSourceDialog = false },
            onCamera = photoActions.captureFromCamera,
            onGallery = photoActions.pickFromGallery
        )
    }
}

@Composable
private fun CreateUserAccountDialog(
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreate: (fullName: String, username: String, password: String, role: UserRole) -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var selectedRole by remember { mutableStateOf(UserRole.VIEWER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buat Akun User / Admin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Hanya Admin yang dapat membuat akun User. Akun langsung tersimpan di Database SQL Online agar pengguna bisa login menggunakan username & password.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nama Lengkap") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_user_fullname_input")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.replace(" ", "") },
                    label = { Text("Username") },
                    placeholder = { Text("petugas_cicurug1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_user_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (min. 6 karakter)") },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Sembunyikan" else "Tampilkan"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_user_password_input")
                )
                Text(
                    text = "Peran Akun",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRole == UserRole.VIEWER,
                        onClick = { selectedRole = UserRole.VIEWER },
                        label = { Text("User (Peta & Chat)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = selectedRole == UserRole.ADMIN,
                        onClick = { selectedRole = UserRole.ADMIN },
                        label = { Text("Admin") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                        )
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && fullName.isNotBlank() && username.isNotBlank() && password.length >= 6,
                onClick = { onCreate(fullName, username, password, selectedRole) },
                modifier = Modifier.testTag("create_user_confirm_button")
            ) {
                Text("Buat Akun")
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
private fun ReportMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = accentColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                fontWeight = FontWeight.Bold,
                color = accentColor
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InspectedReportCustomerCard(
    customer: Customer,
    onEdit: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_customer_card_${customer.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = customer.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" },
                            customer.tarifDayaSummary.takeIf { it.isNotBlank() },
                            customer.effectiveDlpdCategory.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                InspectionStatusBadge(status = customer.resolvedInspectionStatus)
            }

            if (customer.inspectionReason.isNotBlank()) {
                Text(
                    text = "Catatan: ${customer.inspectionReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (customer.inspectedBy.isNotBlank()) {
                    DashboardMetaChip("Petugas: ${customer.inspectedBy}")
                }
                val timeLabel = when {
                    customer.inspectedAtMs > 0L -> LocationAndIntentHelper.formatTimestamp(customer.inspectedAtMs)
                    customer.tanggalTerakhirDiperiksa.isNotBlank() -> customer.tanggalTerakhirDiperiksa
                    else -> ""
                }
                if (timeLabel.isNotBlank()) {
                    DashboardMetaChip(timeLabel, mono = true)
                }
                if (customer.inspectionPhotoUrl.isNotBlank()) {
                    DashboardMetaChip("Foto Hasil ✓")
                }
                if (customer.gpsCorrected) {
                    DashboardMetaChip("GPS Dikoreksi ✓")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Ubah Data")
                }
            }
        }
    }
}
