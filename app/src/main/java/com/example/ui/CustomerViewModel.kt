package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.FirestoreDatabaseRepository
import com.example.data.firebase.FirestoreWorkspace
import com.example.data.firebase.FirestoreWorkspaceInvite
import com.example.data.firebase.WorkspaceBootstrapResult
import com.example.data.gsheet.CsvParser
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.data.local.AccountDatabaseFileStore
import com.example.data.local.ChatCommunityStore
import com.example.data.local.CustomerDatabaseFileStore
import com.example.data.local.OnlineSqlConfig
import com.example.data.local.SheetPreferencesStore
import com.example.data.local.SqlDatabasePreferencesStore
import com.example.data.sql.OnlineSqlRepository
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.CustomerSortOption
import com.example.model.SheetConfig
import com.example.model.SheetDiagnostics
import com.example.model.ToNotificationEvent
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.ImageStorageHelper
import com.example.util.LocationAndIntentHelper
import com.example.util.NetworkMonitor
import com.example.util.ToNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface SyncUiState {
    data object Idle : SyncUiState
    data object Loading : SyncUiState
    data class Success(val message: String) : SyncUiState
    data class Error(val message: String) : SyncUiState
}

data class CustomerUiState(
    val isNetworkOnline: Boolean = true,
    val isAuthInitialized: Boolean = false,
    val pendingWorkspaceApproval: WorkspaceBootstrapResult.PendingAccess? = null,
    val activeWorkspaceId: String = "",
    val currentUser: UserAccount? = null,
    val hasAnyAdmin: Boolean = false,
    val users: List<UserAccount> = emptyList(),
    val pendingInvites: List<FirestoreWorkspaceInvite> = emptyList(),
    val onlineUserIds: Set<String> = emptySet(),
    val sqlConfig: OnlineSqlConfig = OnlineSqlConfig(),
    val customerDbFileName: String = CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME,
    val chatMessages: List<ChatMessage> = emptyList(),
    val chatConfig: ChatCommunityState = ChatCommunityState(),
    val toNotifications: List<ToNotificationEvent> = emptyList(),
    val authError: String? = null,
    val isAuthLoading: Boolean = false,
    val config: SheetConfig = SheetConfig(),
    val allCustomers: List<Customer> = emptyList(),
    val filteredCustomers: List<Customer> = emptyList(),
    val categories: List<String> = listOf("Semua"),
    val searchQuery: String = "",
    val selectedCategory: String = "Semua",
    val sortOption: CustomerSortOption = CustomerSortOption.NAME_ASC,
    val userLocation: Pair<Double, Double>? = null,
    val selectedCustomer: Customer? = null,
    val focusedMapCustomerId: String? = null,
    val syncState: SyncUiState = SyncUiState.Idle,
    val isSavingMutation: Boolean = false,
    val snackbarMessage: String? = null
) {
    val mappedCount: Int get() = allCustomers.count { it.hasValidCoordinates }
    val isAdmin: Boolean get() = currentUser?.role == UserRole.ADMIN
    val activeUsers: List<UserAccount> get() = users.filter { it.isActive }
    val totalActiveUsersCount: Int get() = activeUsers.size
    val onlineUsers: List<UserAccount> get() = activeUsers.filter { onlineUserIds.contains(it.id) }
    val onlineUsersCount: Int get() = onlineUsers.size
    val onlineAdminsCount: Int get() = onlineUsers.count { it.role == UserRole.ADMIN }
    val totalAdminsCount: Int get() = activeUsers.count { it.role == UserRole.ADMIN }
    val unreadToNotificationCount: Int get() = toNotifications.count { !it.isRead }
}

private data class FilterCriteria(
    val searchQuery: String,
    val selectedCategory: String,
    val sortOption: CustomerSortOption,
    val userLocation: Pair<Double, Double>?
)

private data class TransientUiState(
    val isAuthInitialized: Boolean = false,
    val pendingWorkspaceApproval: WorkspaceBootstrapResult.PendingAccess? = null,
    val presenceNowMs: Long = System.currentTimeMillis(),
    val authError: String? = null,
    val isAuthLoading: Boolean = false,
    val selectedCustomer: Customer? = null,
    val focusedMapCustomerId: String? = null,
    val syncState: SyncUiState = SyncUiState.Idle,
    val isSavingMutation: Boolean = false,
    val snackbarMessage: String? = null
)

private data class FirestoreWorkspaceBundle(
    val workspace: FirestoreWorkspace? = null,
    val members: List<UserAccount> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val invites: List<FirestoreWorkspaceInvite> = emptyList()
)

private data class CombinedAuxInputs(
    val filters: FilterCriteria,
    val transient: TransientUiState,
    val isNetworkOnline: Boolean,
    val sqlConfig: OnlineSqlConfig
)

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerViewModel(
    application: Application,
    private val firestoreRepo: FirestoreDatabaseRepository,
    private val authenticatedUid: String
) : AndroidViewModel(application) {

    private val networkMonitor = NetworkMonitor(application.applicationContext)
    private val sqlRepo = OnlineSqlRepository()
    private val sqlPrefsStore = SqlDatabasePreferencesStore(application.applicationContext)
    private val store = SheetPreferencesStore(application.applicationContext)
    private val customerDbFileStore = CustomerDatabaseFileStore(application.applicationContext)
    private val chatStore = ChatCommunityStore(application.applicationContext)

    private val bootstrapState = MutableStateFlow<WorkspaceBootstrapResult.Ready?>(null)
    private val filterCriteria = MutableStateFlow(
        FilterCriteria(
            searchQuery = "",
            selectedCategory = "Semua",
            sortOption = CustomerSortOption.NAME_ASC,
            userLocation = null
        )
    )
    private val transientState = MutableStateFlow(TransientUiState())

    private var hasCompletedInitialCustomerSeedCheck = false
    private var lastSyncedMemberSet: Set<String> = emptySet()
    private var lastObservedCustomerIds: Set<String> = emptySet()
    private var hasObservedFirstCustomerSnapshot = false
    private var lastNotifiedRemoteBatchAtMs: Long = 0L
    private var hasSyncedSqlOnSessionStart = false

    private fun <T> Flow<T>.unwrapFirestoreErrors(fallback: T): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        val msg = rootError.localizedMessage ?: rootError.message ?: "Gagal membaca data Database Online."
        transientState.update { it.copy(syncState = SyncUiState.Error(msg)) }
        emit(fallback)
    }

    private val workspaceBundleFlow: Flow<FirestoreWorkspaceBundle> = bootstrapState
        .flatMapLatest { ready ->
            if (ready == null) {
                flowOf(FirestoreWorkspaceBundle())
            } else {
                val wsId = ready.workspaceId
                val invitesFlow: Flow<List<FirestoreWorkspaceInvite>> =
                    if (ready.role == UserRole.ADMIN) {
                        firestoreRepo.observeMyInvites().unwrapFirestoreErrors(emptyList())
                    } else {
                        flowOf(emptyList())
                    }

                combine(
                    firestoreRepo.observeWorkspace(wsId).unwrapFirestoreErrors(null),
                    firestoreRepo.observeMembers(wsId).unwrapFirestoreErrors(emptyList()),
                    firestoreRepo.observeCustomers(wsId).unwrapFirestoreErrors(emptyList()),
                    firestoreRepo.observeChatMessages(wsId).unwrapFirestoreErrors(emptyList()),
                    invitesFlow
                ) { ws, members, customers, messages, invites ->
                    FirestoreWorkspaceBundle(
                        workspace = ws,
                        members = members,
                        customers = customers,
                        chatMessages = messages,
                        invites = invites
                    )
                }
            }
        }
        .onEach { bundle ->
            handleWorkspaceBundleEffects(bundle)
        }

    private val uiInputsFlow: Flow<CombinedAuxInputs> = combine(
        filterCriteria,
        transientState,
        networkMonitor.isOnline,
        sqlPrefsStore.sqlConfigFlow
    ) { filters, transient, online, sqlCfg ->
        CombinedAuxInputs(
            filters = filters,
            transient = transient,
            isNetworkOnline = online,
            sqlConfig = sqlCfg
        )
    }

    val uiState: StateFlow<CustomerUiState> = combine(
        bootstrapState,
        workspaceBundleFlow,
        chatStore.notificationsFlow,
        uiInputsFlow
    ) { ready, bundle, notifications, aux ->
        val filters = aux.filters
        val transient = aux.transient
        val sqlCfg = aux.sqlConfig
        val ws = bundle.workspace
        val members = bundle.members
        val fbUser = Firebase.auth.currentUser
        val currentMember = members.find { it.id == authenticatedUid }
        val currentUser = when {
            ready == null -> null
            currentMember != null -> currentMember
            else -> UserAccount(
                id = authenticatedUid,
                fullName = fbUser?.displayName?.takeIf { it.isNotBlank() }
                    ?: fbUser?.email?.substringBefore("@")
                    ?: "Pengguna CEKO",
                username = fbUser?.email?.substringBefore("@") ?: authenticatedUid.take(8),
                passwordHash = "",
                role = ready.role,
                isActive = true,
                profilePhotoUri = fbUser?.photoUrl?.toString().orEmpty(),
                lastSeenEpochMs = transient.presenceNowMs
            )
        }

        val nowMs = transient.presenceNowMs
        val onlineIds = members
            .filter { it.isActive && (it.id == authenticatedUid || it.isOnline(nowMs)) }
            .map { it.id }
            .toSet()

        val customers = bundle.customers
        val resolvedConfig = SheetConfig(
            rawInput = sqlCfg.endpointUrl,
            mode = ConnectionMode.APPS_SCRIPT,
            appsScriptUrl = sqlCfg.endpointUrl,
            databaseSheetUrl = sqlCfg.endpointUrl,
            isFixedDatabaseLocked = true,
            lastSyncEpochMs = maxOf(
                sqlCfg.lastSyncEpochMs,
                ws?.updatedAt?.toDate()?.time ?: 0L
            ),
            diagnostics = SheetDiagnostics(
                detectedHeaders = CsvParser.CANONICAL_HEADERS,
                totalRows = customers.size,
                mappedLocationsCount = customers.count { it.hasValidCoordinates }
            )
        )

        val categories = buildList {
            add("Semua")
            addAll(
                customers
                    .map { it.effectiveDlpdCategory.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
            )
        }

        val query = filters.searchQuery.trim().lowercase()
        val filtered = customers.filter { c ->
            val matchesCategory = filters.selectedCategory == "Semua" ||
                c.effectiveDlpdCategory.equals(filters.selectedCategory, ignoreCase = true)
            val matchesQuery = query.isBlank() ||
                c.name.lowercase().contains(query) ||
                c.idPelanggan.lowercase().contains(query) ||
                c.no.lowercase().contains(query) ||
                c.address.lowercase().contains(query) ||
                c.tarif.lowercase().contains(query) ||
                c.daya.lowercase().contains(query) ||
                c.gardu.lowercase().contains(query) ||
                c.tiang.lowercase().contains(query) ||
                c.merekKwh.lowercase().contains(query) ||
                c.nomorKwh.lowercase().contains(query) ||
                c.effectiveDlpdCategory.lowercase().contains(query) ||
                c.subDlpd.lowercase().contains(query) ||
                c.tanggalTerakhirDiperiksa.lowercase().contains(query) ||
                c.phone.lowercase().contains(query) ||
                c.notes.lowercase().contains(query)
            matchesCategory && matchesQuery
        }.let { list ->
            when (filters.sortOption) {
                CustomerSortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
                CustomerSortOption.IDPEL_ASC -> list.sortedBy { it.idPelanggan.ifBlank { it.id }.lowercase() }
                CustomerSortOption.CATEGORY -> list.sortedWith(
                    compareBy<Customer> { it.effectiveDlpdCategory.lowercase() }
                        .thenBy { it.subDlpd.lowercase() }
                        .thenBy { it.name.lowercase() }
                )
                CustomerSortOption.NEAREST -> {
                    val userLoc = filters.userLocation
                    if (userLoc == null) {
                        list.sortedBy { it.name.lowercase() }
                    } else {
                        list.sortedBy { c ->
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
        }

        CustomerUiState(
            isNetworkOnline = aux.isNetworkOnline,
            isAuthInitialized = transient.isAuthInitialized,
            pendingWorkspaceApproval = transient.pendingWorkspaceApproval,
            activeWorkspaceId = ready?.workspaceId.orEmpty(),
            currentUser = currentUser,
            hasAnyAdmin = members.any { it.role == UserRole.ADMIN && it.isActive } || ready?.role == UserRole.ADMIN,
            users = members,
            pendingInvites = bundle.invites,
            onlineUserIds = onlineIds,
            sqlConfig = sqlCfg,
            customerDbFileName = CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME,
            chatMessages = bundle.chatMessages,
            chatConfig = ws?.toChatCommunityState() ?: ChatCommunityState(),
            toNotifications = notifications,
            authError = transient.authError,
            isAuthLoading = transient.isAuthLoading,
            config = resolvedConfig,
            allCustomers = customers,
            filteredCustomers = filtered,
            categories = categories,
            searchQuery = filters.searchQuery,
            selectedCategory = if (categories.contains(filters.selectedCategory)) filters.selectedCategory else "Semua",
            sortOption = filters.sortOption,
            userLocation = filters.userLocation,
            selectedCustomer = transient.selectedCustomer,
            focusedMapCustomerId = transient.focusedMapCustomerId,
            syncState = transient.syncState,
            isSavingMutation = transient.isSavingMutation,
            snackbarMessage = transient.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CustomerUiState(isNetworkOnline = networkMonitor.checkConnectivityNow())
    )

    init {
        ToNotificationHelper.ensureChannel(application.applicationContext)
        refreshWorkspaceBootstrap()
        startPresenceLoop()
    }

    override fun onCleared() {
        networkMonitor.unregister()
        super.onCleared()
    }

    fun recheckNetworkConnection(): Boolean {
        val online = networkMonitor.checkConnectivityNow()
        if (online && bootstrapState.value == null && !transientState.value.isAuthLoading) {
            refreshWorkspaceBootstrap()
        }
        return online
    }

    fun refreshWorkspaceBootstrap() {
        viewModelScope.launch {
            if (!networkMonitor.checkConnectivityNow()) {
                transientState.update {
                    it.copy(
                        isAuthInitialized = true,
                        isAuthLoading = false,
                        authError = "Membutuhkan koneksi internet aktif untuk mengakses Database Online CEKO."
                    )
                }
                return@launch
            }
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            customerDbFileStore.ensureDatabaseFileExistsSync()

            firestoreRepo.ensureUserSession().fold(
                onSuccess = { res ->
                    when (res) {
                        is WorkspaceBootstrapResult.Ready -> {
                            bootstrapState.value = res
                            transientState.update {
                                it.copy(
                                    isAuthInitialized = true,
                                    isAuthLoading = false,
                                    pendingWorkspaceApproval = null
                                )
                            }
                            if (LocationAndIntentHelper.hasLocationPermission(getApplication())) {
                                refreshUserLocation()
                            }
                        }
                        is WorkspaceBootstrapResult.PendingAccess -> {
                            bootstrapState.value = null
                            transientState.update {
                                it.copy(
                                    isAuthInitialized = true,
                                    isAuthLoading = false,
                                    pendingWorkspaceApproval = res
                                )
                            }
                        }
                    }
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isAuthInitialized = true,
                            isAuthLoading = false,
                            authError = err.localizedMessage ?: "Gagal menyiapkan sesi Database Online."
                        )
                    }
                }
            )
        }
    }

    fun createPersonalWorkspace() {
        if (!requireOnline()) return
        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            firestoreRepo.createPersonalWorkspace().fold(
                onSuccess = { ready ->
                    bootstrapState.value = ready
                    transientState.update {
                        it.copy(
                            isAuthInitialized = true,
                            isAuthLoading = false,
                            pendingWorkspaceApproval = null,
                            snackbarMessage = "Workspace Database Online pribadi Anda siap digunakan."
                        )
                    }
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isAuthLoading = false,
                            authError = err.localizedMessage ?: "Gagal membuat workspace Database Online."
                        )
                    }
                }
            )
        }
    }

    private suspend fun handleWorkspaceBundleEffects(bundle: FirestoreWorkspaceBundle) {
        val ready = bootstrapState.value ?: return
        val ws = bundle.workspace ?: return
        val wsId = ws.id

        // 1. Seed online DB once from bundled customer dataset if online DB is empty and caller is Admin
        if (!hasCompletedInitialCustomerSeedCheck && bundle.customers.isEmpty() && ready.role == UserRole.ADMIN) {
            hasCompletedInitialCustomerSeedCheck = true
            val cached = store.cachedCustomersFlow.first()
            val seedCustomers = if (cached.isNotEmpty()) cached else customerDbFileStore.readCustomersFromFile()
            if (seedCustomers.isNotEmpty()) {
                firestoreRepo.batchUpsertCustomers(
                    workspaceId = wsId,
                    ownerId = ws.ownerId.ifBlank { authenticatedUid },
                    memberUids = ws.memberUids,
                    customers = seedCustomers
                )
            }
        } else if (bundle.customers.isNotEmpty()) {
            hasCompletedInitialCustomerSeedCheck = true
        }

        // 2. Keep local fixed export CSV file (`ceko_pelanggan_database.csv`) updated for Admin sharing
        if (bundle.customers.isNotEmpty()) {
            customerDbFileStore.saveCustomersToFile(bundle.customers)
        }

        // 3. Auto-sync Admin, Registered Users, and Customers into Online SQL endpoint if configured
        val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
        if (!hasSyncedSqlOnSessionStart && ready.role == UserRole.ADMIN && sqlCfg.isConfigured &&
            bundle.members.isNotEmpty() && networkMonitor.checkConnectivityNow()
        ) {
            hasSyncedSqlOnSessionStart = true
            val sqlUsers = firestoreRepo.fetchRegisteredSqlUsers(wsId, bundle.members)
            sqlRepo.syncAllEntities(sqlCfg, wsId, sqlUsers, bundle.customers).onSuccess { counts ->
                sqlPrefsStore.saveSyncStats(
                    adminsCount = counts.adminsCount,
                    usersCount = counts.usersCount,
                    customersCount = counts.customersCount,
                    statusMessage = "Tersinkron otomatis (${counts.adminsCount} admin, ${counts.usersCount} user, ${counts.customersCount} TO)"
                )
            }
        }

        // 4. Propagate workspace memberUids across subcollections when new members join
        val currentMemberSet = ws.memberUids.toSet()
        if (ready.role == UserRole.ADMIN &&
            currentMemberSet != lastSyncedMemberSet &&
            currentMemberSet.size > 1
        ) {
            lastSyncedMemberSet = currentMemberSet
            firestoreRepo.syncMemberUidsAcrossSubcollections(wsId, authenticatedUid, ws.memberUids)
        } else {
            lastSyncedMemberSet = currentMemberSet
        }

        // 5. Real-time TO addition notifications from Online Database
        val incomingKeys = bundle.customers.map {
            it.idPelanggan.ifBlank { it.id }.trim().lowercase()
        }.filter { it.isNotBlank() }.toSet()

        if (!hasObservedFirstCustomerSnapshot) {
            hasObservedFirstCustomerSnapshot = true
            lastObservedCustomerIds = incomingKeys
            lastNotifiedRemoteBatchAtMs = ws.lastCustomerAddedAtMs
        } else {
            val newlyAddedKeys = incomingKeys - lastObservedCustomerIds
            if (newlyAddedKeys.isNotEmpty()) {
                val addedCustomers = bundle.customers.filter {
                    val key = it.idPelanggan.ifBlank { it.id }.trim().lowercase()
                    newlyAddedKeys.contains(key)
                }
                if (addedCustomers.isNotEmpty()) {
                    recordAndNotifyNewTo(addedCustomers, "Database Online")
                }
            } else if (ws.lastCustomerAddedAtMs > lastNotifiedRemoteBatchAtMs && ws.lastCustomerAddedSummary.isNotBlank()) {
                lastNotifiedRemoteBatchAtMs = ws.lastCustomerAddedAtMs
                val event = ToNotificationEvent(
                    id = "notif-${ws.lastCustomerAddedAtMs}",
                    title = "Update Data TO di Database Online",
                    message = ws.lastCustomerAddedSummary,
                    addedCount = 1,
                    timestampMs = ws.lastCustomerAddedAtMs,
                    isRead = false
                )
                chatStore.appendNotification(event)
            }
            lastObservedCustomerIds = incomingKeys
        }
    }

    // --- Online SQL Database Configuration & Synchronization ---

    fun updateSqlConfigAndSync(
        endpointUrl: String,
        authToken: String,
        syncNow: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin() || !requireOnline()) return
        val cleanUrl = endpointUrl.trim()
        val cleanToken = authToken.trim()

        if (cleanUrl.isNotBlank()) {
            val urlValidation = runCatching { sqlRepo.normalizePipelineUrl(cleanUrl) }
            if (urlValidation.isFailure) {
                val msg = urlValidation.exceptionOrNull()?.message ?: "URL SQL Online tidak valid."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return
            }
        }

        viewModelScope.launch {
            sqlPrefsStore.saveCredentials(cleanUrl, cleanToken)
            if (!syncNow) {
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Success("Konfigurasi endpoint SQL Online disimpan."),
                        snackbarMessage = "Konfigurasi SQL Online disimpan."
                    )
                }
                onDone()
                return@launch
            }
            if (cleanUrl.isBlank() || cleanToken.isBlank()) {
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
        val ready = bootstrapState.value ?: return
        val cfg = sqlPrefsStore.sqlConfigFlow.first()
        if (!cfg.isConfigured) {
            val msg = "Masukkan URL & Auth Token Database SQL Online terlebih dahulu."
            transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
            return
        }

        transientState.update { it.copy(syncState = SyncUiState.Loading) }
        val members = uiState.value.users
        val customers = uiState.value.allCustomers
        val sqlUsers = firestoreRepo.fetchRegisteredSqlUsers(ready.workspaceId, members)

        sqlRepo.syncAllEntities(cfg, ready.workspaceId, sqlUsers, customers).fold(
            onSuccess = { counts ->
                val statusMsg =
                    "SQL Online tersinkron: ${counts.adminsCount} admin, ${counts.usersCount} user, ${counts.customersCount} TO."
                sqlPrefsStore.saveSyncStats(
                    adminsCount = counts.adminsCount,
                    usersCount = counts.usersCount,
                    customersCount = counts.customersCount,
                    statusMessage = statusMsg
                )
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Success(statusMsg),
                        snackbarMessage = statusMsg
                    )
                }
                onDone()
            },
            onFailure = { err ->
                val msg = err.localizedMessage ?: "Gagal terhubung ke Database SQL Online."
                sqlPrefsStore.saveSyncStats(
                    adminsCount = cfg.sqlAdminsCount,
                    usersCount = cfg.sqlUsersCount,
                    customersCount = cfg.sqlCustomersCount,
                    statusMessage = "Error: $msg"
                )
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Error(msg),
                        snackbarMessage = msg
                    )
                }
            }
        )
    }

    fun pullCustomersFromOnlineSql() {
        if (!requireAdmin() || !requireOnline()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            val cfg = sqlPrefsStore.sqlConfigFlow.first()
            if (!cfg.isConfigured) {
                showSnackbar("Atur URL & Token SQL Online terlebih dahulu untuk menarik tabel customers.")
                return@launch
            }
            transientState.update { it.copy(syncState = SyncUiState.Loading) }
            val previous = uiState.value.allCustomers
            sqlRepo.fetchCustomersFromSql(cfg).fold(
                onSuccess = { sqlCustomers ->
                    if (sqlCustomers.isEmpty()) {
                        val msg = "Tabel SQL 'customers' masih kosong."
                        transientState.update { it.copy(syncState = SyncUiState.Idle, snackbarMessage = msg) }
                        return@launch
                    }
                    val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }
                    firestoreRepo.batchUpsertCustomers(
                        workspaceId = ready.workspaceId,
                        ownerId = authenticatedUid,
                        memberUids = memberUids,
                        customers = sqlCustomers
                    ).fold(
                        onSuccess = { count ->
                            val added = findNewlyAddedCustomers(previous, sqlCustomers)
                            if (added.isNotEmpty() && previous.isNotEmpty()) {
                                firestoreRepo.recordNewToAdditionSummary(
                                    ready.workspaceId,
                                    "Tarik SQL Online: ${added.size} data TO baru ditambahkan"
                                )
                            }
                            val msg = "Berhasil memuat $count baris data TO dari tabel SQL Online."
                            transientState.update { it.copy(syncState = SyncUiState.Success(msg), snackbarMessage = msg) }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "Gagal menyimpan data SQL ke Database Online."
                            transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                        }
                    )
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gagal membaca tabel customers dari SQL Online."
                    transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                }
            )
        }
    }

    fun exportSqlDumpToUri(uri: Uri) {
        if (!requireAdmin()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            val users = firestoreRepo.fetchRegisteredSqlUsers(ready.workspaceId, uiState.value.users)
            val customers = uiState.value.allCustomers
            val sqlScript = sqlRepo.buildSqlDumpScript(ready.workspaceId, users, customers)
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri)?.bufferedWriter()?.use { it.write(sqlScript) }
                        ?: throw IllegalStateException("Tidak dapat menulis file .sql.")
                }
            }
            res.fold(
                onSuccess = {
                    val adminCount = users.count { it.role == UserRole.ADMIN && it.isActive }
                    showSnackbar("Skrip SQL diekspor ($adminCount admin, ${users.size} user, ${customers.size} TO).")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor file .sql.")
                }
            )
        }
    }

    fun refreshSync() {
        if (!requireOnline()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(syncState = SyncUiState.Loading, presenceNowMs = System.currentTimeMillis()) }
            firestoreRepo.touchPresence(ready.workspaceId)

            val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
            if (uiState.value.isAdmin && sqlCfg.isConfigured) {
                syncAllToOnlineSqlInternal()
            } else {
                val msg = "Data TO, user, dan admin tersinkron real-time dengan Database Online (${uiState.value.allCustomers.size} TO)."
                transientState.update {
                    it.copy(
                        syncState = SyncUiState.Success(msg),
                        snackbarMessage = msg
                    )
                }
            }
        }
    }

    // --- Admin User & Admin Management (Online DB + SQL Sync) ---

    fun inviteMemberByEmail(
        email: String,
        fullName: String,
        role: UserRole,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin() || !requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        val cleanEmail = email.trim().lowercase(Locale.US)
        val cleanName = fullName.trim()
        if (!EMAIL_REGEX.matches(cleanEmail)) {
            showSnackbar("Masukkan alamat email Google yang valid (contoh: petugas@gmail.com).")
            return
        }
        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap user wajib diisi.")
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            firestoreRepo.inviteMemberByEmail(
                workspaceId = wsId,
                email = cleanEmail,
                fullName = cleanName,
                role = role
            ).fold(
                onSuccess = {
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = "Undangan '$cleanEmail' (${role.shortLabel}) tersimpan di Database Online."
                        )
                    }
                    onDone()
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = err.localizedMessage ?: "Gagal menyimpan undangan ke Database Online."
                        )
                    }
                }
            )
        }
    }

    fun revokeInvite(invite: FirestoreWorkspaceInvite) {
        if (!requireAdmin() || !requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        viewModelScope.launch {
            firestoreRepo.revokeInvite(wsId, invite).fold(
                onSuccess = { showSnackbar("Undangan untuk ${invite.email} dibatalkan.") },
                onFailure = { err -> showSnackbar(err.localizedMessage ?: "Gagal membatalkan undangan.") }
            )
        }
    }

    fun toggleUserActive(target: UserAccount) {
        if (!requireAdmin() || !requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        if (target.id == authenticatedUid) {
            showSnackbar("Anda tidak dapat menonaktifkan akun sendiri.")
            return
        }
        val nextActive = !target.isActive
        viewModelScope.launch {
            firestoreRepo.updateMemberByAdmin(
                workspaceId = wsId,
                targetUid = target.id,
                fullName = target.fullName,
                role = target.role,
                active = nextActive
            ).fold(
                onSuccess = {
                    syncMemberRecordToSqlIfConfigured(wsId, target.copy(isActive = nextActive))
                    showSnackbar(
                        if (nextActive) "${target.fullName} diaktifkan di Database Online."
                        else "${target.fullName} dinonaktifkan di Database Online."
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal memperbarui status user di Database Online.")
                }
            )
        }
    }

    fun updateOwnProfilePhoto(imageUri: Uri) {
        if (!requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        viewModelScope.launch {
            val saved = ImageStorageHelper.savePickedImage(
                context = getApplication(),
                sourceUri = imageUri,
                subDir = "avatars",
                fileNamePrefix = "avatar_$authenticatedUid",
                maxDimensionPx = 384
            )
            saved.fold(
                onSuccess = { res ->
                    firestoreRepo.updateOwnProfilePhoto(wsId, res.internalPath).fold(
                        onSuccess = {
                            uiState.value.currentUser?.let { me ->
                                viewModelScope.launch {
                                    syncMemberRecordToSqlIfConfigured(wsId, me.copy(profilePhotoUri = res.internalPath))
                                }
                            }
                            showSnackbar("Foto profil Anda berhasil diperbarui online.")
                        },
                        onFailure = { err -> showSnackbar(err.localizedMessage ?: "Gagal menyinkronkan foto profil.") }
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal memperbarui foto profil.")
                }
            )
        }
    }

    fun updateUserByAdmin(
        target: UserAccount,
        fullName: String,
        role: UserRole,
        newPhotoUri: Uri?,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin() || !requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        val cleanName = fullName.trim()
        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap wajib diisi.")
            return
        }
        if (target.role == UserRole.ADMIN && role != UserRole.ADMIN &&
            uiState.value.users.count { it.role == UserRole.ADMIN && it.isActive } <= 1
        ) {
            showSnackbar("Harus ada minimal satu Admin aktif.")
            return
        }

        viewModelScope.launch {
            var resolvedPhoto: String? = null
            if (newPhotoUri != null) {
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
            firestoreRepo.updateMemberByAdmin(
                workspaceId = wsId,
                targetUid = target.id,
                fullName = cleanName,
                role = role,
                active = target.isActive,
                photoUrl = resolvedPhoto
            ).fold(
                onSuccess = {
                    val updated = target.copy(
                        fullName = cleanName,
                        role = role,
                        profilePhotoUri = resolvedPhoto ?: target.profilePhotoUri
                    )
                    syncMemberRecordToSqlIfConfigured(wsId, updated)
                    showSnackbar("Data user '$cleanName' (${role.shortLabel}) diperbarui di Database Online & SQL.")
                    onDone()
                },
                onFailure = { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal memperbarui user.")
                }
            )
        }
    }

    fun deleteUser(target: UserAccount) {
        if (!requireAdmin() || !requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        if (target.id == authenticatedUid) {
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
            firestoreRepo.removeMemberByAdmin(wsId, target.id).fold(
                onSuccess = {
                    val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
                    if (sqlCfg.isConfigured) {
                        sqlRepo.deleteUserAndAdmin(sqlCfg, target.id)
                    }
                    showSnackbar("User '${target.fullName}' dihapus dari Database Online & SQL.")
                },
                onFailure = { err -> showSnackbar(err.localizedMessage ?: "Gagal menghapus user.") }
            )
        }
    }

    private suspend fun syncMemberRecordToSqlIfConfigured(workspaceId: String, member: UserAccount) {
        val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
        if (!sqlCfg.isConfigured || !networkMonitor.checkConnectivityNow()) return
        val records = firestoreRepo.fetchRegisteredSqlUsers(workspaceId, listOf(member))
        records.firstOrNull()?.let { rec ->
            sqlRepo.syncSingleUserAndAdmin(sqlCfg, workspaceId, rec)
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

    // --- Customer Database Operations (Online Firestore + Online SQL + Fixed CSV File) ---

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
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(syncState = SyncUiState.Loading) }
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
                    val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }
                    firestoreRepo.batchUpsertCustomers(
                        workspaceId = ready.workspaceId,
                        ownerId = authenticatedUid,
                        memberUids = memberUids,
                        customers = customers
                    ).fold(
                        onSuccess = { count ->
                            customerDbFileStore.saveCustomersToFile(customers)
                            firestoreRepo.recordNewToAdditionSummary(
                                ready.workspaceId,
                                "Impor CSV: $count baris TO (${diagnostics.mappedLocationsCount} geotag)"
                            )
                            val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
                            if (sqlCfg.isConfigured) {
                                val sqlUsers = firestoreRepo.fetchRegisteredSqlUsers(ready.workspaceId, uiState.value.users)
                                sqlRepo.syncAllEntities(sqlCfg, ready.workspaceId, sqlUsers, customers)
                            }
                            val msg = "Berhasil impor $count pelanggan ke Database Online & SQL."
                            transientState.update {
                                it.copy(
                                    syncState = SyncUiState.Success(msg),
                                    snackbarMessage = msg
                                )
                            }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "Gagal menyimpan data CSV ke Database Online."
                            transientState.update {
                                it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg)
                            }
                        }
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gagal mengimpor file CSV."
                    transientState.update {
                        it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg)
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

    fun quickMarkInspectedToday(customer: Customer) {
        if (!requireAdmin() || !requireOnline()) return
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val updated = customer.copy(tanggalTerakhirDiperiksa = today)
        saveCustomer(customer = updated, isEdit = true)
    }

    fun saveCustomer(customer: Customer, isEdit: Boolean, onDone: () -> Unit = {}) {
        if (!requireAdmin() || !requireOnline()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }

            val fsRes = firestoreRepo.upsertCustomer(
                workspaceId = ready.workspaceId,
                ownerId = authenticatedUid,
                memberUids = memberUids,
                customer = customer,
                isEdit = isEdit
            )

            fsRes.fold(
                onSuccess = { docId ->
                    val savedCustomer = customer.copy(id = docId)
                    val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
                    if (sqlCfg.isConfigured) {
                        sqlRepo.upsertCustomer(sqlCfg, savedCustomer)
                    }
                    if (!isEdit) {
                        firestoreRepo.recordNewToAdditionSummary(
                            ready.workspaceId,
                            "Admin menambahkan TO: ${savedCustomer.name} (${savedCustomer.idPelanggan.ifBlank { docId }})"
                        )
                    }
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            selectedCustomer = if (isEdit) savedCustomer else it.selectedCustomer,
                            snackbarMessage = if (isEdit) "Data TO diperbarui di Database Online & SQL." else "Data TO baru disimpan ke Database Online & SQL."
                        )
                    }
                    onDone()
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = error.localizedMessage ?: "Gagal menyimpan data ke Database Online."
                        )
                    }
                }
            )
        }
    }

    fun deleteCustomer(customer: Customer, onDone: () -> Unit = {}) {
        if (!requireAdmin() || !requireOnline()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            firestoreRepo.deleteCustomer(ready.workspaceId, customer.id).fold(
                onSuccess = {
                    val sqlCfg = sqlPrefsStore.sqlConfigFlow.first()
                    if (sqlCfg.isConfigured) {
                        sqlRepo.deleteCustomer(sqlCfg, customer.id)
                    }
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            selectedCustomer = null,
                            snackbarMessage = "${customer.name} dihapus dari Database Online & SQL."
                        )
                    }
                    onDone()
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = error.localizedMessage ?: "Gagal menghapus pelanggan di Database Online."
                        )
                    }
                }
            )
        }
    }

    // --- Search, Filter, Map Focus & Location ---

    fun updateSearchQuery(query: String) {
        filterCriteria.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: String) {
        filterCriteria.update { it.copy(selectedCategory = category) }
    }

    fun selectSortOption(option: CustomerSortOption) {
        filterCriteria.update { it.copy(sortOption = option) }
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
                filterCriteria.update { it.copy(userLocation = loc) }
            }
        }
    }

    // --- Real-Time Community Chat & Online Presence ---

    fun sendChatMessage(
        rawText: String,
        isQuestion: Boolean,
        referencedCustomer: Customer?
    ) {
        if (!requireOnline()) return
        val sender = uiState.value.currentUser ?: return
        val wsId = bootstrapState.value?.workspaceId ?: return
        val cleanText = rawText.trim()
        if (cleanText.isBlank()) return

        if (uiState.value.chatConfig.isChatDisabled && sender.role != UserRole.ADMIN) {
            showSnackbar("Chat sedang dinonaktifkan sementara oleh Admin.")
            return
        }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }
            val message = ChatMessage(
                id = "msg-${now}-${authenticatedUid.take(8)}",
                senderId = sender.id,
                senderName = sender.fullName,
                senderUsername = sender.username,
                senderRole = sender.role,
                senderPhotoUri = sender.profilePhotoUri,
                message = cleanText,
                isQuestion = isQuestion,
                referencedIdPel = referencedCustomer?.let { it.idPelanggan.ifBlank { it.id } }.orEmpty(),
                referencedCustomerName = referencedCustomer?.name.orEmpty(),
                timestampMs = now
            )

            firestoreRepo.sendChatMessage(wsId, memberUids, message).onFailure { err ->
                showSnackbar(err.localizedMessage ?: "Gagal mengirim pesan ke Database Online.")
            }
            firestoreRepo.touchPresence(wsId)
        }
    }

    fun setChatDisabled(disabled: Boolean) {
        if (!requireAdmin() || !requireOnline()) return
        val admin = uiState.value.currentUser ?: return
        val wsId = bootstrapState.value?.workspaceId ?: return
        viewModelScope.launch {
            val notice = if (disabled) {
                "Chat dinonaktifkan sementara oleh Admin (${admin.fullName})."
            } else {
                "Chat aktif kembali."
            }
            firestoreRepo.setChatDisabled(
                workspaceId = wsId,
                disabled = disabled,
                disabledBy = admin.fullName,
                disabledNotice = notice
            ).fold(
                onSuccess = {
                    showSnackbar(
                        if (disabled) "Chat dinonaktifkan sementara untuk pengguna."
                        else "Chat diaktifkan kembali."
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal mengubah status chat.")
                }
            )
        }
    }

    fun refreshChatNow() {
        if (!requireOnline()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        viewModelScope.launch {
            transientState.update { it.copy(presenceNowMs = System.currentTimeMillis()) }
            firestoreRepo.touchPresence(wsId)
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

    private fun startPresenceLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                val ready = bootstrapState.value ?: continue
                if (!networkMonitor.checkConnectivityNow()) continue
                transientState.update { it.copy(presenceNowMs = System.currentTimeMillis()) }
                firestoreRepo.touchPresence(ready.workspaceId)
            }
        }
    }

    private fun findNewlyAddedCustomers(
        previous: List<Customer>,
        incoming: List<Customer>
    ): List<Customer> {
        val oldKeys = previous.map { it.idPelanggan.ifBlank { it.id }.trim().lowercase() }.toSet()
        return incoming.filter { c ->
            val key = c.idPelanggan.ifBlank { c.id }.trim().lowercase()
            key.isNotBlank() && !oldKeys.contains(key)
        }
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
        private val EMAIL_REGEX = Regex("""^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$""")
    }
}
