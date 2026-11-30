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
import com.example.data.gsheet.GoogleSheetUrlParser
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.data.local.AccountDatabaseConfig
import com.example.data.local.AccountDatabaseFileStore
import com.example.data.local.ChatCommunityStore
import com.example.data.local.CustomerDatabaseFileStore
import com.example.data.local.SheetPreferencesStore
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
import kotlinx.coroutines.flow.emitAll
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
    val isAuthInitialized: Boolean = false,
    val pendingWorkspaceApproval: WorkspaceBootstrapResult.PendingAccess? = null,
    val activeWorkspaceId: String = "",
    val currentUser: UserAccount? = null,
    val hasAnyAdmin: Boolean = false,
    val users: List<UserAccount> = emptyList(),
    val pendingInvites: List<FirestoreWorkspaceInvite> = emptyList(),
    val onlineUserIds: Set<String> = emptySet(),
    val accountDbConfig: AccountDatabaseConfig = AccountDatabaseConfig(),
    val accountDbFileName: String = AccountDatabaseFileStore.ACCOUNT_DB_FILE_NAME,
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

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerViewModel(
    application: Application,
    private val firestoreRepo: FirestoreDatabaseRepository,
    private val authenticatedUid: String
) : AndroidViewModel(application) {

    private val gsheetRepo = GoogleSheetsRepository(application.applicationContext)
    private val store = SheetPreferencesStore(application.applicationContext)
    private val accountDbStore = AccountDatabaseFileStore(application.applicationContext)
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

    private fun <T> Flow<T>.unwrapFirestoreErrors(fallback: T): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        val msg = rootError.localizedMessage ?: rootError.message ?: "Gagal membaca data Cloud Firestore."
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

    private val uiInputsFlow = combine(
        filterCriteria,
        transientState
    ) { filters, transient ->
        filters to transient
    }

    val uiState: StateFlow<CustomerUiState> = combine(
        bootstrapState,
        workspaceBundleFlow,
        chatStore.notificationsFlow,
        store.sheetConfigFlow,
        uiInputsFlow
    ) { ready, bundle, notifications, localConfig, (filters, transient) ->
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

        val resolvedConfig = mergeWorkspaceIntoSheetConfig(localConfig, ws, bundle.customers)
        val customers = bundle.customers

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
            isAuthInitialized = transient.isAuthInitialized,
            pendingWorkspaceApproval = transient.pendingWorkspaceApproval,
            activeWorkspaceId = ready?.workspaceId.orEmpty(),
            currentUser = currentUser,
            hasAnyAdmin = members.any { it.role == UserRole.ADMIN && it.isActive } || ready?.role == UserRole.ADMIN,
            users = members,
            pendingInvites = bundle.invites,
            onlineUserIds = onlineIds,
            accountDbConfig = accountDbStore.accountConfigFlow.value,
            accountDbFileName = AccountDatabaseFileStore.ACCOUNT_DB_FILE_NAME,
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
        initialValue = CustomerUiState()
    )

    init {
        ToNotificationHelper.ensureChannel(application.applicationContext)
        refreshWorkspaceBootstrap()
        startPresenceAndSheetSyncLoop()
    }

    fun refreshWorkspaceBootstrap() {
        viewModelScope.launch {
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
                            authError = err.localizedMessage ?: "Gagal menyiapkan sesi Cloud Firestore."
                        )
                    }
                }
            )
        }
    }

    fun createPersonalWorkspace() {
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
                            snackbarMessage = "Workspace Cloud Firestore pribadi Anda siap digunakan."
                        )
                    }
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isAuthLoading = false,
                            authError = err.localizedMessage ?: "Gagal membuat workspace Firestore."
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

        // 1. Seed Firestore once from fixed bundled/cached CSV if Firestore is empty and user is Admin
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

        // 2. Keep local fixed CSV file (`ceko_pelanggan_database.csv`) synced with live Firestore customers
        if (bundle.customers.isNotEmpty()) {
            customerDbFileStore.saveCustomersToFile(bundle.customers)
            val localConfig = store.sheetConfigFlow.first()
            store.saveSyncSnapshot(
                mergeWorkspaceIntoSheetConfig(localConfig, ws, bundle.customers),
                bundle.customers
            )
        }

        // 3. If Admin detects new workspace members not yet propagated to subcollections, propagate cleanly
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

        // 4. Detect real-time TO additions pushed to Firestore by Admin/GSheet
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
                    recordAndNotifyNewTo(addedCustomers, "Cloud Firestore")
                }
            } else if (ws.lastCustomerAddedAtMs > lastNotifiedRemoteBatchAtMs && ws.lastCustomerAddedSummary.isNotBlank()) {
                lastNotifiedRemoteBatchAtMs = ws.lastCustomerAddedAtMs
                val event = ToNotificationEvent(
                    id = "notif-${ws.lastCustomerAddedAtMs}",
                    title = "Update Data TO di Cloud",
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

    private fun mergeWorkspaceIntoSheetConfig(
        localConfig: SheetConfig,
        ws: FirestoreWorkspace?,
        customers: List<Customer>
    ): SheetConfig {
        if (ws == null) return localConfig
        val parsed = when {
            ws.appsScriptUrl.isNotBlank() -> GoogleSheetUrlParser.parseInput(ws.appsScriptUrl).getOrNull()
            ws.sheetUrl.isNotBlank() -> GoogleSheetUrlParser.parseInput(ws.sheetUrl).getOrNull()
            else -> null
        }
        val effectiveSheetParsed = if (ws.sheetUrl.isNotBlank()) {
            GoogleSheetUrlParser.parseInput(ws.sheetUrl).getOrNull()
        } else null

        val mode = when {
            ws.appsScriptUrl.isNotBlank() -> ConnectionMode.APPS_SCRIPT
            ws.sheetUrl.isNotBlank() -> ConnectionMode.PUBLIC_SHEET
            else -> ws.resolvedConnectionMode()
        }

        return SheetConfig(
            rawInput = ws.appsScriptUrl.ifBlank { ws.sheetUrl },
            mode = mode,
            spreadsheetId = effectiveSheetParsed?.spreadsheetId ?: localConfig.spreadsheetId,
            gid = effectiveSheetParsed?.gid ?: localConfig.gid,
            publishedCsvUrl = effectiveSheetParsed?.publishedCsvUrl ?: localConfig.publishedCsvUrl,
            appsScriptUrl = ws.appsScriptUrl,
            databaseSheetUrl = ws.sheetUrl.ifBlank { effectiveSheetParsed?.displayDatabaseLink.orEmpty() },
            isFixedDatabaseLocked = true,
            lastSyncEpochMs = ws.updatedAt?.toDate()?.time ?: localConfig.lastSyncEpochMs,
            diagnostics = SheetDiagnostics(
                detectedHeaders = CsvParser.CANONICAL_HEADERS,
                totalRows = customers.size,
                mappedLocationsCount = customers.count { it.hasValidCoordinates }
            )
        )
    }

    // --- Admin User / Google Team Management ---

    fun inviteMemberByEmail(
        email: String,
        fullName: String,
        role: UserRole,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin()) return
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
                            snackbarMessage = "Undangan Google untuk '$cleanEmail' (${role.shortLabel}) disimpan ke Cloud Firestore."
                        )
                    }
                    onDone()
                },
                onFailure = { err ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = err.localizedMessage ?: "Gagal menyimpan undangan ke Cloud Firestore."
                        )
                    }
                }
            )
        }
    }

    fun revokeInvite(invite: FirestoreWorkspaceInvite) {
        if (!requireAdmin()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        viewModelScope.launch {
            firestoreRepo.revokeInvite(wsId, invite).fold(
                onSuccess = { showSnackbar("Undangan untuk ${invite.email} dibatalkan.") },
                onFailure = { err -> showSnackbar(err.localizedMessage ?: "Gagal membatalkan undangan.") }
            )
        }
    }

    fun toggleUserActive(target: UserAccount) {
        if (!requireAdmin()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        if (target.id == authenticatedUid) {
            showSnackbar("Anda tidak dapat menonaktifkan akun sendiri.")
            return
        }
        viewModelScope.launch {
            firestoreRepo.updateMemberByAdmin(
                workspaceId = wsId,
                targetUid = target.id,
                fullName = target.fullName,
                role = target.role,
                active = !target.isActive
            ).fold(
                onSuccess = {
                    showSnackbar(
                        if (!target.isActive) "${target.fullName} diaktifkan." else "${target.fullName} dinonaktifkan."
                    )
                },
                onFailure = { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal memperbarui status user di Cloud Firestore.")
                }
            )
        }
    }

    fun updateOwnProfilePhoto(imageUri: Uri) {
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
                        onSuccess = { showSnackbar("Foto profil Anda berhasil diperbarui.") },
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
        if (!requireAdmin()) return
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
                    showSnackbar("Data user '$cleanName' diperbarui di Cloud Firestore.")
                    onDone()
                },
                onFailure = { err ->
                    showSnackbar(err.localizedMessage ?: "Gagal memperbarui user.")
                }
            )
        }
    }

    fun deleteUser(target: UserAccount) {
        if (!requireAdmin()) return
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
                onSuccess = { showSnackbar("User '${target.fullName}' dihapus dari workspace.") },
                onFailure = { err -> showSnackbar(err.localizedMessage ?: "Gagal menghapus user.") }
            )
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

    // --- Spreadsheet, CSV & Cloud Firestore Customer Database Operations ---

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
        if (!requireAdmin()) return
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
                            val msg = "Berhasil impor $count pelanggan ke Cloud Firestore & file tetap."
                            transientState.update {
                                it.copy(
                                    syncState = SyncUiState.Success(msg),
                                    snackbarMessage = msg
                                )
                            }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "Gagal menyimpan data CSV ke Firestore."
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
                    showSnackbar("File database diekspor (${customers.size} baris). Siap dibuka di Google Sheets.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor CSV.")
                }
            )
        }
    }

    fun updateDatabaseLinks(
        sheetUrlInput: String,
        appsScriptUrlInput: String,
        syncNow: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin()) return
        val wsId = bootstrapState.value?.workspaceId ?: return
        val cleanSheet = sheetUrlInput.trim()
        val cleanScript = appsScriptUrlInput.trim()

        var parsedSheet: SheetConfig? = null
        if (cleanSheet.isNotBlank()) {
            val res = GoogleSheetUrlParser.parseInput(cleanSheet)
            if (res.isFailure) {
                val msg = res.exceptionOrNull()?.message ?: "Link Google Sheet tidak valid."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return
            }
            val cfg = res.getOrThrow()
            if (cfg.mode == ConnectionMode.APPS_SCRIPT && cleanScript.isBlank()) {
                parsedSheet = null
            } else {
                parsedSheet = cfg
            }
        }

        val resolvedScriptRaw = if (cleanScript.isNotBlank()) {
            cleanScript
        } else if (cleanSheet.isNotBlank() && parsedSheet == null) {
            cleanSheet
        } else {
            ""
        }

        var parsedScript: SheetConfig? = null
        if (resolvedScriptRaw.isNotBlank()) {
            val res = GoogleSheetUrlParser.parseInput(resolvedScriptRaw)
            if (res.isFailure) {
                val msg = res.exceptionOrNull()?.message ?: "URL Apps Script (/exec) tidak valid."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return
            }
            val cfg = res.getOrThrow()
            if (cfg.mode != ConnectionMode.APPS_SCRIPT) {
                val msg = "URL Apps Script harus berasal dari script.google.com/macros/s/.../exec."
                transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                return
            }
            parsedScript = cfg
        }

        viewModelScope.launch {
            val nextMode = when {
                parsedScript != null -> ConnectionMode.APPS_SCRIPT
                parsedSheet != null -> ConnectionMode.PUBLIC_SHEET
                else -> ConnectionMode.LOCAL_ADMIN_SHEET
            }
            val nextSheetUrl = parsedSheet?.displayDatabaseLink.orEmpty()
            val nextScriptUrl = parsedScript?.appsScriptUrl.orEmpty()

            firestoreRepo.updateWorkspaceLinks(
                workspaceId = wsId,
                sheetUrl = nextSheetUrl,
                appsScriptUrl = nextScriptUrl,
                connectionMode = nextMode
            ).fold(
                onSuccess = {
                    val nextConfig = SheetConfig(
                        rawInput = nextScriptUrl.ifBlank { parsedSheet?.rawInput.orEmpty() },
                        mode = nextMode,
                        spreadsheetId = parsedSheet?.spreadsheetId.orEmpty(),
                        gid = parsedSheet?.gid ?: "0",
                        publishedCsvUrl = parsedSheet?.publishedCsvUrl.orEmpty(),
                        appsScriptUrl = nextScriptUrl,
                        databaseSheetUrl = nextSheetUrl,
                        isFixedDatabaseLocked = true,
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = uiState.value.config.diagnostics
                    )
                    store.saveSyncSnapshot(nextConfig, uiState.value.allCustomers)
                    if (syncNow && nextConfig.mode != ConnectionMode.LOCAL_ADMIN_SHEET) {
                        performSyncFromGSheetToFirestore(nextConfig, onDone)
                    } else {
                        transientState.update {
                            it.copy(
                                syncState = SyncUiState.Idle,
                                snackbarMessage = "Link database disimpan online ke Cloud Firestore."
                            )
                        }
                        onDone()
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Gagal menyimpan link database ke Firestore."
                    transientState.update { it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg) }
                }
            )
        }
    }

    fun refreshSync() {
        viewModelScope.launch {
            val currentConfig = uiState.value.config
            if (currentConfig.mode == ConnectionMode.LOCAL_ADMIN_SHEET || !currentConfig.hasCloudLink) {
                showSnackbar("Data tersinkron real-time dengan Cloud Firestore. Tambahkan link GSheet jika ingin menarik data sheet eksternal.")
                return@launch
            }
            performSyncFromGSheetToFirestore(currentConfig)
        }
    }

    fun pushAllCustomersToSheet() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val config = uiState.value.config
            if (!config.isWriteEnabled) {
                showSnackbar("Hubungkan URL Apps Script (/exec) agar dapat mendorong seluruh data ke Google Sheet.")
                return@launch
            }
            val customers = uiState.value.allCustomers
            transientState.update { it.copy(isSavingMutation = true) }
            val result = gsheetRepo.syncAllCustomersWithAppsScript(config.appsScriptUrl, customers)
            transientState.update { it.copy(isSavingMutation = false) }
            result.fold(
                onSuccess = {
                    showSnackbar("${customers.size} baris pelanggan dari Firestore berhasil didorong ke Google Sheet.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal memperbarui data ke Google Sheet.")
                }
            )
        }
    }

    private fun performSyncFromGSheetToFirestore(config: SheetConfig, onSuccess: () -> Unit = {}) {
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(syncState = SyncUiState.Loading) }
            val previousCustomers = uiState.value.allCustomers
            val result = gsheetRepo.syncFromSheet(config)
            result.fold(
                onSuccess = { syncResult ->
                    val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }
                    firestoreRepo.batchUpsertCustomers(
                        workspaceId = ready.workspaceId,
                        ownerId = authenticatedUid,
                        memberUids = memberUids,
                        customers = syncResult.customers
                    ).fold(
                        onSuccess = {
                            val added = findNewlyAddedCustomers(previousCustomers, syncResult.customers)
                            if (added.isNotEmpty() && previousCustomers.isNotEmpty()) {
                                firestoreRepo.recordNewToAdditionSummary(
                                    ready.workspaceId,
                                    "Ditambahkan ${added.size} data TO baru dari Google Sheet"
                                )
                            }
                            val msg = if (added.isNotEmpty() && previousCustomers.isNotEmpty()) {
                                "Sinkron GSheet -> Firestore selesai: ${added.size} TO baru ditambahkan."
                            } else {
                                "Berhasil sinkronkan ${syncResult.customers.size} data TO ke Cloud Firestore."
                            }
                            transientState.update {
                                it.copy(syncState = SyncUiState.Success(msg), snackbarMessage = msg)
                            }
                            onSuccess()
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "Gagal menyimpan data GSheet ke Cloud Firestore."
                            transientState.update {
                                it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg)
                            }
                        }
                    )
                },
                onFailure = { error ->
                    val msg = error.message ?: "Gagal terhubung ke Google Sheets."
                    transientState.update {
                        it.copy(syncState = SyncUiState.Error(msg), snackbarMessage = msg)
                    }
                }
            )
        }
    }

    fun quickMarkInspectedToday(customer: Customer) {
        if (!requireAdmin()) return
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val updated = customer.copy(tanggalTerakhirDiperiksa = today)
        saveCustomer(customer = updated, isEdit = true)
    }

    fun saveCustomer(customer: Customer, isEdit: Boolean, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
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
                    val config = uiState.value.config
                    if (config.isWriteEnabled) {
                        if (isEdit) gsheetRepo.updateCustomer(config.appsScriptUrl, savedCustomer)
                        else gsheetRepo.createCustomer(config.appsScriptUrl, savedCustomer)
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
                            snackbarMessage = if (isEdit) "Data TO diperbarui di Cloud Firestore." else "Data TO baru disimpan ke Cloud Firestore."
                        )
                    }
                    onDone()
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = error.localizedMessage ?: "Gagal menyimpan data ke Cloud Firestore."
                        )
                    }
                }
            )
        }
    }

    fun deleteCustomer(customer: Customer, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        val ready = bootstrapState.value ?: return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            firestoreRepo.deleteCustomer(ready.workspaceId, customer.id).fold(
                onSuccess = {
                    val config = uiState.value.config
                    if (config.isWriteEnabled) {
                        gsheetRepo.deleteCustomer(config.appsScriptUrl, customer.id)
                    }
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            selectedCustomer = null,
                            snackbarMessage = "${customer.name} dihapus dari Cloud Firestore."
                        )
                    }
                    onDone()
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isSavingMutation = false,
                            snackbarMessage = error.localizedMessage ?: "Gagal menghapus pelanggan di Cloud Firestore."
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
                showSnackbar(err.localizedMessage ?: "Gagal mengirim pesan ke Cloud Firestore.")
            }
            firestoreRepo.touchPresence(wsId)
        }
    }

    fun setChatDisabled(disabled: Boolean) {
        if (!requireAdmin()) return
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

    private fun startPresenceAndSheetSyncLoop() {
        viewModelScope.launch {
            var cycle = 0
            while (isActive) {
                delay(30_000L)
                cycle++
                val ready = bootstrapState.value ?: continue
                transientState.update { it.copy(presenceNowMs = System.currentTimeMillis()) }
                firestoreRepo.touchPresence(ready.workspaceId)

                // Admin checks external Google Sheet every 60s if a GSheet URL is linked
                if (cycle % 2 == 0 && ready.role == UserRole.ADMIN) {
                    pollExternalGSheetIfLinked(ready.workspaceId)
                }
            }
        }
    }

    private suspend fun pollExternalGSheetIfLinked(workspaceId: String) {
        if (transientState.value.isSavingMutation || transientState.value.syncState is SyncUiState.Loading) return
        val config = uiState.value.config
        if (!config.hasCloudLink || config.mode == ConnectionMode.LOCAL_ADMIN_SHEET) return
        val previous = uiState.value.allCustomers
        gsheetRepo.syncFromSheet(config).onSuccess { syncResult ->
            val added = findNewlyAddedCustomers(previous, syncResult.customers)
            if (added.isNotEmpty() && previous.isNotEmpty()) {
                val memberUids = uiState.value.users.map { it.id }.ifEmpty { listOf(authenticatedUid) }
                firestoreRepo.batchUpsertCustomers(
                    workspaceId = workspaceId,
                    ownerId = authenticatedUid,
                    memberUids = memberUids,
                    customers = added
                )
                firestoreRepo.recordNewToAdditionSummary(
                    workspaceId,
                    "GSheet menambahkan ${added.size} data TO baru"
                )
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
