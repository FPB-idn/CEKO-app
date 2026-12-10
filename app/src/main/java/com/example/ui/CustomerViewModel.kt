package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.gsheet.CsvParser
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.data.local.AccountDatabaseFileStore
import com.example.data.local.AppUpdateLocalPrefs
import com.example.data.local.AuthPreferencesStore
import com.example.data.local.ChatCommunityStore
import com.example.data.local.CustomerDatabaseFileStore
import com.example.data.local.CustomerPendingSyncStore
import com.example.data.local.OnlineSqlConfig
import com.example.data.local.PendingCustomerMutation
import com.example.data.local.PendingMutationType
import com.example.data.local.SheetPreferencesStore
import com.example.data.local.SqlDatabasePreferencesStore
import com.example.data.sql.OnlineSqlRepository
import com.example.data.sql.SqlUserRecord
import com.example.data.update.GitHubReleaseInfo
import com.example.data.update.GitHubUpdateChecker
import com.example.model.AuthSession
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.CustomerSortOption
import com.example.model.SheetConfig
import com.example.model.SheetDiagnostics
import com.example.model.ToInspectionStatus
import com.example.model.ToNotificationEvent
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.FileAttachmentHelper
import com.example.util.ImageStorageHelper
import com.example.util.LocationAndIntentHelper
import com.example.util.NetworkMonitor
import com.example.util.PasswordHasher
import com.example.util.ToNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface SyncUiState {
    data object Idle : SyncUiState
    data object Loading : SyncUiState
    data class Success(val message: String) : SyncUiState
    data class Error(val message: String) : SyncUiState
}

data class CustomerUiState(
    val isNetworkOnline: Boolean = true,
    val isAuthInitialized: Boolean = false,
    val activeWorkspaceId: String = DEFAULT_WORKSPACE_ID,
    val currentUser: UserAccount? = null,
    val hasAnyAdmin: Boolean = false,
    val users: List<UserAccount> = emptyList(),
    val onlineUserIds: Set<String> = emptySet(),
    val sqlConfig: OnlineSqlConfig = OnlineSqlConfig(),
    val customerDbFileName: String = CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME,
    val chatMessages: List<ChatMessage> = emptyList(),
    val chatConfig: ChatCommunityState = ChatCommunityState(),
    val unreadChatCount: Int = 0,
    val toNotifications: List<ToNotificationEvent> = emptyList(),
    val authError: String? = null,
    val isAuthLoading: Boolean = false,
    val config: SheetConfig = SheetConfig(),
    val allCustomers: List<Customer> = emptyList(),
    val filteredCustomers: List<Customer> = emptyList(),
    val categories: List<String> = listOf("Semua"),
    val searchQuery: String = "",
    val selectedCategory: String = "Semua",
    val statusFilter: String = "Semua",
    val sortOption: CustomerSortOption = CustomerSortOption.NAME_ASC,
    val userLocation: Pair<Double, Double>? = null,
    val selectedCustomer: Customer? = null,
    val focusedMapCustomerId: String? = null,
    val syncState: SyncUiState = SyncUiState.Idle,
    val isSavingMutation: Boolean = false,
    val isInitialCustomersLoading: Boolean = false,
    val isLoadingLargeDataset: Boolean = false,
    val datasetLoadProgress: String = "",
    val datasetLoadFraction: Float? = null,
    val isConvertingGsheetToSql: Boolean = false,
    val gsheetToSqlStatus: String = "",
    val mappedCustomersCount: Int = 0,
    val completedCustomersCount: Int = 0,
    val githubRepo: String = "",
    val availableAppUpdate: GitHubReleaseInfo? = null,
    val showAppUpdateDialog: Boolean = false,
    val isCheckingAppUpdate: Boolean = false,
    val lastAppUpdateCheckMs: Long = 0L,
    val pendingUploadCount: Int = 0,
    val pendingSyncError: String? = null,
    val snackbarMessage: String? = null
) {
    val mappedCount: Int get() = mappedCustomersCount
    val completedCount: Int get() = completedCustomersCount
    val pendingCount: Int get() = (allCustomers.size - completedCustomersCount).coerceAtLeast(0)
    val isAdmin: Boolean get() = currentUser?.role == UserRole.ADMIN
    val activeUsers: List<UserAccount> get() = users.filter { it.isActive }
    val totalActiveUsersCount: Int get() = activeUsers.size
    val onlineUsers: List<UserAccount> get() = activeUsers.filter { onlineUserIds.contains(it.id) }
    val onlineUsersCount: Int get() = onlineUsers.size
    val onlineAdminsCount: Int get() = onlineUsers.count { it.role == UserRole.ADMIN }
    val totalAdminsCount: Int get() = activeUsers.count { it.role == UserRole.ADMIN }
    val unreadToNotificationCount: Int get() = toNotifications.count { !it.isRead }

    companion object {
        const val DEFAULT_WORKSPACE_ID = "ulp_cicurug"

        fun formatShortAppVersion(versionName: String = BuildConfig.VERSION_NAME): String {
            val parts = versionName.trim().removePrefix("v").split('.').filter { it.isNotBlank() }
            return when {
                parts.size >= 2 -> "${parts[0]}.${parts[1]}"
                parts.size == 1 -> parts[0]
                else -> versionName
            }
        }

        val appTitleWithVersion: String
            get() = "TOPCER v${formatShortAppVersion()}"
    }
}

private data class FilterCriteria(
    val searchQuery: String,
    val selectedCategory: String,
    val statusFilter: String,
    val sortOption: CustomerSortOption,
    val userLocation: Pair<Double, Double>?
)

private data class RawCustomerSummary(
    val categories: List<String> = listOf("Semua"),
    val mappedCount: Int = 0,
    val completedCount: Int = 0
)

private data class ProcessedCustomerData(
    val allCustomers: List<Customer> = emptyList(),
    val filteredCustomers: List<Customer> = emptyList(),
    val categories: List<String> = listOf("Semua"),
    val mappedCount: Int = 0,
    val completedCount: Int = 0
)

private data class TransientUiState(
    val isAuthInitialized: Boolean = false,
    val loggedInUserId: String? = null,
    val presenceNowMs: Long = System.currentTimeMillis(),
    val unreadChatCount: Int = 0,
    val authError: String? = null,
    val isAuthLoading: Boolean = false,
    val selectedCustomer: Customer? = null,
    val focusedMapCustomerId: String? = null,
    val syncState: SyncUiState = SyncUiState.Idle,
    val isSavingMutation: Boolean = false,
    val isInitialCustomersLoading: Boolean = false,
    val isLoadingLargeDataset: Boolean = false,
    val datasetLoadProgress: String = "",
    val datasetLoadFraction: Float? = null,
    val isConvertingGsheetToSql: Boolean = false,
    val gsheetToSqlStatus: String = "",
    val availableAppUpdate: GitHubReleaseInfo? = null,
    val showAppUpdateDialog: Boolean = false,
    val isCheckingAppUpdate: Boolean = false,
    val snackbarMessage: String? = null
)

private data class AccountAndChatBundle(
    val users: List<UserAccount>,
    val chatMessages: List<ChatMessage>,
    val chatConfig: ChatCommunityState,
    val notifications: List<ToNotificationEvent>,
    val pendingMutations: List<PendingCustomerMutation> = emptyList()
)

private data class CombinedAuxInputs(
    val filters: FilterCriteria,
    val transient: TransientUiState,
    val isNetworkOnline: Boolean,
    val sqlConfig: OnlineSqlConfig,
    val updatePrefs: AppUpdateLocalPrefs
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class CustomerViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val networkMonitor = NetworkMonitor(application.applicationContext)
    private val sqlRepo = OnlineSqlRepository()
    private val gsheetRepo = GoogleSheetsRepository(application.applicationContext)
    private val updateChecker = GitHubUpdateChecker()
    private val sqlPrefsStore = SqlDatabasePreferencesStore(application.applicationContext)
    private val authStore = AuthPreferencesStore(application.applicationContext)
    private val accountDbStore = AccountDatabaseFileStore(application.applicationContext)
    private val sheetStore = SheetPreferencesStore(application.applicationContext)
    private val customerDbFileStore = CustomerDatabaseFileStore(application.applicationContext)
    private val pendingSyncStore = CustomerPendingSyncStore(application.applicationContext)
    private val chatStore = ChatCommunityStore(application.applicationContext)

    private val rawCustomersState = MutableStateFlow<List<Customer>>(emptyList())
    private val filterCriteria = MutableStateFlow(
        FilterCriteria(
            searchQuery = "",
            selectedCategory = "Semua",
            statusFilter = "Semua",
            sortOption = CustomerSortOption.NAME_ASC,
            userLocation = null
        )
    )
    private val transientState = MutableStateFlow(TransientUiState())

    private var hasObservedFirstCustomerSnapshot = false
    private var lastObservedCustomerIds: Set<String> = emptySet()
    private var isChatScreenVisible = false
    private var hasInitializedChatBaseline = false
    private var observedChatMessageIds: Set<String> = emptySet()
    private var observedAdminNotifIds: Set<String> = emptySet()
    private var bootstrapJob: Job? = null
    private var preLoginSyncJob: Job? = null
    private var persistCustomersJob: Job? = null
    private val customerSyncMutex = Mutex()
    private val pendingFlushMutex = Mutex()
    @Volatile
    private var hasSyncedSqlOnStartup = false
    @Volatile
    private var lastCustomerDeltaSyncMs = 0L
    @Volatile
    private var lastGpsPushMs = 0L
    @Volatile
    private var lastPushedGpsCoords: Pair<Double, Double>? = null
    @Volatile
    private var cachedDefaultSortInputRef: List<Customer>? = null
    @Volatile
    private var cachedDefaultSortOutput: List<Customer> = emptyList()
    @Volatile
    private var lastPresenceTickUiMs: Long = 0L
    @Volatile
    private var lastForegroundSyncMs: Long = System.currentTimeMillis()

    private val rawCustomerSummaryFlow: Flow<RawCustomerSummary> = rawCustomersState
        .map { customers ->
            val dlpdSet = LinkedHashSet<String>()
            var mapped = 0
            var completed = 0
            for (c in customers) {
                val cat = c.effectiveDlpdCategory.trim()
                if (cat.isNotBlank()) dlpdSet.add(cat)
                if (c.hasValidCoordinates) mapped++
                if (c.isToCompleted) completed++
            }
            val categories = ArrayList<String>(dlpdSet.size + 1).apply {
                add("Semua")
                addAll(dlpdSet.sorted())
            }
            RawCustomerSummary(
                categories = categories,
                mappedCount = mapped,
                completedCount = completed
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private val debouncedFiltersFlow: Flow<FilterCriteria> = combine(
        filterCriteria.map { it.searchQuery }.debounce(200L).distinctUntilChanged(),
        filterCriteria.map { Triple(it.selectedCategory, it.statusFilter, it.sortOption) }.distinctUntilChanged(),
        filterCriteria.map { if (it.sortOption == CustomerSortOption.NEAREST) it.userLocation else null }.distinctUntilChanged()
    ) { debouncedQuery, catStatusSort, nearestLoc ->
        FilterCriteria(
            searchQuery = debouncedQuery,
            selectedCategory = catStatusSort.first,
            statusFilter = catStatusSort.second,
            sortOption = catStatusSort.third,
            userLocation = nearestLoc
        )
    }.distinctUntilChanged()

    private val processedCustomersFlow: Flow<ProcessedCustomerData> = combine(
        rawCustomersState,
        rawCustomerSummaryFlow,
        debouncedFiltersFlow
    ) { customers, summary, filters ->
        val query = filters.searchQuery.trim()
        val filtered = if (query.isBlank() && filters.selectedCategory == "Semua" && filters.statusFilter == "Semua") {
            customers
        } else {
            customers.filter { c ->
                val matchesStatus = when (filters.statusFilter) {
                    "Belum" -> !c.isToCompleted
                    "Selesai" -> c.isToCompleted
                    else -> true
                }
                if (!matchesStatus) return@filter false
                val matchesCategory = filters.selectedCategory == "Semua" ||
                    c.effectiveDlpdCategory.equals(filters.selectedCategory, ignoreCase = true)
                if (!matchesCategory) return@filter false
                if (query.isBlank()) return@filter true
                c.name.contains(query, ignoreCase = true) ||
                    c.idPelanggan.contains(query, ignoreCase = true) ||
                    c.no.contains(query, ignoreCase = true) ||
                    c.address.contains(query, ignoreCase = true) ||
                    c.tarif.contains(query, ignoreCase = true) ||
                    c.daya.contains(query, ignoreCase = true) ||
                    c.gardu.contains(query, ignoreCase = true) ||
                    c.tiang.contains(query, ignoreCase = true) ||
                    c.effectiveDlpdCategory.contains(query, ignoreCase = true) ||
                    c.subDlpd.contains(query, ignoreCase = true) ||
                    c.tanggalTerakhirDiperiksa.contains(query, ignoreCase = true) ||
                    c.tanggalUploadTo.contains(query, ignoreCase = true) ||
                    c.terakhirDiperiksaEpm.contains(query, ignoreCase = true) ||
                    c.inspectionReason.contains(query, ignoreCase = true) ||
                    c.phone.contains(query, ignoreCase = true) ||
                    c.notes.contains(query, ignoreCase = true)
            }
        }

        val sorted = when (filters.sortOption) {
            CustomerSortOption.NAME_ASC -> {
                if (filtered === customers && cachedDefaultSortInputRef === customers) {
                    cachedDefaultSortOutput
                } else {
                    val res = filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                    if (filtered === customers) {
                        cachedDefaultSortInputRef = customers
                        cachedDefaultSortOutput = res
                    }
                    res
                }
            }
            CustomerSortOption.IDPEL_ASC -> filtered.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.idPelanggan.ifBlank { it.id } }
            )
            CustomerSortOption.CATEGORY -> filtered.sortedWith(
                compareBy<Customer, String>(String.CASE_INSENSITIVE_ORDER) { it.effectiveDlpdCategory }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.subDlpd }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
            CustomerSortOption.NEAREST -> {
                val userLoc = filters.userLocation
                if (userLoc == null) {
                    filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                } else {
                    filtered.sortedBy { c ->
                        if (c.hasValidCoordinates) {
                            LocationAndIntentHelper.distanceKm(
                                userLoc.first,
                                userLoc.second,
                                c.latitude!!,
                                c.longitude!!
                            )
                        } else {
                            Double.MAX_VALUE
                        }
                    }
                }
            }
        }

        ProcessedCustomerData(
            allCustomers = customers,
            filteredCustomers = sorted,
            categories = summary.categories,
            mappedCount = summary.mappedCount,
            completedCount = summary.completedCount
        )
    }.flowOn(Dispatchers.Default)

    private val accountAndChatBundleFlow: Flow<AccountAndChatBundle> = combine(
        accountDbStore.accountsFlow,
        chatStore.messagesFlow,
        chatStore.chatConfigFlow,
        chatStore.notificationsFlow,
        pendingSyncStore.pendingMutationsFlow
    ) { users, messages, chatCfg, notifications, pendingMutations ->
        AccountAndChatBundle(
            users = users,
            chatMessages = messages,
            chatConfig = chatCfg,
            notifications = notifications,
            pendingMutations = pendingMutations
        )
    }

    private val uiInputsFlow: Flow<CombinedAuxInputs> = combine(
        filterCriteria,
        transientState,
        networkMonitor.isOnline,
        sqlPrefsStore.sqlConfigFlow,
        sqlPrefsStore.appUpdatePrefsFlow
    ) { filters, transient, online, sqlCfg, updatePrefs ->
        CombinedAuxInputs(
            filters = filters,
            transient = transient,
            isNetworkOnline = online,
            sqlConfig = sqlCfg,
            updatePrefs = updatePrefs
        )
    }

    val uiState: StateFlow<CustomerUiState> = combine(
        accountAndChatBundleFlow,
        processedCustomersFlow,
        uiInputsFlow
    ) { bundle, processed, aux ->
        val filters = aux.filters
        val transient = aux.transient
        val sqlCfg = aux.sqlConfig
        val updatePrefs = aux.updatePrefs
        val users = bundle.users
        val activeUser = transient.loggedInUserId?.let { uid ->
            users.find { it.id == uid && it.isActive }
        }
        val nowMs = transient.presenceNowMs
        val onlineIds = users
            .filter { it.isActive && (it.id == activeUser?.id || it.isOnline(nowMs)) }
            .map { it.id }
            .toSet()

        val customers = processed.allCustomers
        val resolvedConfig = SheetConfig(
            rawInput = sqlCfg.endpointUrl,
            mode = ConnectionMode.APPS_SCRIPT,
            appsScriptUrl = sqlCfg.endpointUrl,
            databaseSheetUrl = sqlCfg.endpointUrl,
            isFixedDatabaseLocked = true,
            lastSyncEpochMs = sqlCfg.lastSyncEpochMs,
            diagnostics = SheetDiagnostics(
                detectedHeaders = CsvParser.CANONICAL_HEADERS,
                totalRows = customers.size,
                mappedLocationsCount = processed.mappedCount
            )
        )

        CustomerUiState(
            isNetworkOnline = aux.isNetworkOnline,
            isAuthInitialized = transient.isAuthInitialized,
            activeWorkspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
            currentUser = activeUser,
            hasAnyAdmin = users.any { it.role == UserRole.ADMIN && it.isActive },
            users = users,
            onlineUserIds = onlineIds,
            sqlConfig = sqlCfg,
            customerDbFileName = CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME,
            chatMessages = bundle.chatMessages,
            chatConfig = bundle.chatConfig,
            unreadChatCount = transient.unreadChatCount,
            toNotifications = bundle.notifications,
            authError = transient.authError,
            isAuthLoading = transient.isAuthLoading,
            config = resolvedConfig,
            allCustomers = customers,
            filteredCustomers = processed.filteredCustomers,
            categories = processed.categories,
            searchQuery = filters.searchQuery,
            selectedCategory = if (processed.categories.contains(filters.selectedCategory)) filters.selectedCategory else "Semua",
            statusFilter = filters.statusFilter,
            sortOption = filters.sortOption,
            userLocation = filters.userLocation,
            selectedCustomer = transient.selectedCustomer,
            focusedMapCustomerId = transient.focusedMapCustomerId,
            syncState = transient.syncState,
            isSavingMutation = transient.isSavingMutation,
            isInitialCustomersLoading = transient.isInitialCustomersLoading,
            isLoadingLargeDataset = transient.isLoadingLargeDataset,
            datasetLoadProgress = transient.datasetLoadProgress,
            datasetLoadFraction = transient.datasetLoadFraction,
            isConvertingGsheetToSql = transient.isConvertingGsheetToSql,
            gsheetToSqlStatus = transient.gsheetToSqlStatus,
            mappedCustomersCount = processed.mappedCount,
            completedCustomersCount = processed.completedCount,
            githubRepo = updatePrefs.githubRepo,
            availableAppUpdate = transient.availableAppUpdate,
            showAppUpdateDialog = transient.showAppUpdateDialog,
            isCheckingAppUpdate = transient.isCheckingAppUpdate,
            lastAppUpdateCheckMs = updatePrefs.lastCheckEpochMs,
            pendingUploadCount = bundle.pendingMutations.size,
            pendingSyncError = bundle.pendingMutations.firstOrNull { it.lastError.isNotBlank() }?.lastError,
            snackbarMessage = transient.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CustomerUiState(
            isNetworkOnline = networkMonitor.checkConnectivityNow(),
            sqlConfig = sqlPrefsStore.buildDefaultConfig()
        )
    )

    init {
        ToNotificationHelper.ensureChannel(application.applicationContext)
        startFastChatSyncLoop()
        startOnlinePresenceSyncLoop()
        var hadInitialLaunch = false
        viewModelScope.launch {
            networkMonitor.isOnline
                .collect { online ->
                    if (!hadInitialLaunch) {
                        hadInitialLaunch = true
                        if (bootstrapJob?.isActive != true) {
                            bootstrapAuthAndData()
                        }
                    } else if (online && bootstrapJob?.isActive != true) {
                        // Automatically flush any queued customer edits and resync when network returns
                        val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                        if (sqlCfg.isConfigured) {
                            val currentUser = uiState.value.currentUser
                            if (currentUser != null) {
                                syncCustomersSmartFromSql(
                                    initialCfg = sqlCfg,
                                    showProgressUi = false,
                                    notifyNewTo = hasSyncedSqlOnStartup,
                                    waitIfBusy = true
                                )
                            } else {
                                flushPendingCustomerMutations(sqlCfg)
                                if (!hasSyncedSqlOnStartup && preLoginSyncJob?.isActive != true) {
                                    preLoginSyncJob = viewModelScope.launch {
                                        syncFullDatabasePreLogin(sqlCfg)
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        networkMonitor.unregister()
        super.onCleared()
    }

    fun recheckNetworkConnection(): Boolean {
        val online = networkMonitor.checkConnectivityNow()
        if (online && bootstrapJob?.isActive != true && preLoginSyncJob?.isActive != true) {
            bootstrapAuthAndData()
        }
        return online
    }

    fun bootstrapAuthAndData() {
        if (bootstrapJob?.isActive == true) return
        bootstrapJob = viewModelScope.launch {
            lastForegroundSyncMs = System.currentTimeMillis()
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            pendingSyncStore.ensureLoaded()
            accountDbStore.ensureBundledAccountsLoaded()

            // Migrate legacy auth DataStore accounts into AccountDatabaseFileStore if present
            val legacyUsers = authStore.usersFlow.first()
            if (legacyUsers.isNotEmpty()) {
                accountDbStore.migrateFromLegacyIfNeeded(legacyUsers)
            }

            val online = networkMonitor.checkConnectivityNow()
            var sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.lastCustomerCursorMs > lastCustomerDeltaSyncMs) {
                lastCustomerDeltaSyncMs = sqlCfg.lastCustomerCursorMs
            }

            val hasExistingLocalCache = withContext(Dispatchers.IO) {
                customerDbFileStore.hasPopulatedLocalDatabase()
            }
            // On returning launches or offline starts, warm UI immediately from local cache.
            // On a fresh online install, skip unpacking/parsing the 14MB asset CSV upfront so Turso loads immediately.
            if (rawCustomersState.value.isEmpty() && (hasExistingLocalCache || !online || !sqlCfg.isConfigured)) {
                val localSeed = loadLocalCustomersFallback()
                if (localSeed.isNotEmpty()) {
                    applyLoadedCustomers(
                        customers = localSeed,
                        sourceLabel = "Database Lokal",
                        persistLocally = false,
                        suppressNewToNotification = true
                    )
                }
            }

            if (online && sqlCfg.isConfigured) {
                val (resolvedCfg, bundleResult) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.fetchUsersAndCustomerMetaFromSql(cfg)
                }
                sqlCfg = resolvedCfg

                bundleResult.onSuccess { bundle ->
                    val remoteUsers = bundle.users
                    if (remoteUsers.isNotEmpty()) {
                        persistUsersLocallyIfChanged(remoteUsers)
                    } else {
                        val bundledUsers = accountDbStore.accountsFlow.value
                        if (bundledUsers.isNotEmpty()) {
                            sqlRepo.syncAllEntities(
                                config = sqlCfg,
                                workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                                sqlUsers = buildSqlUserRecords(bundledUsers),
                                customers = emptyList()
                            )
                        }
                    }
                }.onFailure { err ->
                    // Surface endpoint error only if no local accounts exist yet
                    if (accountDbStore.accountsFlow.value.isEmpty()) {
                        transientState.update {
                            it.copy(authError = err.localizedMessage ?: "Gagal terhubung ke server SQL Online.")
                        }
                    }
                }
            }

            val savedSession = authStore.sessionFlow.first()
            val currentUsers = accountDbStore.accountsFlow.value
            val restoredUser = savedSession
                ?.takeIf { it.rememberMe }
                ?.let { sess -> currentUsers.find { it.id == sess.userId && it.isActive } }

            if (restoredUser != null && online) {
                transientState.update {
                    it.copy(
                        isAuthInitialized = true,
                        isAuthLoading = false,
                        loggedInUserId = restoredUser.id,
                        authError = null
                    )
                }
                if (sqlCfg.isConfigured) {
                    val loc = filterCriteria.value.userLocation
                    sqlRepo.touchUserPresenceInSql(sqlCfg, restoredUser.id, loc?.first, loc?.second)
                }
                loadOnlineDataAfterAuth(restoredUser)
            } else {
                transientState.update {
                    it.copy(
                        isAuthInitialized = true,
                        isAuthLoading = false,
                        loggedInUserId = null
                    )
                }
                // Automatically sync the Turso SQL database on first install without requiring login first
                if (online && sqlCfg.isConfigured && !hasSyncedSqlOnStartup && preLoginSyncJob?.isActive != true) {
                    preLoginSyncJob = viewModelScope.launch {
                        syncFullDatabasePreLogin(sqlCfg)
                    }
                } else if (online) {
                    viewModelScope.launch {
                        syncAppSettingsFromSql(sqlCfg)
                        checkForGitHubAppUpdate(manual = false)
                    }
                }
            }
        }
    }

    private suspend fun syncFullDatabasePreLogin(sqlCfg: OnlineSqlConfig) {
        val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID
        val localCount = rawCustomersState.value.size
        transientState.update {
            it.copy(
                syncState = SyncUiState.Loading,
                isLoadingLargeDataset = localCount == 0,
                datasetLoadProgress = "Menyinkronkan database Turso otomatis…",
                datasetLoadFraction = null
            )
        }

        val syncRes = coroutineScope {
            val auxJob = async {
                val chatDef = async {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.fetchChatMessagesFromSql(cfg, wsId)
                    }.second
                }
                val cfgDef = async {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.fetchChatSettingsFromSql(cfg, wsId)
                    }.second
                }
                val settingsDef = async { syncAppSettingsFromSql(sqlCfg) }
                chatDef.await().onSuccess { remoteMsgs -> chatStore.saveMessages(remoteMsgs) }
                cfgDef.await().onSuccess { remoteChatCfg -> chatStore.saveChatConfig(remoteChatCfg) }
                settingsDef.await()
            }
            val customerSync = async {
                syncCustomersSmartFromSql(
                    initialCfg = sqlCfg,
                    showProgressUi = true,
                    notifyNewTo = false,
                    waitIfBusy = true
                )
            }
            viewModelScope.launch { checkForGitHubAppUpdate(manual = false) }
            auxJob.await()
            customerSync.await()
        }

        syncRes.fold(
            onSuccess = { summaryMsg ->
                hasSyncedSqlOnStartup = true
                transientState.update {
                    it.copy(
                        isLoadingLargeDataset = false,
                        datasetLoadProgress = "",
                        datasetLoadFraction = null,
                        syncState = SyncUiState.Success(summaryMsg)
                    )
                }
            },
            onFailure = { err ->
                val errMsg = err.localizedMessage ?: "Gagal menyinkronkan database Turso."
                transientState.update {
                    it.copy(
                        isLoadingLargeDataset = false,
                        datasetLoadProgress = "",
                        datasetLoadFraction = null,
                        syncState = SyncUiState.Error(errMsg)
                    )
                }
            }
        )
    }

    fun loginWithUsernameAndPassword(
        rawUsername: String,
        rawPassword: String,
        rememberMe: Boolean
    ) {
        if (!networkMonitor.checkConnectivityNow()) {
            transientState.update {
                it.copy(authError = "Membutuhkan koneksi jaringan aktif untuk masuk ke ${CustomerUiState.appTitleWithVersion}.")
            }
            return
        }
        val cleanUsername = rawUsername.trim()
        if (cleanUsername.isBlank() || rawPassword.isBlank()) {
            transientState.update { it.copy(authError = "Username dan password wajib diisi.") }
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            val initialCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())

            if (initialCfg.isConfigured) {
                val (sqlCfg, authRes) = executeWithSqlAuthFallback(initialCfg) { cfg ->
                    sqlRepo.authenticateUserInSql(cfg, cleanUsername, rawPassword)
                }
                authRes.fold(
                    onSuccess = { authenticatedUser ->
                        val remoteUsers = sqlRepo.fetchUsersFromSql(sqlCfg).getOrNull().orEmpty()
                        val merged = if (remoteUsers.isNotEmpty()) {
                            remoteUsers.map { if (it.id == authenticatedUser.id) authenticatedUser else it }
                        } else {
                            upsertUserInList(accountDbStore.accountsFlow.value, authenticatedUser)
                        }
                        persistUsersLocally(merged)
                        authStore.saveSession(AuthSession(authenticatedUser.id, rememberMe))
                        transientState.update {
                            it.copy(
                                isAuthInitialized = true,
                                isAuthLoading = false,
                                loggedInUserId = authenticatedUser.id,
                                authError = null
                            )
                        }
                        loadOnlineDataAfterAuth(authenticatedUser)
                    },
                    onFailure = { err ->
                        // Fallback check against local cache if SQL failed for connectivity reasons vs wrong creds
                        val localUsers = accountDbStore.accountsFlow.value
                        val localMatch = localUsers.find { it.username.equals(cleanUsername, ignoreCase = true) }
                        if (localMatch != null &&
                            err.message?.contains("tidak sesuai", ignoreCase = true) != true &&
                            err.message?.contains("dinonaktifkan", ignoreCase = true) != true &&
                            PasswordHasher.verifyPassword(rawPassword, localMatch.passwordHash)
                        ) {
                            if (!localMatch.isActive) {
                                transientState.update {
                                    it.copy(isAuthLoading = false, authError = "Akun Anda dinonaktifkan oleh Admin.")
                                }
                                return@launch
                            }
                            authStore.saveSession(AuthSession(localMatch.id, rememberMe))
                            transientState.update {
                                it.copy(
                                    isAuthInitialized = true,
                                    isAuthLoading = false,
                                    loggedInUserId = localMatch.id,
                                    authError = null
                                )
                            }
                            loadOnlineDataAfterAuth(localMatch)
                        } else {
                            transientState.update {
                                it.copy(
                                    isAuthLoading = false,
                                    authError = err.localizedMessage ?: "Username atau password tidak sesuai."
                                )
                            }
                        }
                    }
                )
            } else {
                val users = accountDbStore.accountsFlow.value
                val match = users.find { it.username.equals(cleanUsername, ignoreCase = true) }
                if (match == null || !PasswordHasher.verifyPassword(rawPassword, match.passwordHash)) {
                    transientState.update {
                        it.copy(isAuthLoading = false, authError = "Username atau password tidak sesuai.")
                    }
                    return@launch
                }
                if (!match.isActive) {
                    transientState.update {
                        it.copy(isAuthLoading = false, authError = "Akun Anda dinonaktifkan oleh Admin.")
                    }
                    return@launch
                }
                val updatedUser = match.copy(lastSeenEpochMs = System.currentTimeMillis())
                persistUsersLocally(upsertUserInList(users, updatedUser))
                authStore.saveSession(AuthSession(updatedUser.id, rememberMe))
                transientState.update {
                    it.copy(
                        isAuthInitialized = true,
                        isAuthLoading = false,
                        loggedInUserId = updatedUser.id,
                        authError = null
                    )
                }
                loadOnlineDataAfterAuth(updatedUser)
            }
        }
    }

    fun bootstrapFirstAdmin(
        rawFullName: String,
        rawUsername: String,
        rawPassword: String
    ) {
        if (!networkMonitor.checkConnectivityNow()) {
            transientState.update {
                it.copy(authError = "Membutuhkan koneksi internet aktif untuk membuat Admin awal.")
            }
            return
        }
        val cleanName = rawFullName.trim()
        val cleanUsername = rawUsername.trim().lowercase(Locale.US)
        if (cleanName.isBlank()) {
            transientState.update { it.copy(authError = "Nama lengkap Admin wajib diisi.") }
            return
        }
        if (!USERNAME_REGEX.matches(cleanUsername)) {
            transientState.update {
                it.copy(authError = "Username minimal 3 karakter (huruf, angka, titik, atau garis bawah tanpa spasi).")
            }
            return
        }
        if (rawPassword.length < 6) {
            transientState.update { it.copy(authError = "Password Admin minimal 6 karakter.") }
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            var sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())

            // Re-verify no admin exists remotely or locally before claiming first-run bootstrap
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, usersRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.fetchUsersFromSql(cfg)
                }
                sqlCfg = resolvedCfg
                val remoteUsers = usersRes.getOrNull().orEmpty()
                if (remoteUsers.any { it.role == UserRole.ADMIN && it.isActive }) {
                    persistUsersLocally(remoteUsers)
                    transientState.update {
                        it.copy(
                            isAuthLoading = false,
                            authError = "Admin sudah terdaftar di Database SQL Online. Silakan masuk dengan username & password."
                        )
                    }
                    return@launch
                }
            }
            if (accountDbStore.accountsFlow.value.any { it.role == UserRole.ADMIN && it.isActive }) {
                transientState.update {
                    it.copy(isAuthLoading = false, authError = "Akun Admin sudah tersedia. Silakan login.")
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val adminId = "adm-${UUID.randomUUID().toString().take(8)}"
            val adminUser = UserAccount(
                id = adminId,
                fullName = cleanName,
                username = cleanUsername,
                passwordHash = PasswordHasher.hashPassword(rawPassword),
                role = UserRole.ADMIN,
                isActive = true,
                profilePhotoUri = "",
                createdAtMs = now,
                lastSeenEpochMs = now
            )

            persistUsersLocally(listOf(adminUser))
            if (sqlCfg.isConfigured) {
                executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncSingleUserAndAdmin(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        record = adminUser.toSqlRecord(grantedBy = adminId)
                    )
                }
            }
            authStore.saveSession(AuthSession(adminUser.id, rememberMe = true))
            transientState.update {
                it.copy(
                    isAuthInitialized = true,
                    isAuthLoading = false,
                    loggedInUserId = adminUser.id,
                    authError = null,
                    snackbarMessage = "Akun Admin utama '@$cleanUsername' berhasil dibuat."
                )
            }
            loadOnlineDataAfterAuth(adminUser)
        }
    }

    fun logout() {
        viewModelScope.launch {
            authStore.saveSession(null)
            rawCustomersState.value = emptyList()
            hasObservedFirstCustomerSnapshot = false
            lastObservedCustomerIds = emptySet()
            hasInitializedChatBaseline = false
            observedChatMessageIds = emptySet()
            observedAdminNotifIds = emptySet()
            isChatScreenVisible = false
            transientState.update {
                it.copy(
                    loggedInUserId = null,
                    unreadChatCount = 0,
                    selectedCustomer = null,
                    focusedMapCustomerId = null,
                    authError = null,
                    isInitialCustomersLoading = false
                )
            }
        }
    }

    private fun loadOnlineDataAfterAuth(user: UserAccount) {
        viewModelScope.launch {
            val existingLocal = withContext(Dispatchers.IO) {
                customerDbFileStore.hasPopulatedLocalDatabase()
            }
            if (rawCustomersState.value.isEmpty() && existingLocal) {
                val localSeed = loadLocalCustomersFallback()
                if (localSeed.isNotEmpty()) {
                    applyLoadedCustomers(
                        customers = localSeed,
                        sourceLabel = "Database Lokal",
                        persistLocally = false,
                        suppressNewToNotification = true
                    )
                }
            }
            val needFullSpinner = !hasSyncedSqlOnStartup && rawCustomersState.value.isEmpty()
            transientState.update {
                it.copy(
                    isInitialCustomersLoading = needFullSpinner,
                    syncState = if (needFullSpinner) SyncUiState.Loading else it.syncState
                )
            }
            if (LocationAndIntentHelper.hasLocationPermission(getApplication())) {
                refreshUserLocation()
            }

            preLoginSyncJob?.join()

            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID

            if (sqlCfg.isConfigured && networkMonitor.checkConnectivityNow()) {
                // 1. Load Chat Messages, Chat Settings, App Settings, and Admin Notifs in parallel with customer sync
                val syncOutcomes = coroutineScope {
                    val chatDef = async {
                        executeWithSqlAuthFallback(sqlCfg) { cfg ->
                            sqlRepo.fetchChatMessagesFromSql(cfg, wsId)
                        }.second
                    }
                    val cfgDef = async {
                        executeWithSqlAuthFallback(sqlCfg) { cfg ->
                            sqlRepo.fetchChatSettingsFromSql(cfg, wsId)
                        }.second
                    }
                    val settingsDef = async { syncAppSettingsFromSql(sqlCfg) }
                    val adminDef = async {
                        if (user.role == UserRole.ADMIN) {
                            syncAdminInspectionNotifications(sqlCfg, isInitialLoad = observedAdminNotifIds.isEmpty())
                        }
                    }
                    val customersDef = async {
                        syncCustomersSmartFromSql(
                            initialCfg = sqlCfg,
                            showProgressUi = true,
                            notifyNewTo = hasSyncedSqlOnStartup,
                            waitIfBusy = true
                        )
                    }
                    viewModelScope.launch {
                        checkForGitHubAppUpdate(manual = false)
                    }
                    settingsDef.await()
                    adminDef.await()
                    Triple(chatDef.await(), cfgDef.await(), customersDef.await())
                }

                val chatRes = syncOutcomes.first
                val cfgRes = syncOutcomes.second
                val customerSyncRes = syncOutcomes.third

                if (chatRes.isSuccess) {
                    processSyncedChatMessages(chatRes.getOrThrow(), currentUser = user, isInitialLoad = !hasInitializedChatBaseline)
                } else if (!hasInitializedChatBaseline && chatStore.messagesFlow.value.isNotEmpty()) {
                    processSyncedChatMessages(chatStore.messagesFlow.value, currentUser = user, isInitialLoad = true)
                }
                cfgRes.onSuccess { remoteChatCfg ->
                    chatStore.saveChatConfig(remoteChatCfg)
                }

                customerSyncRes.fold(
                    onSuccess = { summaryMsg ->
                        hasSyncedSqlOnStartup = true
                        transientState.update {
                            it.copy(
                                isInitialCustomersLoading = false,
                                isLoadingLargeDataset = false,
                                datasetLoadProgress = "",
                                datasetLoadFraction = null,
                                syncState = SyncUiState.Success(summaryMsg)
                            )
                        }
                    },
                    onFailure = { err ->
                        if (rawCustomersState.value.isEmpty()) {
                            val fallback = loadLocalCustomersFallback()
                            if (fallback.isNotEmpty()) {
                                applyLoadedCustomers(
                                    customers = fallback,
                                    sourceLabel = "Database Bawaan",
                                    persistLocally = false,
                                    suppressNewToNotification = true
                                )
                            }
                        }
                        transientState.update {
                            it.copy(
                                isInitialCustomersLoading = false,
                                isLoadingLargeDataset = false,
                                datasetLoadProgress = "",
                                datasetLoadFraction = null,
                                syncState = SyncUiState.Error(
                                    err.localizedMessage ?: "Gagal memuat SQL Online."
                                )
                            )
                        }
                    }
                )
            } else {
                val localCustomers = rawCustomersState.value.ifEmpty { loadLocalCustomersFallback() }
                applyLoadedCustomers(
                    customers = localCustomers,
                    sourceLabel = "Database Lokal",
                    persistLocally = false,
                    suppressNewToNotification = true
                )
                transientState.update {
                    it.copy(
                        isInitialCustomersLoading = false,
                        isLoadingLargeDataset = false,
                        syncState = SyncUiState.Idle
                    )
                }
            }
        }
    }

    private fun isSqlAuthError(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("401") ||
            msg.contains("403") ||
            msg.contains("Unauthorized", ignoreCase = true) ||
            msg.contains("Auth Token", ignoreCase = true)
    }

    private suspend fun ensureSqlConfigReady(current: OnlineSqlConfig): OnlineSqlConfig {
        val defaults = sqlPrefsStore.buildDefaultConfig()
        val cleanUrl = current.endpointUrl.ifBlank { defaults.endpointUrl }
        val cleanToken = current.authToken.ifBlank { defaults.authToken }
        return if (cleanUrl != current.endpointUrl || cleanToken != current.authToken) {
            if (cleanToken.isNotBlank()) {
                sqlPrefsStore.saveCredentials(cleanUrl, cleanToken)
            }
            current.copy(endpointUrl = cleanUrl, authToken = cleanToken)
        } else {
            current
        }
    }

    private suspend fun <T> executeWithSqlAuthFallback(
        initialCfg: OnlineSqlConfig,
        block: suspend (OnlineSqlConfig) -> Result<T>
    ): Pair<OnlineSqlConfig, Result<T>> {
        val firstRes = block(initialCfg)
        if (firstRes.isFailure && isSqlAuthError(firstRes.exceptionOrNull())) {
            val defaults = sqlPrefsStore.buildDefaultConfig()
            if (defaults.isConfigured &&
                (defaults.endpointUrl != initialCfg.endpointUrl || defaults.authToken != initialCfg.authToken)
            ) {
                sqlPrefsStore.saveCredentials(defaults.endpointUrl, defaults.authToken)
                val healedCfg = initialCfg.copy(
                    endpointUrl = defaults.endpointUrl,
                    authToken = defaults.authToken
                )
                return healedCfg to block(healedCfg)
            }
        }
        return initialCfg to firstRes
    }

    private suspend fun flushPendingCustomerMutations(
        preferredCfg: OnlineSqlConfig? = null
    ): Result<Int> = pendingFlushMutex.withLock {
        pendingSyncStore.ensureLoaded()
        val pending = pendingSyncStore.pendingMutationsFlow.value
        if (pending.isEmpty()) return@withLock Result.success(0)

        if (!networkMonitor.checkConnectivityNow()) {
            val ids = pending.map { it.customerId }.toSet()
            pendingSyncStore.recordAttemptError(ids, "Menunggu koneksi internet aktif.")
            return@withLock Result.failure(IllegalStateException("Perangkat sedang offline."))
        }

        val initialCfg = ensureSqlConfigReady(preferredCfg ?: sqlPrefsStore.sqlConfigFlow.first())
        if (!initialCfg.isConfigured) {
            val ids = pending.map { it.customerId }.toSet()
            pendingSyncStore.recordAttemptError(
                ids,
                "Endpoint atau Auth Token SQL Online belum terisi di perangkat ini."
            )
            return@withLock Result.failure(IllegalStateException("Auth Token SQL Online belum dikonfigurasi."))
        }

        val deleteIds = pending.filter { it.type == PendingMutationType.DELETE }.map { it.customerId }
        val upserts = pending.filter { it.type == PendingMutationType.UPSERT }.mapNotNull { it.customer }
        val targetIds = pending.map { it.customerId }.toSet()

        val (resolvedCfg, batchRes) = executeWithSqlAuthFallback(initialCfg) { cfg ->
            sqlRepo.upsertCustomersAndDeletesBatch(cfg, upserts, deleteIds)
        }
        return@withLock batchRes.fold(
            onSuccess = { serverMeta ->
                pendingSyncStore.markCompleted(targetIds)
                if (serverMeta.maxUpdatedAtMs > lastCustomerDeltaSyncMs) {
                    lastCustomerDeltaSyncMs = serverMeta.maxUpdatedAtMs
                }
                val activeUsers = accountDbStore.accountsFlow.value
                val adminsCount = maxOf(
                    resolvedCfg.sqlAdminsCount,
                    activeUsers.count { it.role == UserRole.ADMIN && it.isActive }
                )
                val usersCount = maxOf(resolvedCfg.sqlUsersCount, activeUsers.size)
                sqlPrefsStore.saveSyncStats(
                    adminsCount = adminsCount,
                    usersCount = usersCount,
                    customersCount = serverMeta.totalCount,
                    statusMessage = "${pending.size} perubahan TO otomatis terunggah ke Turso",
                    customerCursorMs = serverMeta.maxUpdatedAtMs
                )
                Result.success(pending.size)
            },
            onFailure = { err ->
                pendingSyncStore.recordAttemptError(
                    targetIds,
                    err.localizedMessage ?: "Gagal mengunggah perubahan ke Turso."
                )
                Result.failure(err)
            }
        )
    }

    private suspend fun syncCustomersSmartFromSql(
        initialCfg: OnlineSqlConfig,
        showProgressUi: Boolean,
        notifyNewTo: Boolean,
        waitIfBusy: Boolean = false
    ): Result<String> {
        if (waitIfBusy) {
            customerSyncMutex.lock()
        } else if (!customerSyncMutex.tryLock()) {
            return Result.success("Sinkronisasi aktif (${rawCustomersState.value.size} TO)")
        }
        try {
            pendingSyncStore.ensureLoaded()
            val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID
            val baseCfg = ensureSqlConfigReady(initialCfg)

            // 0. Always push pending local customer additions/edits/inspections to Turso first
            if (pendingSyncStore.pendingMutationsFlow.value.isNotEmpty()) {
                flushPendingCustomerMutations(baseCfg)
            }

            val latestPrefsCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            val (sqlCfg, metaRes) = executeWithSqlAuthFallback(latestPrefsCfg) { cfg ->
                sqlRepo.fetchCustomerMetaFromSql(cfg)
            }
            val meta = metaRes.getOrElse { return Result.failure(it) }

            val localList = rawCustomersState.value
            val localCount = localList.size
            val storedCursor = maxOf(lastCustomerDeltaSyncMs, sqlCfg.lastCustomerCursorMs)

            // 1. Remote table empty -> seed from local bundled CSV once
            if (meta.totalCount == 0) {
                val seed = pendingSyncStore.applyPendingOverlaySnapshot(localList.ifEmpty { loadLocalCustomersFallback() })
                if (seed.isNotEmpty()) {
                    val sqlUsers = buildSqlUserRecords(accountDbStore.accountsFlow.value)
                    val seedRes = sqlRepo.syncAllEntities(
                        config = sqlCfg,
                        workspaceId = wsId,
                        sqlUsers = sqlUsers,
                        customers = seed,
                        chatMessages = chatStore.messagesFlow.value,
                        onProgress = { done, total ->
                            if (showProgressUi) {
                                transientState.update {
                                    it.copy(
                                        isLoadingLargeDataset = true,
                                        datasetLoadProgress = "Menyiapkan database awal: $done / $total TO…",
                                        datasetLoadFraction = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                }
                            }
                        }
                    )
                    if (seedRes.isFailure) {
                        return Result.failure(seedRes.exceptionOrNull() ?: IllegalStateException("Gagal mengunggah database awal."))
                    }
                    val counts = seedRes.getOrThrow()
                    val serverMetaAfterSeed = sqlRepo.fetchCustomerMetaFromSql(sqlCfg).getOrNull()
                    val cursorNow = maxOf(serverMetaAfterSeed?.maxUpdatedAtMs ?: 0L, 1L)
                    lastCustomerDeltaSyncMs = cursorNow
                    sqlPrefsStore.saveSyncStats(
                        adminsCount = counts.adminsCount,
                        usersCount = counts.usersCount,
                        customersCount = counts.customersCount,
                        statusMessage = "Database awal tersinkron (${counts.customersCount} TO)",
                        customerCursorMs = cursorNow
                    )
                    applyLoadedCustomers(
                        customers = seed,
                        sourceLabel = "SQL Online",
                        persistLocally = true,
                        suppressNewToNotification = true
                    )
                    hasSyncedSqlOnStartup = true
                    return Result.success("Database tersinkron (${counts.customersCount} TO)")
                }
                hasSyncedSqlOnStartup = true
                return Result.success("Database SQL siap (0 TO)")
            }

            // 2. Fast incremental path when cursor is established and row counts match
            if (localCount > 0 && meta.totalCount == localCount && storedCursor > 0L) {
                if (meta.maxUpdatedAtMs <= storedCursor) {
                    if (sqlCfg.sqlCustomersCount != localCount || sqlCfg.lastSyncEpochMs == 0L) {
                        val counts = sqlRepo.fetchTableCounts(sqlCfg).getOrNull()
                        val usersCount = maxOf(counts?.usersCount ?: 0, accountDbStore.accountsFlow.value.size)
                        val adminsCount = maxOf(
                            counts?.adminsCount ?: 0,
                            accountDbStore.accountsFlow.value.count { it.role == UserRole.ADMIN && it.isActive }
                        )
                        sqlPrefsStore.saveSyncStats(
                            adminsCount = adminsCount,
                            usersCount = usersCount,
                            customersCount = localCount,
                            statusMessage = "Data sudah paling baru ($localCount TO)",
                            customerCursorMs = storedCursor
                        )
                    }
                    hasSyncedSqlOnStartup = true
                    return Result.success("Data sudah paling baru ($localCount TO)")
                }

                val deltaRes = sqlRepo.fetchModifiedCustomersWithMetaFromSql(sqlCfg, sinceUpdatedMs = storedCursor)
                if (deltaRes.isSuccess) {
                    val fetched = deltaRes.getOrThrow()
                    val modified = fetched.customers
                    val nextCursor = maxOf(fetched.maxUpdatedAtMs, meta.maxUpdatedAtMs, storedCursor)
                    lastCustomerDeltaSyncMs = nextCursor
                    val finalList = if (modified.isNotEmpty()) {
                        pendingSyncStore.applyPendingOverlaySnapshot(mergeCustomerUpdates(localList, modified)).also { merged ->
                            applyLoadedCustomers(
                                customers = merged,
                                sourceLabel = "SQL Online",
                                persistLocally = true,
                                suppressNewToNotification = !notifyNewTo
                            )
                        }
                    } else {
                        localList
                    }
                    val counts = sqlRepo.fetchTableCounts(sqlCfg).getOrNull()
                    val usersCount = maxOf(counts?.usersCount ?: 0, accountDbStore.accountsFlow.value.size)
                    val adminsCount = maxOf(
                        counts?.adminsCount ?: 0,
                        accountDbStore.accountsFlow.value.count { it.role == UserRole.ADMIN && it.isActive }
                    )
                    val msg = if (modified.isNotEmpty()) {
                        "Sinkron cepat: ${modified.size} perubahan TO diperbarui (${finalList.size} TO)"
                    } else {
                        "Database tersinkron (${finalList.size} TO)"
                    }
                    sqlPrefsStore.saveSyncStats(
                        adminsCount = adminsCount,
                        usersCount = usersCount,
                        customersCount = finalList.size,
                        statusMessage = msg,
                        customerCursorMs = nextCursor
                    )
                    hasSyncedSqlOnStartup = true
                    return Result.success(msg)
                }
            }

            // 3. Initial install (`storedCursor == 0L`), empty local cache, or row count mismatch -> parallel range keyset pull
            val pullRes = sqlRepo.fetchCustomersWithMetaFromSql(
                config = sqlCfg,
                pageSize = 2_500,
                maxTotal = 100_000,
                knownTotalCount = meta.totalCount,
                onPageLoaded = { loaded ->
                    if (showProgressUi) {
                        val frac = (loaded.toFloat() / meta.totalCount.coerceAtLeast(1)).coerceIn(0f, 1f)
                        transientState.update {
                            it.copy(
                                isLoadingLargeDataset = true,
                                datasetLoadProgress = "Menyinkronkan $loaded / ${meta.totalCount} data TO…",
                                datasetLoadFraction = frac
                            )
                        }
                    }
                }
            )
            if (pullRes.isFailure) {
                return Result.failure(pullRes.exceptionOrNull() ?: IllegalStateException("Gagal memuat tabel customers dari SQL."))
            }
            val fetched = pullRes.getOrThrow()
            val syncedList = pendingSyncStore.applyPendingOverlaySnapshot(fetched.customers)
            val nextCursor = maxOf(fetched.maxUpdatedAtMs, meta.maxUpdatedAtMs, 1L)
            lastCustomerDeltaSyncMs = nextCursor

            if (syncedList.isNotEmpty() || localList.isNotEmpty()) {
                applyLoadedCustomers(
                    customers = syncedList,
                    sourceLabel = "SQL Online",
                    persistLocally = true,
                    suppressNewToNotification = !notifyNewTo
                )
            }
            val counts = sqlRepo.fetchTableCounts(sqlCfg).getOrNull()
            val usersCount = maxOf(counts?.usersCount ?: 0, accountDbStore.accountsFlow.value.size)
            val adminsCount = maxOf(
                counts?.adminsCount ?: 0,
                accountDbStore.accountsFlow.value.count { it.role == UserRole.ADMIN && it.isActive }
            )
            val finalCount = maxOf(counts?.customersCount ?: 0, syncedList.size)
            val msg = "Database tersinkron ($finalCount TO, $usersCount akun)"
            sqlPrefsStore.saveSyncStats(
                adminsCount = adminsCount,
                usersCount = usersCount,
                customersCount = finalCount,
                statusMessage = msg,
                customerCursorMs = nextCursor
            )
            hasSyncedSqlOnStartup = true
            return Result.success(msg)
        } finally {
            customerSyncMutex.unlock()
        }
    }

    private suspend fun mergeCustomerUpdates(
        base: List<Customer>,
        updates: List<Customer>
    ): List<Customer> = withContext(Dispatchers.Default) {
        if (base.isEmpty()) return@withContext updates
        if (updates.isEmpty()) return@withContext base
        val byId = HashMap<String, Customer>(updates.size * 2)
        val byIdPel = HashMap<String, Customer>(updates.size * 2)
        for (u in updates) {
            byId[u.id] = u
            if (u.idPelanggan.isNotBlank()) byIdPel[u.idPelanggan] = u
        }
        val matchedUpdateIds = HashSet<String>(updates.size * 2)
        val merged = ArrayList<Customer>(base.size + updates.size)
        for (existing in base) {
            val replacement = byId[existing.id]
                ?: existing.idPelanggan.takeIf { it.isNotBlank() }?.let { byIdPel[it] }
            if (replacement != null) {
                merged.add(replacement)
                matchedUpdateIds.add(replacement.id)
            } else {
                merged.add(existing)
            }
        }
        for (u in updates) {
            if (u.id !in matchedUpdateIds) {
                merged.add(u)
                matchedUpdateIds.add(u.id)
            }
        }
        merged
    }

    private suspend fun loadLocalCustomersFallback(): List<Customer> {
        pendingSyncStore.ensureLoaded()
        val fromFile = customerDbFileStore.readCustomersFromFile()
        val base = if (fromFile.isNotEmpty()) fromFile else sheetStore.cachedCustomersFlow.first()
        return pendingSyncStore.applyPendingOverlaySnapshot(base)
    }

    private suspend fun applyLoadedCustomers(
        customers: List<Customer>,
        sourceLabel: String,
        persistLocally: Boolean = true,
        suppressNewToNotification: Boolean = false
    ) {
        rawCustomersState.value = customers
        if (persistLocally) {
            val persistBlock: suspend () -> Unit = {
                customerDbFileStore.saveCustomersToFile(customers)
                val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
                val snapshotConfig = SheetConfig(
                    rawInput = sqlCfg.endpointUrl,
                    mode = ConnectionMode.APPS_SCRIPT,
                    appsScriptUrl = sqlCfg.endpointUrl,
                    databaseSheetUrl = sqlCfg.endpointUrl,
                    isFixedDatabaseLocked = true,
                    lastSyncEpochMs = System.currentTimeMillis(),
                    diagnostics = SheetDiagnostics(
                        detectedHeaders = CsvParser.CANONICAL_HEADERS,
                        totalRows = customers.size,
                        mappedLocationsCount = customers.count { it.hasValidCoordinates }
                    )
                )
                sheetStore.saveSyncSnapshot(snapshotConfig, customers)
            }
            if (customers.size <= 5_000) {
                withContext(Dispatchers.IO) { persistBlock() }
            } else {
                // Coalesce huge 40k-row CSV writes on background IO so UI actions never lag or queue
                persistCustomersJob?.cancel()
                persistCustomersJob = viewModelScope.launch(Dispatchers.IO) { persistBlock() }
            }
        }
        if (suppressNewToNotification) {
            hasObservedFirstCustomerSnapshot = false
            lastObservedCustomerIds = emptySet()
            return
        }
        withContext(Dispatchers.Default) {
            val incomingKeys = HashSet<String>((customers.size * 1.3f).toInt().coerceAtLeast(16))
            for (c in customers) {
                val key = c.idPelanggan.ifBlank { c.id }.trim().lowercase()
                if (key.isNotBlank()) incomingKeys.add(key)
            }

            if (!hasObservedFirstCustomerSnapshot) {
                hasObservedFirstCustomerSnapshot = true
                lastObservedCustomerIds = incomingKeys
            } else {
                val newlyAdded = ArrayList<Customer>()
                for (c in customers) {
                    val key = c.idPelanggan.ifBlank { c.id }.trim().lowercase()
                    if (key.isNotBlank() && key !in lastObservedCustomerIds) {
                        newlyAdded.add(c)
                    }
                }
                if (newlyAdded.isNotEmpty()) {
                    recordAndNotifyNewTo(newlyAdded, sourceLabel)
                }
                lastObservedCustomerIds = incomingKeys
            }
        }
    }

    // --- Online SQL Database Configuration & Synchronization ---

    fun updateSqlConfigAndSync(
        endpointUrl: String,
        authToken: String,
        syncNow: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin()) return
        if (syncNow && !requireOnline()) return
        val defaults = sqlPrefsStore.buildDefaultConfig()
        val effectiveUrl = endpointUrl.trim().ifBlank { defaults.endpointUrl }
        val effectiveToken = authToken.trim().ifBlank { defaults.authToken }

        if (effectiveUrl.isNotBlank()) {
            val urlValidation = runCatching { sqlRepo.normalizePipelineUrl(effectiveUrl) }
            if (urlValidation.isFailure) {
                val msg = urlValidation.exceptionOrNull()?.message ?: "URL SQL Online tidak valid."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return
            }
        }

        viewModelScope.launch {
            sqlPrefsStore.saveCredentials(effectiveUrl, effectiveToken)
            val updatedCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (!syncNow) {
                var extraMsg = "Konfigurasi SQL Online disimpan."
                if (updatedCfg.isConfigured && networkMonitor.checkConnectivityNow()) {
                    val flushed = flushPendingCustomerMutations(updatedCfg).getOrDefault(0)
                    if (flushed > 0) {
                        extraMsg = "Konfigurasi disimpan & $flushed antrean data otomatis diunggah ke Turso."
                    }
                    viewModelScope.launch {
                        syncCustomersSmartFromSql(
                            initialCfg = updatedCfg,
                            showProgressUi = false,
                            notifyNewTo = hasSyncedSqlOnStartup
                        )
                    }
                }
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Success(extraMsg),
                        snackbarMessage = extraMsg
                    )
                }
                onDone()
                return@launch
            }
            if (effectiveUrl.isBlank() || effectiveToken.isBlank()) {
                val msg = "Isi URL Database SQL Online dan Auth Token terlebih dahulu."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return@launch
            }
            syncAllToOnlineSqlInternal(onDone)
        }
    }

    fun syncAllToOnlineSql(onDone: () -> Unit = {}) {
        if (!requireAdmin() || !requireOnline()) return
        viewModelScope.launch {
            syncAllToOnlineSqlInternal(onDone)
        }
    }

    private suspend fun syncAllToOnlineSqlInternal(onDone: () -> Unit = {}) {
        val cfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
        if (!cfg.isConfigured) {
            val msg = "Masukkan URL & Auth Token Database SQL Online terlebih dahulu."
            transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
            return
        }

        transientState.update {
            it.copy(
                syncState = SyncUiState.Loading,
                isLoadingLargeDataset = true,
                datasetLoadProgress = "Menyinkronkan data ke SQL Online…",
                datasetLoadFraction = null
            )
        }
        val sqlUsers = buildSqlUserRecords(accountDbStore.accountsFlow.value)
        val customers = uiState.value.allCustomers
        val chatMessages = uiState.value.chatMessages

        val (resolvedCfg, syncRes) = executeWithSqlAuthFallback(cfg) { activeCfg ->
            sqlRepo.syncAllEntities(
                config = activeCfg,
                workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                sqlUsers = sqlUsers,
                customers = customers,
                chatMessages = chatMessages,
                onProgress = { done, total ->
                    transientState.update {
                        it.copy(
                            datasetLoadProgress = "Sinkron SQL: $done / $total data TO…",
                            datasetLoadFraction = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                        )
                    }
                }
            )
        }
        syncRes.fold(
            onSuccess = { counts ->
                pendingSyncStore.markCompleted(pendingSyncStore.pendingMutationsFlow.value.map { it.customerId }.toSet())
                val serverMeta = sqlRepo.fetchCustomerMetaFromSql(resolvedCfg).getOrNull()
                val cursorNow = maxOf(serverMeta?.maxUpdatedAtMs ?: 0L, resolvedCfg.lastCustomerCursorMs, 1L)
                lastCustomerDeltaSyncMs = cursorNow
                hasSyncedSqlOnStartup = true
                val statusMsg =
                    "SQL Online tersinkron: ${counts.adminsCount} admin, ${counts.usersCount} user, ${counts.customersCount} TO."
                sqlPrefsStore.saveSyncStats(
                    adminsCount = counts.adminsCount,
                    usersCount = counts.usersCount,
                    customersCount = counts.customersCount,
                    statusMessage = statusMsg,
                    customerCursorMs = cursorNow
                )
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Success(statusMsg),
                        isLoadingLargeDataset = false,
                        datasetLoadProgress = "",
                        datasetLoadFraction = null,
                        snackbarMessage = statusMsg
                    )
                }
                onDone()
            },
            onFailure = { err ->
                val msg = err.localizedMessage ?: "Gagal terhubung ke Database SQL Online."
                sqlPrefsStore.saveSyncStats(
                    adminsCount = resolvedCfg.sqlAdminsCount,
                    usersCount = resolvedCfg.sqlUsersCount,
                    customersCount = resolvedCfg.sqlCustomersCount,
                    statusMessage = "Error: $msg"
                )
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Error(msg),
                        isLoadingLargeDataset = false,
                        datasetLoadProgress = "",
                        datasetLoadFraction = null,
                        snackbarMessage = msg
                    )
                }
            }
        )
    }

    fun pullCustomersFromOnlineSql() {
        if (!requireOnline()) return
        viewModelScope.launch {
            val cfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (!cfg.isConfigured) {
                showSnackbar("Atur URL & Token SQL Online terlebih dahulu untuk menarik tabel customers.")
                return@launch
            }
            transientState.update {
                it.copy(
                    syncState = SyncUiState.Loading,
                    isLoadingLargeDataset = true,
                    datasetLoadProgress = "Menarik data SQL bertahap…",
                    datasetLoadFraction = null
                )
            }
            val metaRes = executeWithSqlAuthFallback(cfg) { activeCfg ->
                sqlRepo.fetchCustomerMetaFromSql(activeCfg)
            }
            val resolvedCfg = metaRes.first
            val knownTotal = metaRes.second.getOrNull()?.totalCount

            sqlRepo.fetchCustomersWithMetaFromSql(
                config = resolvedCfg,
                pageSize = 2_000,
                maxTotal = 100_000,
                knownTotalCount = knownTotal,
                onPageLoaded = { loaded ->
                    val frac = if (knownTotal != null && knownTotal > 0) {
                        (loaded.toFloat() / knownTotal).coerceIn(0f, 1f)
                    } else null
                    transientState.update {
                        it.copy(
                            datasetLoadProgress = if (knownTotal != null && knownTotal > 0) {
                                "Menarik $loaded / $knownTotal data TO dari SQL Online…"
                            } else {
                                "Menarik $loaded data TO dari SQL Online…"
                            },
                            datasetLoadFraction = frac
                        )
                    }
                }
            ).fold(
                onSuccess = { fetched ->
                    val sqlCustomers = pendingSyncStore.applyPendingOverlaySnapshot(fetched.customers)
                    if (sqlCustomers.isEmpty()) {
                        val msg = "Tabel SQL 'customers' masih kosong."
                        transientState.update {
                            it.copy(
                                syncState = SyncUiState.Idle,
                                isLoadingLargeDataset = false,
                                datasetLoadProgress = "",
                                datasetLoadFraction = null,
                                snackbarMessage = msg
                            )
                        }
                        return@launch
                    }
                    val nextCursor = maxOf(fetched.maxUpdatedAtMs, metaRes.second.getOrNull()?.maxUpdatedAtMs ?: 0L, 1L)
                    lastCustomerDeltaSyncMs = nextCursor
                    hasSyncedSqlOnStartup = true
                    applyLoadedCustomers(
                        customers = sqlCustomers,
                        sourceLabel = "SQL Online",
                        persistLocally = true,
                        suppressNewToNotification = true
                    )
                    if (pendingSyncStore.pendingMutationsFlow.value.isNotEmpty()) {
                        flushPendingCustomerMutations(resolvedCfg)
                    }
                    val counts = sqlRepo.fetchTableCounts(resolvedCfg).getOrNull()
                    val msg = "Berhasil memuat ${sqlCustomers.size} baris data TO dari SQL Online tanpa lag."
                    sqlPrefsStore.saveSyncStats(
                        adminsCount = counts?.adminsCount ?: resolvedCfg.sqlAdminsCount,
                        usersCount = counts?.usersCount ?: resolvedCfg.sqlUsersCount,
                        customersCount = sqlCustomers.size,
                        statusMessage = msg,
                        customerCursorMs = nextCursor
                    )
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Success(msg),
                            isLoadingLargeDataset = false,
                            datasetLoadProgress = "",
                            datasetLoadFraction = null,
                            snackbarMessage = msg
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gagal membaca tabel customers dari SQL Online."
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Error(msg),
                            isLoadingLargeDataset = false,
                            datasetLoadProgress = "",
                            datasetLoadFraction = null,
                            snackbarMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun exportSqlDumpToUri(uri: Uri) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            transientState.update { it.copy(isConvertingGsheetToSql = true, gsheetToSqlStatus = "Menyiapkan file .sql…") }
            val users = buildSqlUserRecords(accountDbStore.accountsFlow.value)
            val customers = uiState.value.allCustomers
            val chats = uiState.value.chatMessages
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8)).use { writer ->
                            sqlRepo.writeSqlDumpToWriter(
                                writer = writer,
                                workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                                users = users,
                                customers = customers,
                                chatMessages = chats,
                                includeAccounts = true,
                                sourceComment = "Database Online ${CustomerUiState.appTitleWithVersion} (${customers.size} TO)"
                            )
                        }
                    } ?: throw IllegalStateException("Tidak dapat menulis file .sql.")
                }
            }
            res.fold(
                onSuccess = {
                    val adminCount = users.count { it.role == UserRole.ADMIN && it.isActive }
                    val msg = "Skrip SQL diekspor ($adminCount admin, ${users.size} user, ${customers.size} TO)."
                    transientState.update {
                        it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gagal mengekspor file .sql."
                    transientState.update {
                        it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
                    }
                }
            )
        }
    }

    fun exportGoogleSheetLinkToSqlUri(
        sheetUrl: String,
        targetSqlUri: Uri,
        includeAccounts: Boolean = true,
        alsoSyncToOnlineDb: Boolean = false
    ) {
        if (!requireAdmin() || !requireOnline()) return
        viewModelScope.launch {
            transientState.update {
                it.copy(
                    isConvertingGsheetToSql = true,
                    gsheetToSqlStatus = "Mengunduh Google Sheet…"
                )
            }
            val fetchRes = gsheetRepo.fetchCustomersFromGoogleSheetLink(sheetUrl)
            fetchRes.fold(
                onSuccess = { syncRes ->
                    convertCustomersToSqlUriInternal(
                        customers = syncRes.customers,
                        targetSqlUri = targetSqlUri,
                        sourceLabel = "Google Sheet URL",
                        includeAccounts = includeAccounts,
                        alsoSyncToOnlineDb = alsoSyncToOnlineDb
                    )
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gagal mengunduh data dari link Google Sheet."
                    transientState.update {
                        it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
                    }
                }
            )
        }
    }

    fun exportCsvUriToSqlUri(
        sourceCsvUri: Uri,
        targetSqlUri: Uri,
        includeAccounts: Boolean = true,
        alsoSyncToOnlineDb: Boolean = false
    ) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            transientState.update {
                it.copy(
                    isConvertingGsheetToSql = true,
                    gsheetToSqlStatus = "Membaca & mengonversi CSV Google Sheet…"
                )
            }
            val parseRes = withContext(Dispatchers.IO) {
                runCatching {
                    val content = getApplication<Application>().contentResolver
                        .openInputStream(sourceCsvUri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Tidak dapat membaca file CSV sumber.")
                    CsvParser.parseCustomersCsv(content).first
                }
            }
            parseRes.fold(
                onSuccess = { parsedCustomers ->
                    convertCustomersToSqlUriInternal(
                        customers = parsedCustomers,
                        targetSqlUri = targetSqlUri,
                        sourceLabel = "File CSV Ekspor GSheet",
                        includeAccounts = includeAccounts,
                        alsoSyncToOnlineDb = alsoSyncToOnlineDb
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gagal membaca file CSV."
                    transientState.update {
                        it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
                    }
                }
            )
        }
    }

    private suspend fun convertCustomersToSqlUriInternal(
        customers: List<Customer>,
        targetSqlUri: Uri,
        sourceLabel: String,
        includeAccounts: Boolean,
        alsoSyncToOnlineDb: Boolean
    ) {
        if (customers.isEmpty()) {
            val msg = "Tidak ditemukan baris data pelanggan pada $sourceLabel."
            transientState.update {
                it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
            }
            return
        }
        transientState.update {
            it.copy(gsheetToSqlStatus = "Menulis ${customers.size} data TO ke file .SQL…")
        }
        val users = if (includeAccounts) {
            buildSqlUserRecords(accountDbStore.accountsFlow.value)
        } else emptyList()
        val chats = if (includeAccounts) uiState.value.chatMessages else emptyList()

        val writeRes = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(targetSqlUri)?.use { out ->
                    BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8)).use { writer ->
                        sqlRepo.writeSqlDumpToWriter(
                            writer = writer,
                            workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                            users = users,
                            customers = customers,
                            chatMessages = chats,
                            includeAccounts = includeAccounts,
                            sourceComment = "$sourceLabel (${customers.size} baris TO)"
                        )
                    }
                } ?: throw IllegalStateException("Tidak dapat membuat file .sql.")
            }
        }

        if (writeRes.isFailure) {
            val msg = writeRes.exceptionOrNull()?.message ?: "Gagal menulis file .sql."
            transientState.update {
                it.copy(isConvertingGsheetToSql = false, gsheetToSqlStatus = msg, snackbarMessage = msg)
            }
            return
        }

        if (alsoSyncToOnlineDb && networkMonitor.checkConnectivityNow()) {
            transientState.update {
                it.copy(gsheetToSqlStatus = "File .SQL tersimpan. Mengunggah ${customers.size} TO ke Database SQL…")
            }
            applyLoadedCustomers(customers, sourceLabel = sourceLabel)
            if (customers.size <= 5_000) {
                customerDbFileStore.saveCustomersToFile(customers)
            }
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val allUsers = buildSqlUserRecords(accountDbStore.accountsFlow.value)
                val (resolvedCfg, syncRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncAllEntities(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        sqlUsers = allUsers,
                        customers = customers,
                        chatMessages = chats
                    )
                }
                syncRes.onSuccess { counts ->
                    val serverMeta = sqlRepo.fetchCustomerMetaFromSql(resolvedCfg).getOrNull()
                    sqlPrefsStore.saveSyncStats(
                        adminsCount = counts.adminsCount,
                        usersCount = counts.usersCount,
                        customersCount = counts.customersCount,
                        statusMessage = "Tersinkron SQL (${counts.customersCount} TO)",
                        customerCursorMs = serverMeta?.maxUpdatedAtMs
                    )
                }
            }
        }

        val doneMsg = "Berhasil ekspor ${customers.size} data TO dari $sourceLabel ke file .SQL."
        transientState.update {
            it.copy(
                isConvertingGsheetToSql = false,
                gsheetToSqlStatus = doneMsg,
                snackbarMessage = doneMsg
            )
        }
    }

    fun refreshSync() {
        if (!requireOnline()) return
        val currentUser = uiState.value.currentUser ?: return
        viewModelScope.launch {
            transientState.update { it.copy(syncState = SyncUiState.Loading, presenceNowMs = System.currentTimeMillis()) }
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (!sqlCfg.isConfigured) {
                val msg = "Data lokal siap (${uiState.value.allCustomers.size} TO). Atur URL SQL Online di menu SQL DB untuk sinkron server."
                transientState.update {
                    it.copy(syncState = SyncUiState.Success(msg), snackbarMessage = msg)
                }
                return@launch
            }

            val loc = filterCriteria.value.userLocation
            val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID
            val (_, usersRes, chatRes, cfgRes) = coroutineScope {
                val pDef = async { sqlRepo.touchUserPresenceInSql(sqlCfg, currentUser.id, loc?.first, loc?.second) }
                val uDef = async { sqlRepo.fetchUsersFromSql(sqlCfg) }
                val cDef = async { sqlRepo.fetchChatMessagesFromSql(sqlCfg, wsId) }
                val sDef = async { sqlRepo.fetchChatSettingsFromSql(sqlCfg, wsId) }
                val appSetDef = async { syncAppSettingsFromSql(sqlCfg) }
                appSetDef.await()
                QuadResult(pDef.await(), uDef.await(), cDef.await(), sDef.await())
            }
            usersRes.onSuccess { remoteUsers ->
                if (remoteUsers.isNotEmpty()) persistUsersLocallyIfChanged(remoteUsers)
            }
            chatRes.onSuccess { msgs ->
                processSyncedChatMessages(msgs, currentUser = currentUser, isInitialLoad = false)
            }
            cfgRes.onSuccess { cfg -> chatStore.saveChatConfig(cfg) }

            viewModelScope.launch {
                checkForGitHubAppUpdate(manual = false)
            }

            syncCustomersSmartFromSql(
                initialCfg = sqlCfg,
                showProgressUi = true,
                notifyNewTo = true,
                waitIfBusy = true
            ).fold(
                onSuccess = { msg ->
                    transientState.update {
                        it.copy(
                            isLoadingLargeDataset = false,
                            datasetLoadProgress = "",
                            datasetLoadFraction = null,
                            syncState = SyncUiState.Success(msg),
                            snackbarMessage = msg
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gagal menyegarkan database SQL Online."
                    transientState.update {
                        it.copy(
                            isLoadingLargeDataset = false,
                            datasetLoadProgress = "",
                            datasetLoadFraction = null,
                            syncState = SyncUiState.Error(msg),
                            snackbarMessage = msg
                        )
                    }
                }
            )
        }
    }

    // --- Admin-Only User & Admin Management (Online SQL + Account Store) ---

    fun createUserByAdmin(
        fullName: String,
        username: String,
        rawPassword: String,
        role: UserRole,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin() || !requireOnline()) return
        val creatorId = uiState.value.currentUser?.id ?: return
        val cleanName = fullName.trim()
        val cleanUsername = username.trim().lowercase(Locale.US)

        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap user wajib diisi.")
            return
        }
        if (!USERNAME_REGEX.matches(cleanUsername)) {
            showSnackbar("Username minimal 3 karakter (huruf, angka, titik, atau garis bawah tanpa spasi).")
            return
        }
        if (rawPassword.length < 6) {
            showSnackbar("Password user minimal 6 karakter.")
            return
        }
        val existingUsers = accountDbStore.accountsFlow.value
        if (existingUsers.any { it.username.equals(cleanUsername, ignoreCase = true) }) {
            showSnackbar("Username '@$cleanUsername' sudah digunakan.")
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val now = System.currentTimeMillis()
            val newId = if (role == UserRole.ADMIN) {
                "adm-${UUID.randomUUID().toString().take(8)}"
            } else {
                "usr-${UUID.randomUUID().toString().take(8)}"
            }
            val newUser = UserAccount(
                id = newId,
                fullName = cleanName,
                username = cleanUsername,
                passwordHash = PasswordHasher.hashPassword(rawPassword),
                role = role,
                isActive = true,
                profilePhotoUri = "",
                createdAtMs = now,
                lastSeenEpochMs = 0L
            )

            val initialCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            var sqlCfg = initialCfg
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, sqlRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncSingleUserAndAdmin(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        record = newUser.toSqlRecord(grantedBy = creatorId)
                    )
                }
                sqlCfg = resolvedCfg
                if (sqlRes.isFailure) {
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = sqlRes.exceptionOrNull()?.localizedMessage
                                ?: "Gagal menyimpan akun ke Database SQL Online."
                        )
                    }
                    return@launch
                }
            }

            val updatedList = (existingUsers + newUser).sortedBy { it.fullName.lowercase() }
            persistUsersLocally(updatedList)
            updateSqlAccountCountsIfConfigured(sqlCfg, updatedList)

            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    snackbarMessage = "Akun '@$cleanUsername' (${role.shortLabel}) berhasil dibuat oleh Admin."
                )
            }
            onDone()
        }
    }

    fun toggleUserActive(target: UserAccount) {
        if (!requireAdmin() || !requireOnline()) return
        val currentUserId = uiState.value.currentUser?.id ?: return
        if (target.id == currentUserId) {
            showSnackbar("Anda tidak dapat menonaktifkan akun sendiri.")
            return
        }
        val nextActive = !target.isActive
        viewModelScope.launch {
            val updated = target.copy(isActive = nextActive)
            var sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, sqlRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncSingleUserAndAdmin(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        record = updated.toSqlRecord(grantedBy = currentUserId)
                    )
                }
                sqlCfg = resolvedCfg
                if (sqlRes.isFailure) {
                    showSnackbar(sqlRes.exceptionOrNull()?.localizedMessage ?: "Gagal memperbarui status user di SQL.")
                    return@launch
                }
            }
            val updatedList = upsertUserInList(accountDbStore.accountsFlow.value, updated)
            persistUsersLocally(updatedList)
            updateSqlAccountCountsIfConfigured(sqlCfg, updatedList)
            showSnackbar(
                if (nextActive) "${target.fullName} diaktifkan."
                else "${target.fullName} dinonaktifkan."
            )
        }
    }

    fun updateOwnProfilePhoto(imageUri: Uri) {
        if (!requireOnline()) return
        val me = uiState.value.currentUser ?: return
        viewModelScope.launch {
            val encodedResult = ImageStorageHelper.encodeImageToDataUri(
                context = getApplication(),
                sourceUri = imageUri,
                maxDimensionPx = 280,
                quality = 72
            )
            val resolvedPhoto = encodedResult.getOrNull() ?: ImageStorageHelper.savePickedImage(
                context = getApplication(),
                sourceUri = imageUri,
                subDir = "avatars",
                fileNamePrefix = "avatar_${me.id}",
                maxDimensionPx = 384
            ).getOrNull()?.internalPath

            if (resolvedPhoto.isNullOrBlank()) {
                showSnackbar(encodedResult.exceptionOrNull()?.message ?: "Gagal memperbarui foto profil.")
                return@launch
            }

            val updated = me.copy(profilePhotoUri = resolvedPhoto)
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncSingleUserAndAdmin(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        record = updated.toSqlRecord(grantedBy = me.id)
                    )
                }
            }
            persistUsersLocally(upsertUserInList(accountDbStore.accountsFlow.value, updated))
            showSnackbar("Foto profil Anda berhasil diperbarui.")
        }
    }

    fun updateUserByAdmin(
        target: UserAccount,
        fullName: String,
        role: UserRole,
        newPassword: String = "",
        newPhotoUri: Uri?,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin() || !requireOnline()) return
        val adminId = uiState.value.currentUser?.id ?: return
        val cleanName = fullName.trim()
        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap wajib diisi.")
            return
        }
        if (newPassword.isNotEmpty() && newPassword.length < 6) {
            showSnackbar("Password baru minimal 6 karakter.")
            return
        }
        if (target.role == UserRole.ADMIN && role != UserRole.ADMIN &&
            uiState.value.users.count { it.role == UserRole.ADMIN && it.isActive } <= 1
        ) {
            showSnackbar("Harus ada minimal satu Admin aktif.")
            return
        }

        viewModelScope.launch {
            var resolvedPhoto = target.profilePhotoUri
            if (newPhotoUri != null) {
                val encoded = ImageStorageHelper.encodeImageToDataUri(
                    context = getApplication(),
                    sourceUri = newPhotoUri,
                    maxDimensionPx = 280,
                    quality = 72
                ).getOrNull()
                if (!encoded.isNullOrBlank()) {
                    resolvedPhoto = encoded
                } else {
                    ImageStorageHelper.savePickedImage(
                        context = getApplication(),
                        sourceUri = newPhotoUri,
                        subDir = "avatars",
                        fileNamePrefix = "avatar_${target.id}",
                        maxDimensionPx = 384
                    ).onSuccess { res ->
                        resolvedPhoto = res.internalPath
                    }
                }
            }
            val nextHash = if (newPassword.isNotBlank()) {
                PasswordHasher.hashPassword(newPassword)
            } else {
                target.passwordHash
            }
            val updated = target.copy(
                fullName = cleanName,
                role = role,
                passwordHash = nextHash,
                profilePhotoUri = resolvedPhoto
            )

            var sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, sqlRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.syncSingleUserAndAdmin(
                        config = cfg,
                        workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                        record = updated.toSqlRecord(grantedBy = adminId)
                    )
                }
                sqlCfg = resolvedCfg
                if (sqlRes.isFailure) {
                    showSnackbar(sqlRes.exceptionOrNull()?.localizedMessage ?: "Gagal memperbarui user di SQL.")
                    return@launch
                }
            }

            val updatedList = upsertUserInList(accountDbStore.accountsFlow.value, updated)
            persistUsersLocally(updatedList)
            updateSqlAccountCountsIfConfigured(sqlCfg, updatedList)
            showSnackbar("Data user '$cleanName' (${role.shortLabel}) diperbarui di Database SQL.")
            onDone()
        }
    }

    fun deleteUser(target: UserAccount) {
        if (!requireAdmin() || !requireOnline()) return
        val currentUserId = uiState.value.currentUser?.id ?: return
        if (target.id == currentUserId) {
            showSnackbar("Anda tidak dapat menghapus akun yang sedang login.")
            return
        }
        if (target.role == UserRole.ADMIN &&
            uiState.value.users.count { it.role == UserRole.ADMIN && it.isActive } <= 1
        ) {
            showSnackbar("Harus ada minimal satu Admin aktif.")
            return
        }
        viewModelScope.launch {
            var sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, sqlRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.deleteUserAndAdmin(cfg, target.id)
                }
                sqlCfg = resolvedCfg
                if (sqlRes.isFailure) {
                    showSnackbar(sqlRes.exceptionOrNull()?.localizedMessage ?: "Gagal menghapus user di SQL.")
                    return@launch
                }
            }
            val updatedList = accountDbStore.accountsFlow.value.filterNot { it.id == target.id }
            persistUsersLocally(updatedList)
            updateSqlAccountCountsIfConfigured(sqlCfg, updatedList)
            showSnackbar("User '${target.fullName}' dihapus dari Database & tabel SQL.")
        }
    }

    fun exportAccountDatabaseToUri(uri: Uri) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val users = uiState.value.users
            val csvText = AccountDatabaseFileStore.exportAccountsToCsv(users)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri)?.bufferedWriter()?.use { it.write(csvText) }
                        ?: throw IllegalStateException("Tidak dapat menulis file daftar user.")
                }
            }
            result.fold(
                onSuccess = { showSnackbar("Daftar ${users.size} akun diekspor ke CSV.") },
                onFailure = { err -> showSnackbar(err.message ?: "Gagal mengekspor akun.") }
            )
        }
    }

    // --- Customer Database Operations (Online SQL + Local Cache) ---

    fun shareCustomerDatabaseFile() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val customers = uiState.value.allCustomers
            customerDbFileStore.saveCustomersToFile(customers)
            val uri = customerDbFileStore.getShareableUri(getApplication())
            LocationAndIntentHelper.shareCsvFile(
                context = getApplication(),
                fileUri = uri,
                fileName = CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME
            )
        }
    }

    fun importCsvFromUri(uri: Uri) {
        if (!requireAdmin() || !requireOnline()) return
        viewModelScope.launch {
            transientState.update {
                it.copy(
                    syncState = SyncUiState.Loading,
                    isLoadingLargeDataset = true,
                    datasetLoadProgress = "Membaca file CSV…",
                    datasetLoadFraction = null
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = getApplication<Application>().contentResolver
                        .openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Tidak dapat membaca file CSV.")
                    CsvParser.parseCustomersCsv(content)
                }
            }
            result.fold(
                onSuccess = { (customers, diagnostics) ->
                    applyLoadedCustomers(customers, sourceLabel = "Impor CSV")
                    if (customers.size <= 5_000) {
                        customerDbFileStore.saveCustomersToFile(customers)
                    }
                    val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                    if (sqlCfg.isConfigured) {
                        val sqlUsers = buildSqlUserRecords(accountDbStore.accountsFlow.value)
                        val (resolvedCfg, syncRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                            sqlRepo.syncAllEntities(
                                config = cfg,
                                workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                                sqlUsers = sqlUsers,
                                customers = customers,
                                onProgress = { done, total ->
                                    transientState.update {
                                        it.copy(
                                            datasetLoadProgress = "Sinkron SQL: $done / $total TO…",
                                            datasetLoadFraction = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                    }
                                }
                            )
                        }
                        syncRes.fold(
                            onSuccess = { counts ->
                                val serverMeta = sqlRepo.fetchCustomerMetaFromSql(resolvedCfg).getOrNull()
                                val nextCursor = serverMeta?.maxUpdatedAtMs?.takeIf { it > 0L }
                                if (nextCursor != null) {
                                    lastCustomerDeltaSyncMs = maxOf(lastCustomerDeltaSyncMs, nextCursor)
                                }
                                hasSyncedSqlOnStartup = true
                                sqlPrefsStore.saveSyncStats(
                                    adminsCount = counts.adminsCount,
                                    usersCount = counts.usersCount,
                                    customersCount = counts.customersCount,
                                    statusMessage = "Impor CSV tersinkron ke SQL (${counts.customersCount} TO)",
                                    customerCursorMs = nextCursor
                                )
                                val msg = "Berhasil impor ${customers.size} pelanggan (${diagnostics.mappedLocationsCount} geotag) ke SQL Online."
                                transientState.update {
                                    it.copy(
                                        syncState = SyncUiState.Success(msg),
                                        isLoadingLargeDataset = false,
                                        datasetLoadProgress = "",
                                        datasetLoadFraction = null,
                                        snackbarMessage = msg
                                    )
                                }
                            },
                            onFailure = { err ->
                                val msg = err.localizedMessage ?: "CSV dimuat lokal, namun gagal sinkron ke SQL."
                                transientState.update {
                                    it.copy(
                                        syncState = SyncUiState.Error(msg),
                                        isLoadingLargeDataset = false,
                                        datasetLoadProgress = "",
                                        datasetLoadFraction = null,
                                        snackbarMessage = msg
                                    )
                                }
                            }
                        )
                    } else {
                        val msg = "Berhasil impor ${customers.size} pelanggan (${diagnostics.mappedLocationsCount} geotag)."
                        transientState.update {
                            it.copy(
                                syncState = SyncUiState.Success(msg),
                                isLoadingLargeDataset = false,
                                datasetLoadProgress = "",
                                datasetLoadFraction = null,
                                snackbarMessage = msg
                            )
                        }
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gagal mengimpor file CSV."
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Error(msg),
                            isLoadingLargeDataset = false,
                            datasetLoadProgress = "",
                            datasetLoadFraction = null,
                            snackbarMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun exportCsvToUri(uri: Uri) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val customers = uiState.value.allCustomers
            val csvText = CsvParser.exportCustomersToCsv(customers)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri)?.bufferedWriter()?.use { it.write(csvText) }
                        ?: throw IllegalStateException("Tidak dapat menulis file CSV.")
                }
            }
            result.fold(
                onSuccess = {
                    showSnackbar("File database pelanggan diekspor (${customers.size} baris).")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor CSV.")
                }
            )
        }
    }

    fun exportInspectedCustomersToUri(uri: Uri, asExcel: Boolean) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val allCustomers = uiState.value.allCustomers
            val inspectedCount = allCustomers.count { it.isToCompleted }
            if (inspectedCount == 0) {
                showSnackbar("Belum ada pelanggan TO yang sudah diperiksa untuk diekspor.")
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = if (asExcel) {
                        CsvParser.exportInspectedCustomersToExcelXml(allCustomers)
                    } else {
                        CsvParser.exportInspectedCustomersToCsv(allCustomers)
                    }
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                        ?: throw IllegalStateException("Tidak dapat menulis file ekspor.")
                }
            }
            result.fold(
                onSuccess = {
                    val fmt = if (asExcel) "Excel (.xls)" else "CSV (.csv)"
                    showSnackbar("Laporan $inspectedCount dari ${allCustomers.size} TO diekspor ke $fmt.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor laporan pemeriksaan TO.")
                }
            )
        }
    }

    fun shareInspectedCustomersReport(asExcel: Boolean) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val allCustomers = uiState.value.allCustomers
            val inspectedCount = allCustomers.count { it.isToCompleted }
            if (inspectedCount == 0) {
                showSnackbar("Belum ada pelanggan TO yang sudah diperiksa untuk dibagikan.")
                return@launch
            }
            val app = getApplication<Application>()
            val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val ext = if (asExcel) "xls" else "csv"
            val mimeType = if (asExcel) "application/vnd.ms-excel" else "text/csv"
            val fileName = "report_to_terperiksa_$dateStamp.$ext"

            val shareResult = withContext(Dispatchers.IO) {
                runCatching {
                    val content = if (asExcel) {
                        CsvParser.exportInspectedCustomersToExcelXml(allCustomers)
                    } else {
                        CsvParser.exportInspectedCustomersToCsv(allCustomers)
                    }
                    val reportsDir = File(app.cacheDir, "reports").apply { mkdirs() }
                    reportsDir.listFiles()?.forEach { oldFile ->
                        if (oldFile.isFile) oldFile.delete()
                    }
                    val outFile = File(reportsDir, fileName)
                    outFile.writeText(content, Charsets.UTF_8)
                    FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", outFile)
                }
            }
            shareResult.fold(
                onSuccess = { uri ->
                    LocationAndIntentHelper.shareReportFile(
                        context = app,
                        fileUri = uri,
                        fileName = fileName,
                        mimeType = mimeType
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal menyiapkan file laporan untuk dibagikan.")
                }
            )
        }
    }

    fun quickMarkInspectedToday(customer: Customer) {
        if (!requireAdmin()) return
        submitCustomerInspection(
            customer = customer,
            status = ToInspectionStatus.SUDAH_PERIKSA,
            reason = "Diperiksa oleh Admin"
        )
    }

    fun markCustomerInspectionStatus(
        customer: Customer,
        status: ToInspectionStatus,
        reason: String,
        onDone: (Customer) -> Unit = {}
    ) {
        submitCustomerInspection(
            customer = customer,
            status = status,
            reason = reason,
            onDone = onDone
        )
    }

    fun submitCustomerInspection(
        customer: Customer,
        status: ToInspectionStatus,
        reason: String,
        inspectionPhotoUri: Uri? = null,
        saveAsLocationPhoto: Boolean = true,
        correctedGpsLatLng: Pair<Double, Double>? = null,
        onDone: (Customer) -> Unit = {}
    ) {
        val actor = uiState.value.currentUser ?: return
        if (!canEditInspection(customer, actor)) {
            showSnackbar("Hasil pemeriksaan sudah tersimpan. Hanya Admin yang dapat mengedit hasil pemeriksaan.")
            return
        }
        val cleanReason = reason.trim()
        if (status == ToInspectionStatus.ALASAN_LAIN && cleanReason.isBlank()) {
            showSnackbar("Isi alasan terlebih dahulu untuk pilihan Alasan Lain.")
            return
        }
        val effectiveReason = when (status) {
            ToInspectionStatus.BELUM_DIPERIKSA -> ""
            ToInspectionStatus.SUDAH_PERIKSA -> cleanReason.ifBlank { "Sudah diperiksa di lapangan" }
            ToInspectionStatus.TIDAK_KETEMU -> cleanReason.ifBlank { "Lokasi / pelanggan tidak ketemu" }
            ToInspectionStatus.ALASAN_LAIN -> cleanReason
        }
        val nowMs = System.currentTimeMillis()
        val today = if (status.isCompleted) {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        } else {
            ""
        }

        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }

            val deviceLoc = filterCriteria.value.userLocation
            val photoLat = correctedGpsLatLng?.first ?: deviceLoc?.first ?: customer.latitude
            val photoLng = correctedGpsLatLng?.second ?: deviceLoc?.second ?: customer.longitude

            var nextInspectionPhotoUrl = if (status == ToInspectionStatus.BELUM_DIPERIKSA) "" else customer.inspectionPhotoUrl
            var nextPhotoTs = if (status == ToInspectionStatus.BELUM_DIPERIKSA) 0L else customer.inspectionPhotoTimestampMs
            var nextPhotoLat = if (status == ToInspectionStatus.BELUM_DIPERIKSA) null else customer.inspectionPhotoLat
            var nextPhotoLng = if (status == ToInspectionStatus.BELUM_DIPERIKSA) null else customer.inspectionPhotoLng
            var nextHousePhotoUrl = customer.housePhotoUrl

            if (inspectionPhotoUri != null && status.isCompleted) {
                val stampRes = ImageStorageHelper.encodeStampedInspectionImageToDataUri(
                    context = getApplication(),
                    sourceUri = inspectionPhotoUri,
                    latitude = photoLat,
                    longitude = photoLng,
                    timestampMs = nowMs,
                    tagTitle = "PERIKSA: ${status.label}"
                )
                if (stampRes.isFailure) {
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = stampRes.exceptionOrNull()?.message ?: "Gagal memproses foto pemeriksaan."
                        )
                    }
                    return@launch
                }
                val stamped = stampRes.getOrThrow()
                nextInspectionPhotoUrl = stamped.dataUri
                nextPhotoTs = stamped.timestampMs
                nextPhotoLat = stamped.latitude
                nextPhotoLng = stamped.longitude
                if (saveAsLocationPhoto) {
                    nextHousePhotoUrl = stamped.dataUri
                }
            }

            val nextLat = correctedGpsLatLng?.first ?: customer.latitude
            val nextLng = correctedGpsLatLng?.second ?: customer.longitude
            val nextMapsUrl = if (correctedGpsLatLng != null) {
                String.format(Locale.US, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", correctedGpsLatLng.first, correctedGpsLatLng.second)
            } else {
                customer.mapsUrl
            }

            val updated = customer.copy(
                inspectionStatus = if (status == ToInspectionStatus.BELUM_DIPERIKSA) "" else status.name,
                inspectionReason = effectiveReason,
                inspectedBy = if (status == ToInspectionStatus.BELUM_DIPERIKSA) "" else actor.fullName,
                inspectedAtMs = if (status == ToInspectionStatus.BELUM_DIPERIKSA) 0L else nowMs,
                tanggalTerakhirDiperiksa = today,
                inspectionPhotoUrl = nextInspectionPhotoUrl,
                inspectionPhotoTimestampMs = nextPhotoTs,
                inspectionPhotoLat = nextPhotoLat,
                inspectionPhotoLng = nextPhotoLng,
                housePhotoUrl = nextHousePhotoUrl,
                latitude = nextLat,
                longitude = nextLng,
                mapsUrl = nextMapsUrl,
                gpsCorrected = customer.gpsCorrected || (correctedGpsLatLng != null)
            )

            // Always persist locally + enqueue in durable outbox so field data is never lost
            pendingSyncStore.enqueueUpsert(updated)
            val current = rawCustomersState.value
            val idx = current.indexOfFirst { it.id == updated.id }
            val nextList = if (idx >= 0) {
                current.toMutableList().apply { set(idx, updated) }
            } else {
                current + updated
            }
            applyLoadedCustomers(nextList, sourceLabel = "Petugas", persistLocally = true)

            val flushRes = flushPendingCustomerMutations()
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())

            if (status.isCompleted) {
                val idPel = updated.idPelanggan.ifBlank { updated.id }
                val idSuffix = if (idPel.isNotBlank()) " ($idPel)" else ""
                val event = ToNotificationEvent(
                    id = "insp-$nowMs-${updated.id.take(8)}",
                    title = "TO Dikerjakan: ${status.label}",
                    message = "${actor.fullName} menandai ${updated.name}$idSuffix • ${status.label}\nAlasan: $effectiveReason",
                    addedCount = 1,
                    timestampMs = nowMs,
                    isRead = false,
                    eventType = "TO_INSPECTED",
                    customerId = updated.id,
                    statusLabel = status.label,
                    reason = effectiveReason,
                    actorName = actor.fullName
                )
                if (sqlCfg.isConfigured && networkMonitor.checkConnectivityNow()) {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.insertAdminNotification(
                            config = cfg,
                            workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
                            event = event,
                            idPelanggan = updated.idPelanggan,
                            customerName = updated.name,
                            actorUsername = actor.username
                        )
                    }
                }
                if (actor.role == UserRole.ADMIN) {
                    observedAdminNotifIds = observedAdminNotifIds + event.id
                    chatStore.appendNotification(event)
                    ToNotificationHelper.showToCompletedNotification(
                        context = getApplication(),
                        customerName = updated.name,
                        idPel = idPel,
                        statusLabel = status.label,
                        reason = effectiveReason,
                        actorName = actor.fullName
                    )
                }
            }

            val snackbarMsg = flushRes.fold(
                onSuccess = {
                    if (status.isCompleted) {
                        "Hasil pemeriksaan ${updated.name} tersimpan & otomatis tersinkron ke Turso SQL."
                    } else {
                        "Status TO dikembalikan ke Belum Diperiksa & disinkronkan ke Turso SQL."
                    }
                },
                onFailure = { err ->
                    val detail = err.localizedMessage?.take(80).orEmpty()
                    if (detail.isNotBlank()) {
                        "Pemeriksaan tersimpan lokal & antre upload ke Turso ($detail)."
                    } else {
                        "Pemeriksaan tersimpan lokal & otomatis upload ke Turso saat terhubung."
                    }
                }
            )
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    selectedCustomer = if (it.selectedCustomer?.id == updated.id) updated else it.selectedCustomer,
                    snackbarMessage = snackbarMsg
                )
            }
            onDone(updated)
        }
    }

    fun addCameraLocationPhotoAfterInspection(
        customer: Customer,
        photoUri: Uri,
        onDone: (Customer) -> Unit = {}
    ) {
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val nowMs = System.currentTimeMillis()
            val gps = filterCriteria.value.userLocation
                ?: LocationAndIntentHelper.fetchCurrentLocation(getApplication())
            val stampRes = ImageStorageHelper.encodeStampedInspectionImageToDataUri(
                context = getApplication(),
                sourceUri = photoUri,
                latitude = gps?.first ?: customer.latitude,
                longitude = gps?.second ?: customer.longitude,
                timestampMs = nowMs,
                tagTitle = "FOTO LOKASI TO"
            )
            if (stampRes.isFailure) {
                transientState.update {
                    it.copy(
                        isSavingMutation = false,
                        snackbarMessage = stampRes.exceptionOrNull()?.message ?: "Gagal memproses foto lokasi kamera."
                    )
                }
                return@launch
            }
            val stamped = stampRes.getOrThrow()
            val updated = customer.copy(
                housePhotoUrl = stamped.dataUri,
                inspectionPhotoUrl = customer.inspectionPhotoUrl.ifBlank { stamped.dataUri },
                inspectionPhotoTimestampMs = if (customer.inspectionPhotoTimestampMs > 0L) customer.inspectionPhotoTimestampMs else stamped.timestampMs,
                inspectionPhotoLat = customer.inspectionPhotoLat ?: stamped.latitude,
                inspectionPhotoLng = customer.inspectionPhotoLng ?: stamped.longitude
            )
            pendingSyncStore.enqueueUpsert(updated)
            val current = rawCustomersState.value
            val idx = current.indexOfFirst { it.id == updated.id }
            val nextList = if (idx >= 0) current.toMutableList().apply { set(idx, updated) } else current + updated
            applyLoadedCustomers(nextList, sourceLabel = "Foto Lokasi", persistLocally = true)

            val flushRes = flushPendingCustomerMutations()
            val msg = flushRes.fold(
                onSuccess = { "Foto lokasi kamera (Geotag & Timestamp) disimpan & langsung tersinkron ke Turso SQL." },
                onFailure = { "Foto lokasi disimpan lokal & masuk antrean upload otomatis ke Turso." }
            )
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    selectedCustomer = if (it.selectedCustomer?.id == updated.id) updated else it.selectedCustomer,
                    snackbarMessage = msg
                )
            }
            onDone(updated)
        }
    }

    fun correctCustomerGpsTagging(
        customer: Customer,
        newLat: Double,
        newLng: Double,
        onDone: (Customer) -> Unit = {}
    ) {
        if (newLat !in -90.0..90.0 || newLng !in -180.0..180.0 || (newLat == 0.0 && newLng == 0.0)) {
            showSnackbar("Koordinat GPS koreksi tidak valid.")
            return
        }
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val newMapsUrl = String.format(
                Locale.US,
                "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f",
                newLat,
                newLng
            )
            val updated = customer.copy(
                latitude = newLat,
                longitude = newLng,
                mapsUrl = newMapsUrl,
                gpsCorrected = true
            )
            pendingSyncStore.enqueueUpsert(updated)
            val current = rawCustomersState.value
            val idx = current.indexOfFirst { it.id == updated.id }
            val nextList = if (idx >= 0) current.toMutableList().apply { set(idx, updated) } else current + updated
            applyLoadedCustomers(nextList, sourceLabel = "Koreksi GPS", persistLocally = true)

            val flushRes = flushPendingCustomerMutations()
            val msg = flushRes.fold(
                onSuccess = { "Tagging GPS pelanggan dikoreksi & langsung tersinkron ke Turso SQL." },
                onFailure = { "Koreksi GPS disimpan lokal & antre upload otomatis ke Turso." }
            )
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    selectedCustomer = if (it.selectedCustomer?.id == updated.id) updated else it.selectedCustomer,
                    snackbarMessage = msg
                )
            }
            onDone(updated)
        }
    }

    fun saveCustomer(customer: Customer, isEdit: Boolean, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val finalId = customer.id.ifBlank {
                "to-${customer.idPelanggan.ifBlank { UUID.randomUUID().toString().take(8) }}"
            }
            val savedCustomer = customer.copy(id = finalId)

            pendingSyncStore.enqueueUpsert(savedCustomer)
            val current = rawCustomersState.value
            val idx = current.indexOfFirst { it.id == savedCustomer.id }
            val nextList = if (idx >= 0) {
                current.toMutableList().apply { set(idx, savedCustomer) }
            } else {
                current + savedCustomer
            }
            applyLoadedCustomers(nextList, sourceLabel = "Admin", persistLocally = true)

            val flushRes = flushPendingCustomerMutations()
            val snackbarMsg = flushRes.fold(
                onSuccess = {
                    if (isEdit) {
                        "Data TO diperbarui & langsung terunggah ke Turso SQL."
                    } else {
                        "Data TO baru disimpan & langsung terunggah ke Turso SQL."
                    }
                },
                onFailure = { err ->
                    val cfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                    when {
                        !networkMonitor.checkConnectivityNow() ->
                            "Data TO disimpan lokal & antre upload otomatis ke Turso saat online."
                        !cfg.isConfigured ->
                            "Data TO disimpan lokal & antre upload — atur Auth Token SQL Online di Menu SQL DB."
                        else ->
                            "Data TO disimpan lokal & antre upload otomatis ke Turso (${err.localizedMessage ?: "gangguan jaringan"})."
                    }
                }
            )
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    selectedCustomer = if (isEdit || it.selectedCustomer?.id == savedCustomer.id) savedCustomer else it.selectedCustomer,
                    syncState = if (flushRes.isSuccess) SyncUiState.Success(snackbarMsg) else it.syncState,
                    snackbarMessage = snackbarMsg
                )
            }
            onDone()
        }
    }

    fun deleteCustomer(customer: Customer, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            pendingSyncStore.enqueueDelete(customer.id)

            val nextList = rawCustomersState.value.filterNot { it.id == customer.id }
            rawCustomersState.value = nextList
            val deletedKey = customer.idPelanggan.ifBlank { customer.id }.trim().lowercase()
            if (deletedKey.isNotBlank() && lastObservedCustomerIds.isNotEmpty()) {
                lastObservedCustomerIds = lastObservedCustomerIds - deletedKey
            }
            if (nextList.size <= 5_000) {
                customerDbFileStore.saveCustomersToFile(nextList)
            } else {
                persistCustomersJob?.cancel()
                persistCustomersJob = viewModelScope.launch(Dispatchers.IO) {
                    customerDbFileStore.saveCustomersToFile(nextList)
                }
            }

            val flushRes = flushPendingCustomerMutations()
            val msg = flushRes.fold(
                onSuccess = { "${customer.name} dihapus & langsung tersinkron ke Turso SQL." },
                onFailure = { "${customer.name} dihapus lokal & antre sinkronisasi hapus ke Turso." }
            )
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    selectedCustomer = null,
                    snackbarMessage = msg
                )
            }
            onDone()
        }
    }

    // --- Search, Filter, Map Focus & Location ---

    fun updateSearchQuery(query: String) {
        filterCriteria.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: String) {
        filterCriteria.update { it.copy(selectedCategory = category) }
    }

    fun selectStatusFilter(statusFilter: String) {
        filterCriteria.update { it.copy(statusFilter = statusFilter) }
    }

    fun selectSortOption(option: CustomerSortOption) {
        filterCriteria.update { it.copy(sortOption = option) }
    }

    fun setChatScreenActive(active: Boolean) {
        isChatScreenVisible = active
        if (active) {
            transientState.update { it.copy(unreadChatCount = 0) }
        }
    }

    fun selectCustomer(customer: Customer?) {
        transientState.update { it.copy(selectedCustomer = customer) }
    }

    fun focusCustomerOnMap(customer: Customer) {
        transientState.update {
            it.copy(
                selectedCustomer = customer,
                focusedMapCustomerId = customer.id
            )
        }
    }

    fun clearMapFocus() {
        transientState.update { it.copy(focusedMapCustomerId = null) }
    }

    fun refreshUserLocation() {
        viewModelScope.launch {
            val loc = LocationAndIntentHelper.fetchCurrentLocation(getApplication())
            if (loc != null) {
                updateCurrentUserGpsLocation(loc.first, loc.second, pushToSqlNow = true)
            }
        }
    }

    fun updateCurrentUserGpsLocation(
        latitude: Double,
        longitude: Double,
        pushToSqlNow: Boolean = false
    ) {
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0 || (latitude == 0.0 && longitude == 0.0)) return
        val prev = filterCriteria.value.userLocation
        val movedKm = if (prev != null) {
            LocationAndIntentHelper.distanceKm(prev.first, prev.second, latitude, longitude)
        } else Double.MAX_VALUE

        if (prev == null || movedKm >= 0.005) {
            filterCriteria.update { it.copy(userLocation = latitude to longitude) }
        }

        val currentUser = uiState.value.currentUser ?: return
        val nowMs = System.currentTimeMillis()
        val prevPushed = lastPushedGpsCoords
        val movedFromPushedKm = if (prevPushed != null) {
            LocationAndIntentHelper.distanceKm(prevPushed.first, prevPushed.second, latitude, longitude)
        } else Double.MAX_VALUE

        if (pushToSqlNow || movedFromPushedKm >= 0.012 || (nowMs - lastGpsPushMs) >= 12_000L) {
            lastGpsPushMs = nowMs
            lastPushedGpsCoords = latitude to longitude
            viewModelScope.launch {
                val updatedUser = currentUser.copy(
                    latitude = latitude,
                    longitude = longitude,
                    locationUpdatedAtMs = nowMs,
                    lastSeenEpochMs = nowMs
                )
                persistUsersLocallyIfChanged(upsertUserInList(accountDbStore.accountsFlow.value, updatedUser))
                val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                if (sqlCfg.isConfigured && networkMonitor.checkConnectivityNow()) {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.touchUserPresenceInSql(cfg, currentUser.id, latitude, longitude)
                    }
                }
            }
        }
    }

    // --- Online SQL Community Chat & Presence ---

    fun sendChatMessage(
        rawText: String,
        isQuestion: Boolean,
        referencedCustomer: Customer?,
        replyTo: ChatMessage? = null,
        imageUri: Uri? = null,
        fileUri: Uri? = null
    ) {
        if (!requireOnline()) return
        val sender = uiState.value.currentUser ?: return
        val cleanText = rawText.trim()
        if (cleanText.isBlank() && imageUri == null && fileUri == null) return

        if (uiState.value.chatConfig.isChatDisabled && sender.role != UserRole.ADMIN) {
            showSnackbar("Chat sedang dinonaktifkan sementara oleh Admin.")
            return
        }

        val activeUsernames = uiState.value.activeUsers.map { it.username.lowercase(Locale.US) }.toSet()
        val parsedMentions = MENTION_REGEX.findAll(cleanText)
            .map { it.groupValues[1].lowercase(Locale.US) }
            .filter { it in activeUsernames }
            .distinct()
            .toList()

        viewModelScope.launch {
            val encodedImage = if (imageUri != null) {
                val res = ImageStorageHelper.encodeImageToDataUri(
                    context = getApplication(),
                    sourceUri = imageUri,
                    maxDimensionPx = 640,
                    quality = 70
                )
                if (res.isFailure) {
                    showSnackbar(res.exceptionOrNull()?.message ?: "Gagal memproses foto untuk dikirim.")
                    return@launch
                }
                res.getOrThrow()
            } else {
                ""
            }

            val encodedFile = if (fileUri != null) {
                transientState.update { it.copy(isSavingMutation = true) }
                val res = FileAttachmentHelper.encodeAttachmentToDataUri(
                    context = getApplication(),
                    uri = fileUri
                )
                transientState.update { it.copy(isSavingMutation = false) }
                if (res.isFailure) {
                    showSnackbar(res.exceptionOrNull()?.message ?: "Gagal memproses file lampiran (maks. 10 MB).")
                    return@launch
                }
                res.getOrThrow()
            } else null

            val now = System.currentTimeMillis()
            val quotedReplyPreview = replyTo?.let { r ->
                r.message.ifBlank {
                    when {
                        r.hasFileAttachment -> "📎 ${r.fileName}"
                        r.imageUrl.isNotBlank() -> "📷 Foto"
                        else -> ""
                    }
                }.take(120)
            }.orEmpty()
            val message = ChatMessage(
                id = "msg-$now-${sender.id.take(8)}",
                senderId = sender.id,
                senderName = sender.fullName,
                senderUsername = sender.username,
                senderRole = sender.role,
                senderPhotoUri = sender.profilePhotoUri,
                message = cleanText,
                imageUrl = encodedImage,
                isQuestion = isQuestion,
                referencedIdPel = referencedCustomer?.let { it.idPelanggan.ifBlank { it.id } }.orEmpty(),
                referencedCustomerName = referencedCustomer?.name.orEmpty(),
                replyToMessageId = replyTo?.id.orEmpty(),
                replyToSenderName = replyTo?.senderName.orEmpty(),
                replyToSenderUsername = replyTo?.senderUsername.orEmpty(),
                replyToText = quotedReplyPreview,
                mentionedUsernames = parsedMentions,
                timestampMs = now,
                fileName = encodedFile?.fileName.orEmpty(),
                fileMimeType = encodedFile?.mimeType.orEmpty(),
                fileSizeBytes = encodedFile?.sizeBytes ?: 0L,
                fileDataUrl = encodedFile?.dataUrl.orEmpty()
            )

            // Optimistic local append for instant zero-delay feedback
            observedChatMessageIds = observedChatMessageIds + message.id
            val updatedMessages = chatStore.messagesFlow.value + message
            chatStore.saveMessages(updatedMessages)

            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val (resolvedCfg, pushRes) = withContext(Dispatchers.IO) {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.upsertChatMessage(cfg, CustomerUiState.DEFAULT_WORKSPACE_ID, message)
                    }
                }
                pushRes.onFailure { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal mengirim pesan ke Database SQL Online.")
                }
                launch(Dispatchers.IO) {
                    sqlRepo.touchUserPresenceInSql(resolvedCfg, sender.id)
                }
            }
        }
    }

    fun clearAllChatMessages() {
        if (!requireAdmin() || !requireOnline()) return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val count = chatStore.messagesFlow.value.size
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val (_, res) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.clearChatMessages(cfg, CustomerUiState.DEFAULT_WORKSPACE_ID)
                }
                if (res.isFailure) {
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = res.exceptionOrNull()?.localizedMessage
                                ?: "Gagal membersihkan riwayat chat di SQL."
                        )
                    }
                    return@launch
                }
            }
            observedChatMessageIds = emptySet()
            chatStore.saveMessages(emptyList())
            transientState.update {
                it.copy(
                    isSavingMutation = false,
                    unreadChatCount = 0,
                    snackbarMessage = "Seluruh riwayat chat ($count pesan) dibersihkan oleh Admin."
                )
            }
        }
    }

    fun setChatDisabled(disabled: Boolean) {
        if (!requireAdmin() || !requireOnline()) return
        val admin = uiState.value.currentUser ?: return
        viewModelScope.launch {
            val notice = if (disabled) {
                "Chat dinonaktifkan sementara oleh Admin (${admin.fullName})."
            } else {
                "Chat aktif kembali."
            }
            val nextCfg = ChatCommunityState(
                isChatDisabled = disabled,
                disabledBy = admin.fullName,
                disabledNotice = notice,
                updatedAtMs = System.currentTimeMillis()
            )
            chatStore.saveChatConfig(nextCfg)
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                executeWithSqlAuthFallback(sqlCfg) { cfg ->
                    sqlRepo.upsertChatSettingsInSql(cfg, CustomerUiState.DEFAULT_WORKSPACE_ID, nextCfg)
                }
            }
            showSnackbar(
                if (disabled) "Chat dinonaktifkan sementara untuk pengguna."
                else "Chat diaktifkan kembali."
            )
        }
    }

    fun refreshChatNow() {
        if (!requireOnline()) return
        val currentUser = uiState.value.currentUser ?: return
        viewModelScope.launch {
            transientState.update { it.copy(presenceNowMs = System.currentTimeMillis()) }
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID
                val (_, usersRes, chatRes, cfgRes) = coroutineScope {
                    val pDef = async { sqlRepo.touchUserPresenceInSql(sqlCfg, currentUser.id) }
                    val uDef = async { executeWithSqlAuthFallback(sqlCfg) { cfg -> sqlRepo.fetchUsersFromSql(cfg) }.second }
                    val cDef = async { executeWithSqlAuthFallback(sqlCfg) { cfg -> sqlRepo.fetchChatMessagesFromSql(cfg, wsId) }.second }
                    val sDef = async { executeWithSqlAuthFallback(sqlCfg) { cfg -> sqlRepo.fetchChatSettingsFromSql(cfg, wsId) }.second }
                    QuadResult(pDef.await(), uDef.await(), cDef.await(), sDef.await())
                }
                usersRes.onSuccess { remoteUsers ->
                    if (remoteUsers.isNotEmpty()) persistUsersLocallyIfChanged(remoteUsers)
                }
                chatRes.onSuccess { msgs ->
                    processSyncedChatMessages(msgs, currentUser = currentUser, isInitialLoad = !hasInitializedChatBaseline)
                }
                cfgRes.onSuccess { cfg -> chatStore.saveChatConfig(cfg) }
            }
        }
    }

    fun markToNotificationsRead() {
        viewModelScope.launch {
            chatStore.markAllNotificationsRead()
        }
    }

    fun clearToNotifications() {
        viewModelScope.launch {
            chatStore.clearNotifications()
        }
    }

    private suspend fun processSyncedChatMessages(
        remoteMsgs: List<ChatMessage>,
        currentUser: UserAccount,
        isInitialLoad: Boolean
    ) {
        val currentIds = remoteMsgs.map { it.id }.toSet()
        if (!isInitialLoad && hasInitializedChatBaseline) {
            val newMessages = remoteMsgs.filter { msg ->
                msg.id !in observedChatMessageIds &&
                    msg.senderId != currentUser.id &&
                    !msg.senderUsername.equals(currentUser.username, ignoreCase = true)
            }
            notifyIncomingChatMessages(newMessages, currentUser)
        }
        hasInitializedChatBaseline = true
        observedChatMessageIds = currentIds
        chatStore.saveMessages(remoteMsgs)
    }

    private fun notifyIncomingChatMessages(
        newMessages: List<ChatMessage>,
        currentUser: UserAccount
    ) {
        if (newMessages.isEmpty()) return
        val latest = newMessages.last()
        val myUsername = currentUser.username.trim().lowercase(Locale.US)
        val isMentionOrReply = newMessages.any { m ->
            m.mentionedUsernames.any { it.equals(myUsername, ignoreCase = true) } ||
                m.message.contains("@$myUsername", ignoreCase = true) ||
                m.replyToSenderUsername.equals(myUsername, ignoreCase = true)
        }
        val previewBody = latest.message.ifBlank {
            when {
                latest.hasFileAttachment -> "📎 Mengirim file: ${latest.fileName}"
                latest.imageUrl.isNotBlank() -> "📷 Mengirim foto"
                else -> "Pesan baru"
            }
        }
        if (!isChatScreenVisible) {
            transientState.update {
                it.copy(
                    unreadChatCount = (it.unreadChatCount + newMessages.size).coerceAtMost(99),
                    snackbarMessage = "💬 ${latest.senderName}: ${previewBody.take(70)}"
                )
            }
            ToNotificationHelper.showNewChatNotification(
                context = getApplication(),
                senderName = latest.senderName,
                messageText = previewBody,
                isMentionOrReply = isMentionOrReply
            )
        }
    }

    private suspend fun syncAdminInspectionNotifications(
        sqlCfg: OnlineSqlConfig,
        isInitialLoad: Boolean
    ) {
        sqlRepo.fetchAdminNotifications(sqlCfg, CustomerUiState.DEFAULT_WORKSPACE_ID).onSuccess { remoteEvents ->
            val existingIds = chatStore.notificationsFlow.value.map { it.id }.toSet() + observedAdminNotifIds
            val unseen = remoteEvents.filter { it.id !in existingIds }
            observedAdminNotifIds = observedAdminNotifIds + remoteEvents.map { it.id }.toSet()
            if (unseen.isNotEmpty()) {
                unseen.sortedBy { it.timestampMs }.forEach { ev ->
                    chatStore.appendNotification(ev)
                }
                if (!isInitialLoad) {
                    val latest = unseen.maxByOrNull { it.timestampMs }
                    if (latest != null) {
                        ToNotificationHelper.showToCompletedNotification(
                            context = getApplication(),
                            customerName = latest.title.removePrefix("TO Dikerjakan: "),
                            idPel = "",
                            statusLabel = latest.statusLabel,
                            reason = latest.reason,
                            actorName = latest.actorName
                        )
                    }
                }
            }
        }
    }

    /**
     * Near-instant incremental chat polling (1.5s when Chat tab is active, 3.5s in background tabs)
     * transferring zero payload when no new messages exist.
     */
    private fun startFastChatSyncLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(if (isChatScreenVisible) 1_500L else 3_500L)
                val user = uiState.value.currentUser ?: continue
                if (!networkMonitor.checkConnectivityNow()) continue
                val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                if (!sqlCfg.isConfigured) continue

                val existingMsgs = chatStore.messagesFlow.value
                val maxKnownTs = existingMsgs.maxOfOrNull { it.timestampMs } ?: 0L
                val wsId = CustomerUiState.DEFAULT_WORKSPACE_ID

                sqlRepo.fetchChatDeltaAndSettingsFromSql(
                    config = sqlCfg,
                    workspaceId = wsId,
                    afterTimestampMs = maxKnownTs
                ).onSuccess { delta ->
                    delta.chatSettings?.let { cfg ->
                        if (cfg != chatStore.chatConfigFlow.value) {
                            chatStore.saveChatConfig(cfg)
                        }
                    }

                    if (delta.remoteTotalCount == 0 && existingMsgs.isNotEmpty()) {
                        observedChatMessageIds = emptySet()
                        hasInitializedChatBaseline = true
                        chatStore.saveMessages(emptyList())
                        transientState.update { it.copy(unreadChatCount = 0) }
                        return@onSuccess
                    }

                    if (delta.newMessages.isNotEmpty()) {
                        val existingById = existingMsgs.associateBy { it.id }
                        val trulyNew = delta.newMessages.filter { it.id !in existingById }
                        if (trulyNew.isNotEmpty()) {
                            val merged = (existingMsgs + trulyNew)
                                .distinctBy { it.id }
                                .sortedBy { it.timestampMs }
                                .takeLast(300)
                            val unseenFromOthers = trulyNew.filter { msg ->
                                msg.id !in observedChatMessageIds &&
                                    msg.senderId != user.id &&
                                    !msg.senderUsername.equals(user.username, ignoreCase = true)
                            }
                            if (hasInitializedChatBaseline) {
                                notifyIncomingChatMessages(unseenFromOthers, user)
                            }
                            hasInitializedChatBaseline = true
                            observedChatMessageIds = merged.map { it.id }.toSet()
                            chatStore.saveMessages(merged)
                        }
                    }
                }
            }
        }
    }

    private fun startOnlinePresenceSyncLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(8_000L)
                if (!networkMonitor.checkConnectivityNow()) continue
                val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                if (!sqlCfg.isConfigured) continue

                val user = uiState.value.currentUser
                if (user == null) {
                    if (!hasSyncedSqlOnStartup &&
                        bootstrapJob?.isActive != true &&
                        preLoginSyncJob?.isActive != true &&
                        !customerSyncMutex.isLocked
                    ) {
                        val (_, usersRes) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
                            sqlRepo.fetchUsersFromSql(cfg)
                        }
                        usersRes.onSuccess { remoteUsers ->
                            if (remoteUsers.isNotEmpty()) persistUsersLocallyIfChanged(remoteUsers)
                        }
                        preLoginSyncJob = viewModelScope.launch {
                            syncFullDatabasePreLogin(sqlCfg)
                        }
                    }
                    continue
                }

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastPresenceTickUiMs >= 25_000L) {
                    lastPresenceTickUiMs = nowMs
                    transientState.update { it.copy(presenceNowMs = nowMs) }
                }

                pendingSyncStore.ensureLoaded()
                if (pendingSyncStore.pendingMutationsFlow.value.isNotEmpty() && !customerSyncMutex.isLocked) {
                    flushPendingCustomerMutations(sqlCfg)
                }

                val loc = filterCriteria.value.userLocation
                val (_, usersMetaPair, _) = coroutineScope {
                    val touchDef = async {
                        sqlRepo.touchUserPresenceInSql(sqlCfg, user.id, loc?.first, loc?.second)
                    }
                    val usersMetaDef = async {
                        executeWithSqlAuthFallback(sqlCfg) { cfg ->
                            sqlRepo.fetchUsersAndCustomerMetaFromSql(cfg)
                        }
                    }
                    val notifDef = async {
                        if (user.role == UserRole.ADMIN) {
                            syncAdminInspectionNotifications(sqlCfg, isInitialLoad = false)
                        }
                    }
                    Triple(touchDef.await(), usersMetaDef.await(), notifDef.await())
                }

                val (resolvedCfg, presenceMetaRes) = usersMetaPair
                presenceMetaRes.onSuccess { bundle ->
                    if (bundle.users.isNotEmpty()) {
                        persistUsersLocallyIfChanged(bundle.users)
                    }
                    val remoteMeta = bundle.customerMeta
                    val localCount = rawCustomersState.value.size
                    val knownCursor = if (resolvedCfg.syncedSchemaVersion < SqlDatabasePreferencesStore.CURRENT_CUSTOMER_SCHEMA_VERSION) {
                        lastCustomerDeltaSyncMs = 0L
                        0L
                    } else {
                        maxOf(lastCustomerDeltaSyncMs, resolvedCfg.lastCustomerCursorMs)
                    }
                    if (!customerSyncMutex.isLocked) {
                        val needsBootstrapRecovery = !hasSyncedSqlOnStartup
                        val needsSeedToRemote = remoteMeta.totalCount == 0 && localCount > 0
                        val needsCountSync = remoteMeta.totalCount > 0 && remoteMeta.totalCount != localCount
                        val needsFullOrSchemaSync = remoteMeta.totalCount > 0 && knownCursor == 0L
                        val needsDeltaSync = remoteMeta.totalCount > 0 &&
                            !needsCountSync &&
                            knownCursor > 0L &&
                            remoteMeta.maxUpdatedAtMs > knownCursor
                        if (needsBootstrapRecovery || needsSeedToRemote || needsCountSync || needsFullOrSchemaSync || needsDeltaSync) {
                            syncCustomersSmartFromSql(
                                initialCfg = resolvedCfg,
                                showProgressUi = false,
                                notifyNewTo = hasSyncedSqlOnStartup
                            ).onSuccess { msg ->
                                hasSyncedSqlOnStartup = true
                                if (uiState.value.syncState is SyncUiState.Error) {
                                    transientState.update { it.copy(syncState = SyncUiState.Success(msg)) }
                                }
                            }
                        }
                    }
                    checkForGitHubAppUpdate(manual = false)
                }
            }
        }
    }

    // --- GitHub Auto-Update, Changelog (Bahasa Indonesia) & App Resume Sync ---

    fun onAppForegrounded() {
        val now = System.currentTimeMillis()
        if (now - lastForegroundSyncMs < 10_000L) return
        lastForegroundSyncMs = now
        if (!networkMonitor.checkConnectivityNow()) return

        viewModelScope.launch {
            val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
            if (sqlCfg.isConfigured) {
                syncAppSettingsFromSql(sqlCfg)
                if (!customerSyncMutex.isLocked) {
                    if (uiState.value.currentUser != null) {
                        syncCustomersSmartFromSql(
                            initialCfg = sqlCfg,
                            showProgressUi = false,
                            notifyNewTo = hasSyncedSqlOnStartup
                        ).onSuccess { msg ->
                            hasSyncedSqlOnStartup = true
                            if (uiState.value.syncState !is SyncUiState.Loading) {
                                transientState.update { it.copy(syncState = SyncUiState.Success(msg)) }
                            }
                        }
                    } else {
                        flushPendingCustomerMutations(sqlCfg)
                    }
                }
            }
            checkForGitHubAppUpdate(manual = false)
        }
    }

    private suspend fun syncAppSettingsFromSql(sqlCfg: OnlineSqlConfig) {
        if (!sqlCfg.isConfigured) return
        val (_, res) = executeWithSqlAuthFallback(sqlCfg) { cfg ->
            sqlRepo.fetchAppSettingsFromSql(cfg)
        }
        res.onSuccess { settings ->
            val remoteRepo = SqlDatabasePreferencesStore.sanitizeGithubRepo(settings[APP_SETTING_GITHUB_REPO])
            if (remoteRepo.isNotBlank()) {
                sqlPrefsStore.saveGithubRepo(remoteRepo)
            }
        }
    }

    fun updateGithubRepoConfig(rawRepo: String, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        val sanitized = SqlDatabasePreferencesStore.sanitizeGithubRepo(rawRepo)
        if (sanitized.isBlank() && rawRepo.isNotBlank()) {
            showSnackbar("Format repo GitHub tidak valid. Gunakan owner/repo atau URL GitHub.")
            return
        }
        viewModelScope.launch {
            sqlPrefsStore.saveGithubRepo(sanitized)
            if (networkMonitor.checkConnectivityNow()) {
                val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                if (sqlCfg.isConfigured) {
                    executeWithSqlAuthFallback(sqlCfg) { cfg ->
                        sqlRepo.upsertAppSettingInSql(cfg, APP_SETTING_GITHUB_REPO, sanitized)
                    }
                }
            }
            if (sanitized.isNotBlank()) {
                showSnackbar("Repositori GitHub update ($sanitized) disimpan ke Turso & memeriksa rilis terbaru…")
                checkForGitHubAppUpdate(manual = true)
            } else {
                transientState.update { it.copy(availableAppUpdate = null, showAppUpdateDialog = false) }
                showSnackbar("Pengaturan repositori GitHub dihapus.")
            }
            onDone()
        }
    }

    fun openAppUpdateDialog() {
        val currentUpdate = transientState.value.availableAppUpdate
        if (currentUpdate != null) {
            transientState.update { it.copy(showAppUpdateDialog = true) }
        } else {
            checkForGitHubAppUpdate(manual = true)
        }
    }

    fun dismissAppUpdateDialog() {
        val tag = transientState.value.availableAppUpdate?.tagName.orEmpty()
        transientState.update { it.copy(showAppUpdateDialog = false) }
        if (tag.isNotBlank()) {
            viewModelScope.launch {
                sqlPrefsStore.dismissReleaseTag(tag)
            }
        }
    }

    fun checkForGitHubAppUpdate(manual: Boolean = false) {
        if (transientState.value.isCheckingAppUpdate) return
        if (!networkMonitor.checkConnectivityNow()) {
            if (manual) showSnackbar("Membutuhkan koneksi internet untuk memeriksa pembaruan GitHub.")
            return
        }
        viewModelScope.launch {
            val prefs = sqlPrefsStore.appUpdatePrefsFlow.first()
            val nowMs = System.currentTimeMillis()
            if (!manual && prefs.lastCheckEpochMs > 0L && (nowMs - prefs.lastCheckEpochMs) < UPDATE_CHECK_INTERVAL_MS) {
                return@launch
            }

            var repoSlug = prefs.githubRepo
            if (repoSlug.isBlank()) {
                val sqlCfg = ensureSqlConfigReady(sqlPrefsStore.sqlConfigFlow.first())
                if (sqlCfg.isConfigured) {
                    syncAppSettingsFromSql(sqlCfg)
                    repoSlug = sqlPrefsStore.appUpdatePrefsFlow.first().githubRepo
                }
            }
            if (repoSlug.isBlank()) {
                if (manual) {
                    showSnackbar("Atur repositori GitHub (contoh: nama/repo) terlebih dahulu di Menu Admin → Database SQL.")
                }
                return@launch
            }

            transientState.update { it.copy(isCheckingAppUpdate = true) }
            val result = updateChecker.fetchLatestRelease(repoSlug)
            sqlPrefsStore.recordUpdateCheckedNow()

            result.fold(
                onSuccess = { release ->
                    val isNewer = release != null && GitHubUpdateChecker.isRemoteReleaseNewer(
                        remote = release,
                        localVersionName = BuildConfig.VERSION_NAME,
                        localVersionCode = BuildConfig.VERSION_CODE
                    )
                    if (isNewer && release != null) {
                        val latestPrefs = sqlPrefsStore.appUpdatePrefsFlow.first()
                        val shouldNotify = latestPrefs.lastNotifiedReleaseTag != release.tagName
                        if (shouldNotify) {
                            sqlPrefsStore.markReleaseNotified(release.tagName)
                            val updateEvent = ToNotificationEvent(
                                id = "upd-${release.tagName}",
                                title = "Pembaruan Aplikasi TOPCER ${release.displayVersionLabel}",
                                message = release.changelogIndonesian,
                                addedCount = 1,
                                timestampMs = System.currentTimeMillis(),
                                isRead = false,
                                eventType = "APP_UPDATE",
                                statusLabel = release.displayVersionLabel
                            )
                            chatStore.appendNotification(updateEvent)
                            ToNotificationHelper.showAppUpdateNotification(
                                context = getApplication(),
                                versionLabel = release.displayVersionLabel,
                                changelogIndonesian = release.changelogIndonesian
                            )
                        }
                        val autoShowDialog = manual || latestPrefs.dismissedReleaseTag != release.tagName
                        transientState.update {
                            it.copy(
                                isCheckingAppUpdate = false,
                                availableAppUpdate = release,
                                showAppUpdateDialog = if (autoShowDialog) true else it.showAppUpdateDialog
                            )
                        }
                    } else {
                        transientState.update {
                            it.copy(
                                isCheckingAppUpdate = false,
                                availableAppUpdate = null,
                                showAppUpdateDialog = false,
                                snackbarMessage = if (manual) {
                                    "Aplikasi sudah menggunakan versi terbaru (v${BuildConfig.VERSION_NAME})."
                                } else {
                                    it.snackbarMessage
                                }
                            )
                        }
                    }
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isCheckingAppUpdate = false,
                            snackbarMessage = if (manual) {
                                err.localizedMessage ?: "Gagal memeriksa pembaruan GitHub."
                            } else {
                                it.snackbarMessage
                            }
                        )
                    }
                }
            )
        }
    }

    private suspend fun persistUsersLocallyIfChanged(users: List<UserAccount>) {
        val sorted = users.sortedBy { it.fullName.lowercase() }
        if (accountDbStore.accountsFlow.value == sorted) return
        accountDbStore.saveAccounts(sorted)
        authStore.saveUsers(sorted)
    }

    private suspend fun persistUsersLocally(users: List<UserAccount>) {
        val sorted = users.sortedBy { it.fullName.lowercase() }
        accountDbStore.saveAccounts(sorted)
        authStore.saveUsers(sorted)
    }

    private suspend fun updateSqlAccountCountsIfConfigured(
        cfg: OnlineSqlConfig,
        users: List<UserAccount>
    ) {
        if (!cfg.isConfigured) return
        val adminsCount = users.count { it.role == UserRole.ADMIN && it.isActive }
        sqlPrefsStore.saveSyncStats(
            adminsCount = adminsCount,
            usersCount = users.size,
            customersCount = uiState.value.allCustomers.size,
            statusMessage = "Akun tersinkron ke SQL ($adminsCount admin, ${users.size} user)"
        )
    }

    private fun upsertUserInList(list: List<UserAccount>, user: UserAccount): List<UserAccount> {
        val mutable = list.toMutableList()
        val idx = mutable.indexOfFirst { it.id == user.id }
        if (idx >= 0) {
            mutable[idx] = user
        } else {
            mutable.add(user)
        }
        return mutable.sortedBy { it.fullName.lowercase() }
    }

    private fun buildSqlUserRecords(users: List<UserAccount>): List<SqlUserRecord> {
        val defaultGrantor = users.firstOrNull { it.role == UserRole.ADMIN && it.isActive }?.id ?: "admin"
        return users.map { u -> u.toSqlRecord(grantedBy = defaultGrantor) }
    }

    private fun UserAccount.toSqlRecord(grantedBy: String): SqlUserRecord {
        val now = System.currentTimeMillis()
        val syntheticEmail = "${username.trim().lowercase(Locale.US)}@ceko.local"
        return SqlUserRecord(
            uid = id,
            email = syntheticEmail,
            fullName = fullName,
            username = username,
            passwordHash = passwordHash,
            role = role,
            isActive = isActive,
            photoUrl = profilePhotoUri,
            workspaceId = CustomerUiState.DEFAULT_WORKSPACE_ID,
            lastSeenMs = lastSeenEpochMs,
            createdAtMs = createdAtMs,
            updatedAtMs = now,
            grantedBy = grantedBy
        )
    }

    private suspend fun recordAndNotifyNewTo(added: List<Customer>, sourceLabel: String) {
        if (added.isEmpty()) return
        val preview = added.take(3).joinToString(", ") { c ->
            val idPel = c.idPelanggan.ifBlank { c.id }
            if (idPel.isNotBlank()) "${c.name} ($idPel)" else c.name
        }
        val extra = if (added.size > 3) " +${added.size - 3} lainnya" else ""
        val event = ToNotificationEvent(
            id = "notif-${System.currentTimeMillis()}",
            title = if (added.size == 1) "Data TO Baru Ditambahkan" else "${added.size} Data TO Baru Ditambahkan",
            message = "Ditambahkan di $sourceLabel: $preview$extra",
            addedCount = added.size,
            timestampMs = System.currentTimeMillis(),
            isRead = false
        )
        chatStore.appendNotification(event)
        ToNotificationHelper.showNewToAddedNotification(getApplication(), added, sourceLabel)
    }

    private fun requireOnline(): Boolean {
        if (!networkMonitor.checkConnectivityNow()) {
            showSnackbar("Membutuhkan koneksi internet aktif untuk melanjutkan.")
            return false
        }
        return true
    }

    private fun requireAdmin(): Boolean {
        if (uiState.value.currentUser?.role != UserRole.ADMIN) {
            showSnackbar("Akses ditolak. Fitur ini hanya untuk Admin.")
            return false
        }
        return true
    }

    private fun showSnackbar(message: String) {
        transientState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        transientState.update { it.copy(snackbarMessage = null) }
    }

    companion object {
        private val USERNAME_REGEX = Regex("^[a-zA-Z0-9._-]{3,32}$")
        private val MENTION_REGEX = Regex("@([a-zA-Z0-9._-]{3,32})")
        private const val APP_SETTING_GITHUB_REPO = "github_repo"
        private const val UPDATE_CHECK_INTERVAL_MS = 15L * 60L * 1000L

        fun canEditInspection(customer: Customer, user: UserAccount?): Boolean {
            if (!customer.isToCompleted) return true
            return user?.role == UserRole.ADMIN
        }
    }
}

private data class QuadResult<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
