package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.gsheet.CsvParser
import com.example.data.gsheet.GoogleSheetUrlParser
import com.example.data.gsheet.GoogleSheetsRepository
import com.example.data.local.AccountDatabaseConfig
import com.example.data.local.AccountDatabaseFileStore
import com.example.data.local.AuthPreferencesStore
import com.example.data.local.ChatCommunityStore
import com.example.data.local.SheetPreferencesStore
import com.example.model.AuthSession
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
import com.example.util.PasswordHasher
import com.example.util.ToNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    val currentUser: UserAccount? = null,
    val hasAnyAdmin: Boolean = false,
    val users: List<UserAccount> = emptyList(),
    val onlineUserIds: Set<String> = emptySet(),
    val accountDbConfig: AccountDatabaseConfig = AccountDatabaseConfig(),
    val accountDbFileName: String = AccountDatabaseFileStore.ACCOUNT_DB_FILE_NAME,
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
    val inMemorySessionUserId: String? = null,
    val presenceNowMs: Long = System.currentTimeMillis(),
    val authError: String? = null,
    val isAuthLoading: Boolean = false,
    val selectedCustomer: Customer? = null,
    val focusedMapCustomerId: String? = null,
    val syncState: SyncUiState = SyncUiState.Idle,
    val isSavingMutation: Boolean = false,
    val snackbarMessage: String? = null
)

private data class AuthSnapshot(
    val users: List<UserAccount>,
    val accountConfig: AccountDatabaseConfig,
    val persistedSession: AuthSession?
)

private data class ChatSnapshot(
    val messages: List<ChatMessage>,
    val chatConfig: ChatCommunityState,
    val notifications: List<ToNotificationEvent>
)

class CustomerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = GoogleSheetsRepository(application.applicationContext)
    private val store = SheetPreferencesStore(application.applicationContext)
    private val authStore = AuthPreferencesStore(application.applicationContext)
    private val accountDbStore = AccountDatabaseFileStore(application.applicationContext)
    private val chatStore = ChatCommunityStore(application.applicationContext)

    private val filterCriteria = MutableStateFlow(
        FilterCriteria(
            searchQuery = "",
            selectedCategory = "Semua",
            sortOption = CustomerSortOption.NAME_ASC,
            userLocation = null
        )
    )
    private val transientState = MutableStateFlow(TransientUiState())

    private val authCombinedFlow = combine(
        accountDbStore.accountsFlow,
        accountDbStore.accountConfigFlow,
        authStore.sessionFlow
    ) { users, accountConfig, session ->
        AuthSnapshot(users = users, accountConfig = accountConfig, persistedSession = session)
    }

    private val chatCombinedFlow = combine(
        chatStore.messagesFlow,
        chatStore.chatConfigFlow,
        chatStore.notificationsFlow
    ) { messages, chatConfig, notifications ->
        ChatSnapshot(messages = messages, chatConfig = chatConfig, notifications = notifications)
    }

    private val uiInputsFlow = combine(
        filterCriteria,
        transientState
    ) { filters, transient ->
        filters to transient
    }

    val uiState: StateFlow<CustomerUiState> = combine(
        authCombinedFlow,
        chatCombinedFlow,
        store.sheetConfigFlow,
        store.cachedCustomersFlow,
        uiInputsFlow
    ) { authSnap, chatSnap, config, customers, (filters, transient) ->
        val activeUserId = transient.inMemorySessionUserId ?: authSnap.persistedSession?.userId
        val currentUser = authSnap.users.find { it.id == activeUserId && it.isActive }
        val hasAnyAdmin = authSnap.users.any { it.role == UserRole.ADMIN && it.isActive }
        val nowMs = transient.presenceNowMs
        val onlineIds = authSnap.users
            .filter { it.isActive && (it.id == currentUser?.id || it.isOnline(nowMs)) }
            .map { it.id }
            .toSet()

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
                c.notes.lowercase().contains(query) ||
                c.extraFields.values.any { it.lowercase().contains(query) }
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
            currentUser = currentUser,
            hasAnyAdmin = hasAnyAdmin,
            users = authSnap.users,
            onlineUserIds = onlineIds,
            accountDbConfig = authSnap.accountConfig,
            accountDbFileName = AccountDatabaseFileStore.ACCOUNT_DB_FILE_NAME,
            chatMessages = chatSnap.messages,
            chatConfig = chatSnap.chatConfig,
            toNotifications = chatSnap.notifications,
            authError = transient.authError,
            isAuthLoading = transient.isAuthLoading,
            config = config,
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
        viewModelScope.launch {
            val legacyUsers = authStore.usersFlow.first()
            if (legacyUsers.isNotEmpty()) {
                accountDbStore.migrateFromLegacyIfNeeded(legacyUsers)
                authStore.saveUsers(emptyList())
            }
            val session = authStore.sessionFlow.first()
            if (session != null) {
                touchUserPresence(session.userId, System.currentTimeMillis())
            }
            transientState.update { it.copy(isAuthInitialized = true) }
            if (LocationAndIntentHelper.hasLocationPermission(getApplication())) {
                refreshUserLocation()
            }
        }
        startRealtimePollingLoop()
    }

    // --- Authentication & Role-Based Access Control ---

    fun registerFirstAdmin(
        fullName: String,
        username: String,
        password: String,
        confirmPassword: String
    ) {
        val cleanName = fullName.trim()
        val cleanUser = username.trim()
        if (cleanName.isBlank()) {
            transientState.update { it.copy(authError = "Nama lengkap wajib diisi.") }
            return
        }
        if (!USERNAME_REGEX.matches(cleanUser)) {
            transientState.update {
                it.copy(authError = "Username minimal 3 karakter (huruf, angka, titik, atau underscore).")
            }
            return
        }
        if (password.length < 6) {
            transientState.update { it.copy(authError = "Password minimal 6 karakter.") }
            return
        }
        if (password != confirmPassword) {
            transientState.update { it.copy(authError = "Konfirmasi password tidak cocok.") }
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            val existingUsers = accountDbStore.accountsFlow.first()
            if (existingUsers.any { it.role == UserRole.ADMIN && it.isActive }) {
                transientState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = "Akun Admin sudah terdaftar. Silakan masuk menggunakan form login."
                    )
                }
                return@launch
            }

            val hash = withContext(Dispatchers.Default) { PasswordHasher.hashPassword(password) }
            val adminUser = UserAccount(
                id = "usr-admin-${System.currentTimeMillis()}",
                fullName = cleanName,
                username = cleanUser,
                passwordHash = hash,
                role = UserRole.ADMIN,
                isActive = true
            )
            val merged = existingUsers.filterNot { it.username.equals(cleanUser, ignoreCase = true) } + adminUser
            accountDbStore.saveAccounts(merged)
            authStore.saveSession(AuthSession(userId = adminUser.id, rememberMe = true))
            transientState.update {
                it.copy(
                    isAuthLoading = false,
                    inMemorySessionUserId = adminUser.id,
                    authError = null,
                    snackbarMessage = "Akun Admin '${adminUser.fullName}' berhasil disimpan di file database akun."
                )
            }
        }
    }

    fun login(username: String, password: String, rememberMe: Boolean) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            transientState.update { it.copy(authError = "Username dan password wajib diisi.") }
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }

            // Refresh users from standalone Account Apps Script (preferred) or shared sheet Apps Script
            val currentConfig = store.sheetConfigFlow.first()
            val accountConfig = accountDbStore.accountConfigFlow.first()
            val accountScriptUrl = accountConfig.accountAppsScriptUrl.ifBlank {
                if (currentConfig.isWriteEnabled) currentConfig.appsScriptUrl else ""
            }
            var users = accountDbStore.accountsFlow.first()
            if (accountScriptUrl.isNotBlank()) {
                repository.fetchUsersFromAppsScript(accountScriptUrl).onSuccess { remoteUsers ->
                    if (remoteUsers.isNotEmpty()) {
                        users = mergeRemoteAndLocalUsers(users, remoteUsers)
                        accountDbStore.saveAccounts(users)
                    }
                }
            }

            val matched = users.find { it.username.equals(cleanUser, ignoreCase = true) }
            if (matched == null) {
                transientState.update {
                    it.copy(isAuthLoading = false, authError = "Username atau password salah.")
                }
                return@launch
            }
            if (!matched.isActive) {
                transientState.update {
                    it.copy(isAuthLoading = false, authError = "Akun ini sedang dinonaktifkan oleh Admin.")
                }
                return@launch
            }

            val valid = withContext(Dispatchers.Default) {
                PasswordHasher.verifyPassword(password, matched.passwordHash)
            }
            if (!valid) {
                transientState.update {
                    it.copy(isAuthLoading = false, authError = "Username atau password salah.")
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val updatedUsers = users.map {
                if (it.id == matched.id) it.copy(lastSeenEpochMs = now) else it
            }
            accountDbStore.saveAccounts(updatedUsers)
            if (accountScriptUrl.isNotBlank()) {
                repository.sendUserHeartbeat(accountScriptUrl, matched.id, matched.username, now)
            }

            if (rememberMe) {
                authStore.saveSession(AuthSession(userId = matched.id, rememberMe = true))
            } else {
                authStore.saveSession(null)
            }
            transientState.update {
                it.copy(
                    isAuthLoading = false,
                    inMemorySessionUserId = matched.id,
                    presenceNowMs = now,
                    authError = null,
                    snackbarMessage = "Selamat datang, ${matched.fullName} (${matched.role.shortLabel})."
                )
            }
        }
    }

    fun connectServerFromLogin(appsScriptUrl: String) {
        val parsed = GoogleSheetUrlParser.parseInput(appsScriptUrl)
        if (parsed.isFailure) {
            transientState.update {
                it.copy(authError = parsed.exceptionOrNull()?.message ?: "URL Apps Script tidak valid.")
            }
            return
        }
        val config = parsed.getOrThrow()
        if (config.mode != ConnectionMode.APPS_SCRIPT) {
            transientState.update {
                it.copy(authError = "Untuk sinkronisasi login antar perangkat, gunakan URL Google Apps Script (/exec).")
            }
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isAuthLoading = true, authError = null) }
            val usersResult = repository.fetchUsersFromAppsScript(config.appsScriptUrl)
            val syncResult = repository.syncFromSheet(config)

            if (usersResult.isFailure && syncResult.isFailure) {
                transientState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = usersResult.exceptionOrNull()?.message ?: "Gagal terhubung ke server Apps Script."
                    )
                }
                return@launch
            }

            usersResult.onSuccess { remoteUsers ->
                if (remoteUsers.isNotEmpty()) {
                    val localUsers = accountDbStore.accountsFlow.first()
                    accountDbStore.saveAccounts(mergeRemoteAndLocalUsers(localUsers, remoteUsers))
                    accountDbStore.saveAccountConfig(
                        accountDbStore.accountConfigFlow.first().copy(
                            accountAppsScriptUrl = config.appsScriptUrl,
                            lastSyncEpochMs = System.currentTimeMillis()
                        )
                    )
                }
            }
            syncResult.onSuccess { res ->
                val hasAccountHeadersOnly = res.diagnostics.detectedHeaders.any {
                    it.equals("passwordHash", ignoreCase = true) || it.equals("username", ignoreCase = true)
                }
                if (!hasAccountHeadersOnly && res.customers.isNotEmpty()) {
                    store.saveSyncSnapshot(
                        config.copy(
                            lastSyncEpochMs = System.currentTimeMillis(),
                            diagnostics = res.diagnostics
                        ),
                        res.customers
                    )
                }
            }
            transientState.update {
                it.copy(
                    isAuthLoading = false,
                    authError = null,
                    snackbarMessage = "File database akun terhubung. Silakan masuk dengan akun Anda."
                )
            }
        }
    }

    fun logout() {
        val current = uiState.value.currentUser
        viewModelScope.launch {
            if (current != null) {
                touchUserPresence(current.id, 0L)
            }
            authStore.saveSession(null)
            transientState.update {
                it.copy(
                    inMemorySessionUserId = null,
                    selectedCustomer = null,
                    focusedMapCustomerId = null,
                    authError = null,
                    snackbarMessage = "Anda telah keluar dari aplikasi."
                )
            }
        }
    }

    fun clearAuthError() {
        transientState.update { it.copy(authError = null) }
    }

    // --- Admin User Management ---

    fun createUser(
        fullName: String,
        username: String,
        password: String,
        role: UserRole,
        onDone: () -> Unit = {}
    ) {
        if (!requireAdmin()) return
        val cleanName = fullName.trim()
        val cleanUser = username.trim()
        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap user wajib diisi.")
            return
        }
        if (!USERNAME_REGEX.matches(cleanUser)) {
            showSnackbar("Username minimal 3 karakter (huruf, angka, titik, atau underscore).")
            return
        }
        if (password.length < 6) {
            showSnackbar("Password minimal 6 karakter.")
            return
        }

        viewModelScope.launch {
            val users = accountDbStore.accountsFlow.first()
            if (users.any { it.username.equals(cleanUser, ignoreCase = true) }) {
                showSnackbar("Username '$cleanUser' sudah digunakan.")
                return@launch
            }
            val hash = withContext(Dispatchers.Default) { PasswordHasher.hashPassword(password) }
            val newUser = UserAccount(
                id = "usr-${System.currentTimeMillis()}",
                fullName = cleanName,
                username = cleanUser,
                passwordHash = hash,
                role = role,
                isActive = true
            )
            val updated = users + newUser
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar("User '${newUser.fullName}' (${role.shortLabel}) ditambahkan ke file database akun.")
            onDone()
        }
    }

    fun toggleUserActive(target: UserAccount) {
        if (!requireAdmin()) return
        if (target.id == uiState.value.currentUser?.id) {
            showSnackbar("Anda tidak dapat menonaktifkan akun sendiri.")
            return
        }
        viewModelScope.launch {
            val users = accountDbStore.accountsFlow.first()
            val updated = users.map {
                if (it.id == target.id) it.copy(isActive = !it.isActive) else it
            }
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar(
                if (!target.isActive) "${target.fullName} diaktifkan." else "${target.fullName} dinonaktifkan."
            )
        }
    }

    fun resetUserPassword(target: UserAccount, newPassword: String, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        if (newPassword.length < 6) {
            showSnackbar("Password baru minimal 6 karakter.")
            return
        }
        viewModelScope.launch {
            val hash = withContext(Dispatchers.Default) { PasswordHasher.hashPassword(newPassword) }
            val users = accountDbStore.accountsFlow.first()
            val updated = users.map {
                if (it.id == target.id) it.copy(passwordHash = hash) else it
            }
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar("Password untuk @${target.username} diperbarui.")
            onDone()
        }
    }

    fun changeOwnPassword(oldPassword: String, newPassword: String, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        val current = uiState.value.currentUser ?: return
        if (newPassword.length < 6) {
            showSnackbar("Password baru minimal 6 karakter.")
            return
        }
        viewModelScope.launch {
            val validOld = withContext(Dispatchers.Default) {
                PasswordHasher.verifyPassword(oldPassword, current.passwordHash)
            }
            if (!validOld) {
                showSnackbar("Password lama tidak sesuai.")
                return@launch
            }
            val newHash = withContext(Dispatchers.Default) { PasswordHasher.hashPassword(newPassword) }
            val users = accountDbStore.accountsFlow.first()
            val updated = users.map {
                if (it.id == current.id) it.copy(passwordHash = newHash) else it
            }
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar("Password Anda berhasil diperbarui.")
            onDone()
        }
    }

    fun updateOwnProfilePhoto(imageUri: Uri) {
        val current = uiState.value.currentUser ?: return
        viewModelScope.launch {
            val saved = ImageStorageHelper.savePickedImage(
                context = getApplication(),
                sourceUri = imageUri,
                subDir = "avatars",
                fileNamePrefix = "avatar_${current.id}",
                maxDimensionPx = 384
            )
            saved.fold(
                onSuccess = { res ->
                    val users = accountDbStore.accountsFlow.first()
                    val updated = users.map {
                        if (it.id == current.id) it.copy(profilePhotoUri = res.internalPath) else it
                    }
                    accountDbStore.saveAccounts(updated)
                    showSnackbar("Foto profil Anda berhasil diperbarui.")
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
        val cleanName = fullName.trim()
        if (cleanName.isBlank()) {
            showSnackbar("Nama lengkap wajib diisi.")
            return
        }

        viewModelScope.launch {
            val users = accountDbStore.accountsFlow.first()
            if (target.role == UserRole.ADMIN && role != UserRole.ADMIN &&
                users.count { it.role == UserRole.ADMIN && it.isActive } <= 1
            ) {
                showSnackbar("Harus ada minimal satu Admin aktif.")
                return@launch
            }

            var resolvedPhoto = target.profilePhotoUri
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

            val updated = users.map {
                if (it.id == target.id) {
                    it.copy(
                        fullName = cleanName,
                        role = role,
                        profilePhotoUri = resolvedPhoto
                    )
                } else {
                    it
                }
            }
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar("Data user '${cleanName}' diperbarui di file database akun.")
            onDone()
        }
    }

    fun deleteUser(target: UserAccount) {
        if (!requireAdmin()) return
        if (target.id == uiState.value.currentUser?.id) {
            showSnackbar("Anda tidak dapat menghapus akun yang sedang login.")
            return
        }
        viewModelScope.launch {
            val users = accountDbStore.accountsFlow.first()
            if (target.role == UserRole.ADMIN && users.count { it.role == UserRole.ADMIN && it.isActive } <= 1) {
                showSnackbar("Harus ada minimal satu Admin aktif.")
                return@launch
            }
            val updated = users.filterNot { it.id == target.id }
            accountDbStore.saveAccounts(updated)
            syncUsersIfAppsScriptEnabled(updated)
            showSnackbar("User '${target.fullName}' dihapus dari file database akun.")
        }
    }

    fun exportAccountDatabaseToUri(uri: Uri) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val users = accountDbStore.accountsFlow.first()
            val csvText = AccountDatabaseFileStore.exportAccountsToCsv(users)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri)?.bufferedWriter()?.use { it.write(csvText) }
                        ?: throw IllegalStateException("Tidak dapat menulis file database akun.")
                }
            }
            result.fold(
                onSuccess = {
                    showSnackbar("File database akun berhasil diekspor (${users.size} akun).")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor file database akun.")
                }
            )
        }
    }

    fun importAccountDatabaseFromUri(uri: Uri) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawText = getApplication<Application>().contentResolver
                        .openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Tidak dapat membaca file database akun.")
                    AccountDatabaseFileStore.parseAccountsFileContent(rawText)
                }
            }
            result.fold(
                onSuccess = { imported ->
                    if (imported.isEmpty()) {
                        transientState.update { it.copy(isSavingMutation = false) }
                        showSnackbar("File akun kosong atau format kolom tidak sesuai.")
                        return@launch
                    }
                    val currentAdmin = uiState.value.currentUser
                    val currentUsers = accountDbStore.accountsFlow.first()
                    val merged = mergeRemoteAndLocalUsers(currentUsers, imported).let { list ->
                        if (currentAdmin != null && list.none { it.id == currentAdmin.id }) {
                            list + currentAdmin
                        } else list
                    }
                    accountDbStore.saveAccounts(merged)
                    syncUsersIfAppsScriptEnabled(merged)
                    transientState.update { it.copy(isSavingMutation = false) }
                    showSnackbar("Berhasil impor ${imported.size} akun ke file database akun.")
                },
                onFailure = { err ->
                    transientState.update { it.copy(isSavingMutation = false) }
                    showSnackbar(err.message ?: "Gagal mengimpor file database akun.")
                }
            )
        }
    }

    fun connectAccountDatabaseSheet(rawUrl: String) {
        if (!requireAdmin()) return
        val parsed = GoogleSheetUrlParser.parseInput(rawUrl)
        if (parsed.isFailure) {
            showSnackbar(parsed.exceptionOrNull()?.message ?: "URL Apps Script akun tidak valid.")
            return
        }
        val sheetParsed = parsed.getOrThrow()
        if (sheetParsed.mode != ConnectionMode.APPS_SCRIPT) {
            showSnackbar("Gunakan URL Web App Google Apps Script (/exec) khusus database akun.")
            return
        }
        viewModelScope.launch {
            transientState.update { it.copy(isSavingMutation = true) }
            val localUsers = accountDbStore.accountsFlow.first()
            val fetchRes = repository.fetchUsersFromAppsScript(sheetParsed.appsScriptUrl)
            val finalUsers = fetchRes.getOrNull()?.let { remote ->
                if (remote.isNotEmpty()) mergeRemoteAndLocalUsers(localUsers, remote) else localUsers
            } ?: localUsers
            accountDbStore.saveAccounts(finalUsers)
            val pushRes = repository.syncUsersWithAppsScript(sheetParsed.appsScriptUrl, finalUsers)
            transientState.update { it.copy(isSavingMutation = false) }
            pushRes.fold(
                onSuccess = {
                    accountDbStore.saveAccountConfig(
                        AccountDatabaseConfig(
                            accountAppsScriptUrl = sheetParsed.appsScriptUrl,
                            lastSyncEpochMs = System.currentTimeMillis()
                        )
                    )
                    showSnackbar("Google Sheet Akun terpisah tersinkron (${finalUsers.size} akun).")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal menyinkronkan ke Google Sheet akun.")
                }
            )
        }
    }

    fun syncUsersWithSheet() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val accountScriptUrl = accountDbStore.accountConfigFlow.first().accountAppsScriptUrl
            val customerConfig = store.sheetConfigFlow.first()
            val targetUrl = accountScriptUrl.ifBlank {
                if (customerConfig.isWriteEnabled) customerConfig.appsScriptUrl else ""
            }
            if (targetUrl.isBlank()) {
                showSnackbar("Tempel URL Apps Script Akun Terpisah atau URL Apps Script utama terlebih dahulu.")
                return@launch
            }
            transientState.update { it.copy(isSavingMutation = true) }
            val localUsers = accountDbStore.accountsFlow.first()
            val result = repository.syncUsersWithAppsScript(targetUrl, localUsers)
            transientState.update { it.copy(isSavingMutation = false) }
            result.fold(
                onSuccess = {
                    if (accountScriptUrl.isNotBlank()) {
                        accountDbStore.saveAccountConfig(
                            accountDbStore.accountConfigFlow.first().copy(lastSyncEpochMs = System.currentTimeMillis())
                        )
                    }
                    showSnackbar("Daftar ${localUsers.size} akun disinkronkan ke Google Sheet Akun.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal menyinkronkan akun ke GSheet.")
                }
            )
        }
    }

    fun pushAllCustomersToSheet() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val config = store.sheetConfigFlow.first()
            if (!config.isWriteEnabled) {
                showSnackbar("Hubungkan URL Apps Script (/exec) agar dapat menulis seluruh data ke Google Sheet.")
                return@launch
            }
            val customers = store.cachedCustomersFlow.first()
            transientState.update { it.copy(isSavingMutation = true) }
            val result = repository.syncAllCustomersWithAppsScript(config.appsScriptUrl, customers)
            transientState.update { it.copy(isSavingMutation = false) }
            result.fold(
                onSuccess = {
                    store.saveSyncSnapshot(
                        config.copy(
                            lastSyncEpochMs = System.currentTimeMillis(),
                            diagnostics = SheetDiagnostics(
                                detectedHeaders = CsvParser.CANONICAL_HEADERS,
                                totalRows = customers.size,
                                mappedLocationsCount = customers.count { it.hasValidCoordinates }
                            )
                        ),
                        customers
                    )
                    showSnackbar("${customers.size} baris pelanggan berhasil diperbarui ke Google Sheet.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal memperbarui data ke Google Sheet.")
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

    private suspend fun syncUsersIfAppsScriptEnabled(users: List<UserAccount>) {
        val accountScriptUrl = accountDbStore.accountConfigFlow.first().accountAppsScriptUrl
        val customerConfig = store.sheetConfigFlow.first()
        val targetUrl = accountScriptUrl.ifBlank {
            if (customerConfig.isWriteEnabled) customerConfig.appsScriptUrl else ""
        }
        if (targetUrl.isNotBlank()) {
            repository.syncUsersWithAppsScript(targetUrl, users)
        }
    }

    private fun mergeRemoteAndLocalUsers(
        local: List<UserAccount>,
        remote: List<UserAccount>
    ): List<UserAccount> {
        val byUsername = linkedMapOf<String, UserAccount>()
        local.forEach { byUsername[it.username.lowercase()] = it }
        remote.forEach { r ->
            val existing = byUsername[r.username.lowercase()]
            byUsername[r.username.lowercase()] = if (existing != null && r.profilePhotoUri.isBlank()) {
                r.copy(profilePhotoUri = existing.profilePhotoUri)
            } else {
                r
            }
        }
        return byUsername.values.toList()
    }

    // --- Spreadsheet & Map Operations ---

    fun initializeLocalAdminSpreadsheet() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val currentCustomers = store.cachedCustomersFlow.first()
            val currentConfig = store.sheetConfigFlow.first()
            val newConfig = SheetConfig(
                rawInput = currentConfig.rawInput,
                mode = ConnectionMode.LOCAL_ADMIN_SHEET,
                lastSyncEpochMs = System.currentTimeMillis(),
                diagnostics = SheetDiagnostics(
                    detectedHeaders = CsvParser.CANONICAL_HEADERS,
                    totalRows = currentCustomers.size,
                    mappedLocationsCount = currentCustomers.count { it.hasValidCoordinates }
                )
            )
            store.saveSyncSnapshot(newConfig, currentCustomers)
            showSnackbar("Spreadsheet Admin siap digunakan. Anda dapat menambah, mengedit, dan mengekspor data.")
        }
    }

    fun importCsvFromUri(uri: Uri) {
        if (!requireAdmin()) return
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
                    val config = SheetConfig(
                        mode = ConnectionMode.LOCAL_ADMIN_SHEET,
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = diagnostics
                    )
                    store.saveSyncSnapshot(config, customers)
                    val msg = "Berhasil impor ${customers.size} pelanggan (${diagnostics.mappedLocationsCount} geotag) ke Spreadsheet Admin."
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Success(msg),
                            snackbarMessage = msg
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gagal mengimpor file CSV."
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Error(msg),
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
            val customers = store.cachedCustomersFlow.first()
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
                    showSnackbar("Spreadsheet berhasil diekspor (${customers.size} baris). Buka dengan Google Sheets.")
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Gagal mengekspor CSV.")
                }
            )
        }
    }

    fun connectAndSync(rawUrl: String, onSuccess: () -> Unit = {}) {
        if (!requireAdmin()) return
        val parsed = GoogleSheetUrlParser.parseInput(rawUrl)
        if (parsed.isFailure) {
            val msg = parsed.exceptionOrNull()?.message ?: "URL tidak valid."
            transientState.update { it.copy(syncState = SyncUiState.Error(msg)) }
            return
        }
        val config = parsed.getOrThrow()
        performSync(config, onSuccess)
    }

    fun refreshSync() {
        viewModelScope.launch {
            val currentConfig = store.sheetConfigFlow.first()
            if (currentConfig.mode == ConnectionMode.LOCAL_ADMIN_SHEET) {
                showSnackbar("Menggunakan Spreadsheet Admin lokal. Ekspor CSV atau hubungkan Apps Script untuk sinkron cloud.")
                return@launch
            }
            if (!currentConfig.isConnected) {
                transientState.update {
                    it.copy(syncState = SyncUiState.Error("Belum ada Google Sheet yang terhubung."))
                }
                return@launch
            }
            performSync(currentConfig)
        }
    }

    private fun performSync(config: SheetConfig, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            transientState.update { it.copy(syncState = SyncUiState.Loading) }
            val previousCustomers = store.cachedCustomersFlow.first()
            val result = repository.syncFromSheet(config)
            result.fold(
                onSuccess = { syncResult ->
                    val updatedConfig = config.copy(
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = syncResult.diagnostics
                    )
                    store.saveSyncSnapshot(updatedConfig, syncResult.customers)
                    val added = findNewlyAddedCustomers(previousCustomers, syncResult.customers)
                    if (added.isNotEmpty() && previousCustomers.isNotEmpty()) {
                        recordAndNotifyNewTo(added, "Google Sheet")
                    }
                    val msg = if (added.isNotEmpty() && previousCustomers.isNotEmpty()) {
                        "Sinkron selesai: ${added.size} data TO baru ditambahkan di Google Sheet."
                    } else {
                        "Berhasil sinkronkan ${syncResult.customers.size} data TO (${syncResult.diagnostics.mappedLocationsCount} titik peta)."
                    }
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Success(msg),
                            snackbarMessage = msg
                        )
                    }
                    onSuccess()
                },
                onFailure = { error ->
                    val msg = error.message ?: "Gagal terhubung ke Google Sheets."
                    transientState.update {
                        it.copy(
                            syncState = SyncUiState.Error(msg),
                            snackbarMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun disconnectSheet() {
        if (!requireAdmin()) return
        viewModelScope.launch {
            store.clearAll()
            transientState.update {
                it.copy(
                    selectedCustomer = null,
                    focusedMapCustomerId = null,
                    syncState = SyncUiState.Idle,
                    snackbarMessage = "Koneksi Google Sheets diputuskan dan cache dihapus."
                )
            }
        }
    }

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

    fun saveCustomer(customer: Customer, isEdit: Boolean, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val config = store.sheetConfigFlow.first()
            transientState.update { it.copy(isSavingMutation = true) }

            if (config.isWriteEnabled) {
                val result = if (isEdit) {
                    repository.updateCustomer(config.appsScriptUrl, customer)
                } else {
                    repository.createCustomer(config.appsScriptUrl, customer)
                }
                result.fold(
                    onSuccess = {
                        // Also preserve local house photo path if Apps Script sheet didn't echo it back
                        val currentList = store.cachedCustomersFlow.first()
                        val updatedList = if (isEdit) {
                            currentList.map { if (it.id == customer.id) customer else it }
                        } else {
                            currentList + customer
                        }
                        store.saveSyncSnapshot(config, updatedList)
                        if (!isEdit) {
                            recordAndNotifyNewTo(listOf(customer), "Google Sheet")
                        }
                        transientState.update {
                            it.copy(
                                isSavingMutation = false,
                                selectedCustomer = if (isEdit) customer else it.selectedCustomer,
                                snackbarMessage = if (isEdit) "Data TO diperbarui di GSheet." else "Data TO baru ditambahkan ke GSheet."
                            )
                        }
                        onDone()
                    },
                    onFailure = { error ->
                        transientState.update {
                            it.copy(
                                isSavingMutation = false,
                                snackbarMessage = error.message ?: "Gagal menyimpan perubahan ke Google Sheet."
                            )
                        }
                    }
                )
            } else {
                // Save directly to Admin Spreadsheet in app (auto-promoting NONE -> LOCAL_ADMIN_SHEET)
                val currentList = store.cachedCustomersFlow.first()
                val updatedList = if (isEdit) {
                    currentList.map { if (it.id == customer.id) customer else it }
                } else {
                    currentList + customer
                }
                val activeConfig = if (config.mode == ConnectionMode.NONE) {
                    SheetConfig(
                        mode = ConnectionMode.LOCAL_ADMIN_SHEET,
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = SheetDiagnostics(
                            detectedHeaders = CsvParser.CANONICAL_HEADERS,
                            totalRows = updatedList.size,
                            mappedLocationsCount = updatedList.count { it.hasValidCoordinates }
                        )
                    )
                } else {
                    config.copy(
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = (config.diagnostics ?: SheetDiagnostics()).copy(
                            totalRows = updatedList.size,
                            mappedLocationsCount = updatedList.count { it.hasValidCoordinates }
                        )
                    )
                }
                store.saveSyncSnapshot(activeConfig, updatedList)
                if (!isEdit) {
                    recordAndNotifyNewTo(listOf(customer), "Spreadsheet Admin")
                }
                transientState.update {
                    it.copy(
                        isSavingMutation = false,
                        selectedCustomer = if (isEdit) customer else it.selectedCustomer,
                        snackbarMessage = if (isEdit) "Data TO diperbarui di Spreadsheet Admin." else "Data TO ditambahkan ke Spreadsheet Admin."
                    )
                }
                onDone()
            }
        }
    }

    fun deleteCustomer(customer: Customer, onDone: () -> Unit = {}) {
        if (!requireAdmin()) return
        viewModelScope.launch {
            val config = store.sheetConfigFlow.first()
            transientState.update { it.copy(isSavingMutation = true) }

            if (config.isWriteEnabled) {
                val result = repository.deleteCustomer(config.appsScriptUrl, customer.id)
                result.fold(
                    onSuccess = {
                        val updatedList = store.cachedCustomersFlow.first().filterNot { it.id == customer.id }
                        store.saveSyncSnapshot(config, updatedList)
                        transientState.update {
                            it.copy(
                                isSavingMutation = false,
                                selectedCustomer = null,
                                snackbarMessage = "${customer.name} dihapus dari Google Sheet."
                            )
                        }
                        onDone()
                    },
                    onFailure = { error ->
                        transientState.update {
                            it.copy(
                                isSavingMutation = false,
                                snackbarMessage = error.message ?: "Gagal menghapus pelanggan."
                            )
                        }
                    }
                )
            } else {
                val updatedList = store.cachedCustomersFlow.first().filterNot { it.id == customer.id }
                val updatedConfig = config.copy(
                    lastSyncEpochMs = System.currentTimeMillis(),
                    diagnostics = config.diagnostics?.copy(
                        totalRows = updatedList.size,
                        mappedLocationsCount = updatedList.count { it.hasValidCoordinates }
                    )
                )
                store.saveSyncSnapshot(updatedConfig, updatedList)
                transientState.update {
                    it.copy(
                        isSavingMutation = false,
                        selectedCustomer = null,
                        snackbarMessage = "${customer.name} dihapus dari Spreadsheet Admin."
                    )
                }
                onDone()
            }
        }
    }

    // --- Chat Community, Online Presence & TO Notifications ---

    fun sendChatMessage(
        rawText: String,
        isQuestion: Boolean,
        referencedCustomer: Customer?
    ) {
        val sender = uiState.value.currentUser ?: return
        val cleanText = rawText.trim()
        if (cleanText.isBlank()) return

        if (uiState.value.chatConfig.isChatDisabled && sender.role != UserRole.ADMIN) {
            showSnackbar("Chat sedang dinonaktifkan sementara oleh Admin.")
            return
        }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val message = ChatMessage(
                id = "msg-${now}-${sender.username}",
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

            val updatedMessages = chatStore.messagesFlow.first() + message
            chatStore.saveMessages(updatedMessages)
            touchUserPresence(sender.id, now)

            val scriptUrl = resolveActiveAppsScriptUrl()
            if (scriptUrl.isNotBlank()) {
                repository.sendChatMessageToAppsScript(scriptUrl, message).onFailure { err ->
                    showSnackbar("Pesan tersimpan lokal (sinkron GSheet gagal: ${err.message})")
                }
            }
        }
    }

    fun setChatDisabled(disabled: Boolean) {
        if (!requireAdmin()) return
        val admin = uiState.value.currentUser ?: return
        viewModelScope.launch {
            val notice = if (disabled) {
                "Chat dinonaktifkan sementara oleh Admin (${admin.fullName})."
            } else {
                ""
            }
            val nextState = ChatCommunityState(
                isChatDisabled = disabled,
                disabledBy = admin.fullName,
                disabledNotice = notice.ifBlank { "Chat dinonaktifkan sementara oleh Admin." },
                updatedAtMs = System.currentTimeMillis()
            )
            chatStore.saveChatConfig(nextState)

            val scriptUrl = resolveActiveAppsScriptUrl()
            if (scriptUrl.isNotBlank()) {
                repository.setChatDisabledInAppsScript(
                    appsScriptUrl = scriptUrl,
                    isDisabled = disabled,
                    adminUsername = admin.username,
                    disabledBy = admin.fullName,
                    disabledNotice = nextState.disabledNotice
                )
            }
            showSnackbar(
                if (disabled) "Chat dinonaktifkan sementara untuk pengguna."
                else "Chat diaktifkan kembali."
            )
        }
    }

    fun refreshChatNow() {
        viewModelScope.launch {
            val current = uiState.value.currentUser ?: return@launch
            val now = System.currentTimeMillis()
            transientState.update { it.copy(presenceNowMs = now) }
            touchUserPresence(current.id, now)
            syncChatAndPresenceFromServer(current)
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

    private fun startRealtimePollingLoop() {
        viewModelScope.launch {
            var cycle = 0
            while (isActive) {
                delay(15_000L)
                cycle++
                val current = uiState.value.currentUser ?: continue
                val now = System.currentTimeMillis()
                transientState.update { it.copy(presenceNowMs = now) }
                touchUserPresence(current.id, now)
                syncChatAndPresenceFromServer(current)

                // Check Google Sheet every 30s for newly added TO records
                if (cycle % 2 == 0) {
                    pollSheetForNewToAdditions()
                }
            }
        }
    }

    private suspend fun syncChatAndPresenceFromServer(current: UserAccount) {
        val accountScriptUrl = accountDbStore.accountConfigFlow.first().accountAppsScriptUrl
        val customerConfig = store.sheetConfigFlow.first()
        val userUrl = accountScriptUrl.ifBlank {
            if (customerConfig.isWriteEnabled) customerConfig.appsScriptUrl else ""
        }
        val chatUrl = if (customerConfig.isWriteEnabled) customerConfig.appsScriptUrl else accountScriptUrl

        if (userUrl.isNotBlank()) {
            repository.sendUserHeartbeat(userUrl, current.id, current.username, System.currentTimeMillis())
            repository.fetchUsersFromAppsScript(userUrl).onSuccess { remoteUsers ->
                if (remoteUsers.isNotEmpty()) {
                    val localUsers = accountDbStore.accountsFlow.first()
                    accountDbStore.saveAccounts(mergeRemoteAndLocalUsers(localUsers, remoteUsers))
                }
            }
        }

        if (chatUrl.isNotBlank()) {
            repository.fetchChatStateFromAppsScript(chatUrl).onSuccess { snap ->
                val localMsgs = chatStore.messagesFlow.first()
                val merged = (localMsgs + snap.messages)
                    .distinctBy { it.id }
                    .sortedBy { it.timestampMs }
                chatStore.saveMessages(merged)
                if (snap.chatState.updatedAtMs >= chatStore.chatConfigFlow.first().updatedAtMs) {
                    chatStore.saveChatConfig(snap.chatState)
                }
            }
        }
    }

    private suspend fun pollSheetForNewToAdditions() {
        if (transientState.value.isSavingMutation || transientState.value.syncState is SyncUiState.Loading) return
        val config = store.sheetConfigFlow.first()
        if (!config.isConnected || config.mode == ConnectionMode.LOCAL_ADMIN_SHEET) return
        val previous = store.cachedCustomersFlow.first()
        repository.syncFromSheet(config).onSuccess { syncResult ->
            val added = findNewlyAddedCustomers(previous, syncResult.customers)
            if (added.isNotEmpty() && previous.isNotEmpty()) {
                store.saveSyncSnapshot(
                    config.copy(
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = syncResult.diagnostics
                    ),
                    syncResult.customers
                )
                recordAndNotifyNewTo(added, "Google Sheet")
                showSnackbar("Notifikasi TO Baru: ${added.size} data TO ditambahkan Admin di GSheet.")
            } else if (syncResult.customers.size != previous.size) {
                store.saveSyncSnapshot(
                    config.copy(
                        lastSyncEpochMs = System.currentTimeMillis(),
                        diagnostics = syncResult.diagnostics
                    ),
                    syncResult.customers
                )
            }
        }
    }

    private suspend fun touchUserPresence(userId: String, timestampMs: Long) {
        val users = accountDbStore.accountsFlow.first()
        val updated = users.map {
            if (it.id == userId) it.copy(lastSeenEpochMs = timestampMs) else it
        }
        accountDbStore.saveAccounts(updated)
    }

    private suspend fun resolveActiveAppsScriptUrl(): String {
        val customerConfig = store.sheetConfigFlow.first()
        if (customerConfig.isWriteEnabled) return customerConfig.appsScriptUrl
        return accountDbStore.accountConfigFlow.first().accountAppsScriptUrl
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
        private val USERNAME_REGEX = Regex("""^[a-zA-Z0-9._@-]{3,40}$""")
    }
}
