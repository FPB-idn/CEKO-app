package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.sql.SqlUserRecord
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.UserAccount
import com.example.model.UserRole
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Locale

sealed interface WorkspaceBootstrapResult {
    data class Ready(
        val workspaceId: String,
        val isGlobalAdmin: Boolean,
        val isWorkspaceOwner: Boolean,
        val role: UserRole
    ) : WorkspaceBootstrapResult

    data class PendingAccess(
        val uid: String,
        val email: String,
        val fullName: String
    ) : WorkspaceBootstrapResult
}

class FirestoreDatabaseRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        createOnlineOnlyFirestore(context)
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
    }

    private fun isCurrentBootstrappedAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified &&
            user.email?.trim()?.lowercase(Locale.US) == BOOTSTRAPPED_ADMIN_EMAIL
    }

    suspend fun ensureUserSession(): Result<WorkspaceBootstrapResult> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Belum masuk dengan akun Google."))
        val uid = user.uid
        val emailLower = user.email?.trim()?.lowercase(Locale.US).orEmpty().ifBlank { "$uid@google.user" }
        val displayName = user.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: emailLower.substringBefore("@").ifBlank { "Pengguna TOPCER" }
        val photoUrl = user.photoUrl?.toString().orEmpty().take(1000)
        val handle = sanitizeHandle(emailLower.substringBefore("@"), uid)
        val bootstrappedAdmin = isCurrentBootstrappedAdmin()

        return try {
            val userRef = db.collection("users").document(uid)
            val userSnap = runCatching { userRef.get().await() }.getOrNull()
            val desiredInitialRole = if (bootstrappedAdmin) UserRole.ADMIN.name else UserRole.VIEWER.name

            if (userSnap == null || !userSnap.exists()) {
                val createUserMap = mapOf(
                    "userId" to uid,
                    "email" to emailLower.take(120),
                    "fullName" to displayName.take(100),
                    "photoUrl" to photoUrl,
                    "role" to desiredInitialRole,
                    "activeWorkspaceId" to if (bootstrappedAdmin) DEFAULT_TEAM_WORKSPACE_ID else "",
                    "active" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.set(createUserMap).await()
            } else {
                val updateMap = mutableMapOf<String, Any>(
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (bootstrappedAdmin && userSnap.getString("role") != UserRole.ADMIN.name) {
                    updateMap["role"] = UserRole.ADMIN.name
                }
                userRef.update(updateMap).await()
            }

            if (bootstrappedAdmin) {
                val adminRef = db.collection("admins").document(uid)
                val adminSnap = runCatching { adminRef.get().await() }.getOrNull()
                if (adminSnap == null || !adminSnap.exists()) {
                    adminRef.set(
                        mapOf(
                            "userId" to uid,
                            "email" to emailLower.take(120),
                            "grantedBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }

                val wsRef = db.collection("workspaces").document(DEFAULT_TEAM_WORKSPACE_ID)
                val wsSnap = runCatching { wsRef.get().await() }.getOrNull()
                if (wsSnap == null || !wsSnap.exists()) {
                    wsRef.set(
                        mapOf(
                            "ownerId" to uid,
                            "title" to "ULP CICURUG P2TL",
                            "memberUids" to listOf(uid),
                            "invitedEmails" to emptyList<String>(),
                            "sheetUrl" to "",
                            "appsScriptUrl" to "",
                            "connectionMode" to ConnectionMode.LOCAL_ADMIN_SHEET.name,
                            "chatDisabled" to false,
                            "disabledBy" to "",
                            "disabledNotice" to "",
                            "lastCustomerAddedSummary" to "",
                            "lastCustomerAddedAtMs" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    val ws = wsSnap.toObject(FirestoreWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (ws != null && !ws.memberUids.contains(uid)) {
                        wsRef.update(
                            mapOf(
                                "memberUids" to FieldValue.arrayUnion(uid),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }

                ensureWorkspaceMemberDoc(
                    workspaceId = DEFAULT_TEAM_WORKSPACE_ID,
                    uid = uid,
                    fullName = displayName,
                    handle = handle,
                    photoUrl = photoUrl,
                    role = UserRole.ADMIN,
                    fallbackMemberUids = listOf(uid)
                )

                return Result.success(
                    WorkspaceBootstrapResult.Ready(
                        workspaceId = DEFAULT_TEAM_WORKSPACE_ID,
                        isGlobalAdmin = true,
                        isWorkspaceOwner = true,
                        role = UserRole.ADMIN
                    )
                )
            }

            // Non-bootstrapped user: check global admin registry first
            val isGlobalAdmin = runCatching {
                db.collection("admins").document(uid).get().await().exists()
            }.getOrDefault(false)

            // Check any pending workspace invites matching verified Google email
            if (user.isEmailVerified && emailLower.isNotBlank()) {
                val inviteSnaps = runCatching {
                    db.collection("workspace_invites")
                        .whereEqualTo("email", emailLower)
                        .get()
                        .await()
                }.getOrNull()
                val activeInvite = inviteSnaps?.documents
                    ?.mapNotNull { it.toObject(FirestoreWorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                    ?.firstOrNull { it.active && it.workspaceId.isNotBlank() }

                if (activeInvite != null) {
                    val wsId = activeInvite.workspaceId
                    val wsRef = db.collection("workspaces").document(wsId)
                    runCatching {
                        wsRef.update(
                            mapOf(
                                "memberUids" to FieldValue.arrayUnion(uid),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    val wsSnap = runCatching { wsRef.get().await() }.getOrNull()
                    val wsObj = wsSnap?.toObject(FirestoreWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (wsObj != null && wsObj.memberUids.contains(uid)) {
                        ensureWorkspaceMemberDoc(
                            workspaceId = wsId,
                            uid = uid,
                            fullName = activeInvite.fullName.ifBlank { displayName },
                            handle = handle,
                            photoUrl = photoUrl,
                            role = UserRole.VIEWER,
                            fallbackMemberUids = wsObj.memberUids
                        )
                        runCatching {
                            userRef.update(
                                mapOf(
                                    "activeWorkspaceId" to wsId,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                }
            }

            // Locate workspace where uid is already a member
            val myWorkspaces = db.collection("workspaces")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .documents
                .mapNotNull { it.toObject(FirestoreWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

            val selectedWorkspace = myWorkspaces.firstOrNull { it.id == DEFAULT_TEAM_WORKSPACE_ID }
                ?: myWorkspaces.firstOrNull()

            if (selectedWorkspace != null) {
                val wsId = selectedWorkspace.id
                val existingMember = runCatching {
                    db.collection("workspaces").document(wsId).collection("members").document(uid)
                        .get().await()
                        .toObject(FirestoreWorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()

                if (existingMember == null) {
                    ensureWorkspaceMemberDoc(
                        workspaceId = wsId,
                        uid = uid,
                        fullName = displayName,
                        handle = handle,
                        photoUrl = photoUrl,
                        role = if (isGlobalAdmin || selectedWorkspace.ownerId == uid) UserRole.ADMIN else UserRole.VIEWER,
                        fallbackMemberUids = selectedWorkspace.memberUids
                    )
                } else {
                    touchPresence(wsId)
                }

                val effectiveRole = when {
                    isGlobalAdmin -> UserRole.ADMIN
                    selectedWorkspace.ownerId == uid -> UserRole.ADMIN
                    existingMember?.resolvedRole() == UserRole.ADMIN && existingMember.active -> UserRole.ADMIN
                    else -> UserRole.VIEWER
                }

                return Result.success(
                    WorkspaceBootstrapResult.Ready(
                        workspaceId = wsId,
                        isGlobalAdmin = isGlobalAdmin,
                        isWorkspaceOwner = selectedWorkspace.ownerId == uid,
                        role = effectiveRole
                    )
                )
            }

            Result.success(
                WorkspaceBootstrapResult.PendingAccess(
                    uid = uid,
                    email = emailLower,
                    fullName = displayName
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun createPersonalWorkspace(): Result<WorkspaceBootstrapResult.Ready> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Pengguna belum masuk dengan Google."))
        val uid = user.uid
        val wsId = "ws_${toSafeDocId(uid)}"
        val emailLower = user.email?.trim()?.lowercase(Locale.US).orEmpty()
        val displayName = user.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: emailLower.substringBefore("@").ifBlank { "Pengguna TOPCER" }
        val photoUrl = user.photoUrl?.toString().orEmpty().take(1000)
        val handle = sanitizeHandle(emailLower.substringBefore("@"), uid)

        return try {
            val wsRef = db.collection("workspaces").document(wsId)
            val existing = runCatching { wsRef.get().await() }.getOrNull()
            if (existing == null || !existing.exists()) {
                wsRef.set(
                    mapOf(
                        "ownerId" to uid,
                        "title" to "TOPCER v2.0 - Workspace Saya",
                        "memberUids" to listOf(uid),
                        "invitedEmails" to emptyList<String>(),
                        "sheetUrl" to "",
                        "appsScriptUrl" to "",
                        "connectionMode" to ConnectionMode.LOCAL_ADMIN_SHEET.name,
                        "chatDisabled" to false,
                        "disabledBy" to "",
                        "disabledNotice" to "",
                        "lastCustomerAddedSummary" to "",
                        "lastCustomerAddedAtMs" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            ensureWorkspaceMemberDoc(
                workspaceId = wsId,
                uid = uid,
                fullName = displayName,
                handle = handle,
                photoUrl = photoUrl,
                role = UserRole.ADMIN,
                fallbackMemberUids = listOf(uid)
            )
            db.collection("users").document(uid).update(
                mapOf(
                    "activeWorkspaceId" to wsId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                WorkspaceBootstrapResult.Ready(
                    workspaceId = wsId,
                    isGlobalAdmin = isCurrentBootstrappedAdmin(),
                    isWorkspaceOwner = true,
                    role = UserRole.ADMIN
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "workspaces/$wsId")
            Result.failure(e)
        }
    }

    private suspend fun ensureWorkspaceMemberDoc(
        workspaceId: String,
        uid: String,
        fullName: String,
        handle: String,
        photoUrl: String,
        role: UserRole,
        fallbackMemberUids: List<String>
    ) {
        val memberRef = db.collection("workspaces").document(workspaceId).collection("members").document(uid)
        val snap = runCatching { memberRef.get().await() }.getOrNull()
        val memberUids = (fallbackMemberUids + uid).distinct().take(50)
        if (snap == null || !snap.exists()) {
            memberRef.set(
                mapOf(
                    "userId" to uid,
                    "workspaceId" to workspaceId,
                    "memberUids" to memberUids,
                    "fullName" to fullName.trim().ifBlank { "Pengguna" }.take(100),
                    "handle" to handle.trim().ifBlank { "user" }.take(60),
                    "role" to role.name,
                    "photoUrl" to photoUrl.take(1000),
                    "active" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            memberRef.update(
                mapOf(
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    fun observeWorkspace(workspaceId: String): Flow<FirestoreWorkspace?> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId"
        emitAll(
            db.collection("workspaces").document(workspaceId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(FirestoreWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMembers(workspaceId: String): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/members"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("members")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreWorkspaceMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toUserAccount() }
                        .sortedBy { it.fullName.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCustomers(workspaceId: String, liveLimit: Long = 2_500L): Flow<List<Customer>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/customers"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("customers")
                .whereArrayContains("memberUids", uid)
                .limit(liveLimit)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreCustomer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toCustomer() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchAllCustomersPaged(
        workspaceId: String,
        pageSize: Long = 1_500L,
        maxTotal: Int = 100_000,
        onPageLoaded: suspend (loadedSoFar: Int, batch: List<Customer>) -> Unit = { _, _ -> }
    ): Result<List<Customer>> {
        val path = "workspaces/$workspaceId/customers"
        return try {
            val uid = requireUserId()
            val col = db.collection("workspaces").document(workspaceId).collection("customers")
            val all = ArrayList<Customer>()
            var lastSnapshot: DocumentSnapshot? = null

            while (all.size < maxTotal) {
                var query = col.whereArrayContains("memberUids", uid).limit(pageSize)
                if (lastSnapshot != null) {
                    query = query.startAfter(lastSnapshot)
                }
                val snap = query.get().await()
                val docs = snap.documents
                if (docs.isEmpty()) break

                val pageCustomers = docs.mapNotNull { d ->
                    d.toObject(
                        FirestoreCustomer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.toCustomer()
                }
                all.addAll(pageCustomers)
                onPageLoaded(all.size, pageCustomers)

                if (docs.size < pageSize) break
                lastSnapshot = docs.last()
            }
            Result.success(all)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeChatMessages(workspaceId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/chat_messages"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("chat_messages")
                .whereArrayContains("memberUids", uid)
                .limit(1_000L)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toChatMessage() }
                        .sortedBy { it.timestampMs }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMyInvites(): Flow<List<FirestoreWorkspaceInvite>> = flow {
        val uid = requireUserId()
        val path = "workspace_invites"
        emitAll(
            db.collection("workspace_invites")
                .whereEqualTo("invitedByUid", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreWorkspaceInvite::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.fullName.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertCustomer(
        workspaceId: String,
        ownerId: String,
        memberUids: List<String>,
        customer: Customer,
        isEdit: Boolean
    ): Result<String> {
        val docId = toSafeCustomerDocId(customer)
        val docPath = "workspaces/$workspaceId/customers/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("workspaces").document(workspaceId).collection("customers").document(docId)
            val resolvedMembers = (memberUids + ownerId + uid).distinct().take(50)
            if (isEdit) {
                val snap = runCatching { docRef.get().await() }.getOrNull()
                if (snap != null && snap.exists()) {
                    docRef.update(FirestoreCustomer.toUpdateMap(resolvedMembers, customer)).await()
                } else {
                    docRef.set(FirestoreCustomer.toCreateMap(workspaceId, uid, resolvedMembers, customer)).await()
                }
            } else {
                docRef.set(FirestoreCustomer.toCreateMap(workspaceId, uid, resolvedMembers, customer)).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isEdit) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun batchUpsertCustomers(
        workspaceId: String,
        ownerId: String,
        memberUids: List<String>,
        customers: List<Customer>,
        knownExistingIds: Set<String> = emptySet(),
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> {
        val path = "workspaces/$workspaceId/customers"
        return try {
            val uid = requireUserId()
            val resolvedMembers = (memberUids + ownerId + uid).distinct().take(50)
            val col = db.collection("workspaces").document(workspaceId).collection("customers")
            val existingIds = HashSet<String>(knownExistingIds)

            if (existingIds.isEmpty()) {
                var lastSnap: DocumentSnapshot? = null
                while (true) {
                    var q = col.whereArrayContains("memberUids", uid).limit(2_000L)
                    if (lastSnap != null) q = q.startAfter(lastSnap)
                    val snap = runCatching { q.get().await() }.getOrNull() ?: break
                    val docs = snap.documents
                    if (docs.isEmpty()) break
                    docs.forEach { existingIds.add(it.id) }
                    if (docs.size < 2_000) break
                    lastSnap = docs.last()
                }
            }

            var processed = 0
            val total = customers.size
            val chunks = customers.chunked(350)
            for (chunk in chunks) {
                val batch = db.batch()
                chunk.forEach { customer ->
                    val docId = toSafeCustomerDocId(customer)
                    val docRef = col.document(docId)
                    if (existingIds.contains(docId)) {
                        batch.update(docRef, FirestoreCustomer.toUpdateMap(resolvedMembers, customer))
                    } else {
                        existingIds.add(docId)
                        batch.set(docRef, FirestoreCustomer.toCreateMap(workspaceId, uid, resolvedMembers, customer))
                    }
                }
                batch.commit().await()
                processed += chunk.size
                onProgress(processed, total)
            }
            Result.success(customers.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomer(workspaceId: String, customerId: String): Result<Unit> {
        val docId = if (SAFE_ID_REGEX.matches(customerId)) customerId else toSafeDocId(customerId)
        val docPath = "workspaces/$workspaceId/customers/$docId"
        return try {
            requireUserId()
            db.collection("workspaces").document(workspaceId)
                .collection("customers").document(docId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspaceLinks(
        workspaceId: String,
        sheetUrl: String,
        appsScriptUrl: String,
        connectionMode: ConnectionMode
    ): Result<Unit> {
        val docPath = "workspaces/$workspaceId"
        return try {
            requireUserId()
            val modeName = when (connectionMode) {
                ConnectionMode.NONE -> ConnectionMode.LOCAL_ADMIN_SHEET.name
                else -> connectionMode.name
            }
            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "sheetUrl" to sheetUrl.trim().take(1000),
                    "appsScriptUrl" to appsScriptUrl.trim().take(1000),
                    "connectionMode" to modeName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordNewToAdditionSummary(workspaceId: String, summary: String): Result<Unit> {
        val docPath = "workspaces/$workspaceId"
        return try {
            requireUserId()
            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "lastCustomerAddedSummary" to summary.trim().take(200),
                    "lastCustomerAddedAtMs" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendChatMessage(
        workspaceId: String,
        memberUids: List<String>,
        message: ChatMessage
    ): Result<Unit> {
        val safeMsgId = toSafeDocId(message.id)
        val docPath = "workspaces/$workspaceId/chat_messages/$safeMsgId"
        return try {
            val uid = requireUserId()
            val resolvedMembers = (memberUids + uid).distinct().take(50)
            val payload = mapOf(
                "workspaceId" to workspaceId,
                "senderId" to uid,
                "memberUids" to resolvedMembers,
                "senderName" to message.senderName.trim().ifBlank { "Pengguna" }.take(100),
                "senderHandle" to message.senderUsername.trim().ifBlank { "user" }.take(60),
                "senderRole" to message.senderRole.name,
                "senderPhotoUrl" to message.senderPhotoUri.trim().take(1000),
                "message" to message.message.trim().take(2000),
                "question" to message.isQuestion,
                "referencedIdPel" to message.referencedIdPel.trim().take(60),
                "referencedCustomerName" to message.referencedCustomerName.trim().take(160),
                "clientTimestampMs" to message.timestampMs,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("workspaces").document(workspaceId)
                .collection("chat_messages").document(safeMsgId)
                .set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setChatDisabled(
        workspaceId: String,
        disabled: Boolean,
        disabledBy: String,
        disabledNotice: String
    ): Result<Unit> {
        val docPath = "workspaces/$workspaceId"
        return try {
            requireUserId()
            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "chatDisabled" to disabled,
                    "disabledBy" to disabledBy.trim().take(100),
                    "disabledNotice" to disabledNotice.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllChatMessages(workspaceId: String): Result<Int> {
        val colPath = "workspaces/$workspaceId/chat_messages"
        return try {
            val uid = requireUserId()
            val col = db.collection("workspaces").document(workspaceId).collection("chat_messages")
            var deletedCount = 0
            while (true) {
                val docs = col.whereArrayContains("memberUids", uid).limit(350L).get().await().documents
                if (docs.isEmpty()) break
                val batch = db.batch()
                docs.forEach { batch.delete(it.reference) }
                batch.commit().await()
                deletedCount += docs.size
                if (docs.size < 350) break
            }
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    suspend fun touchPresence(workspaceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val docPath = "workspaces/$workspaceId/members/$uid"
        return try {
            runCatching {
                db.collection("users").document(uid).update(
                    mapOf(
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            db.collection("workspaces").document(workspaceId)
                .collection("members").document(uid)
                .update(
                    mapOf(
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateOwnProfilePhoto(workspaceId: String, photoUrl: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Belum login."))
        val safeUrl = photoUrl.trim().take(1000)
        val docPath = "workspaces/$workspaceId/members/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "photoUrl" to safeUrl,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("workspaces").document(workspaceId)
                .collection("members").document(uid)
                .update(
                    mapOf(
                        "photoUrl" to safeUrl,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun inviteMemberByEmail(
        workspaceId: String,
        email: String,
        fullName: String,
        role: UserRole
    ): Result<Unit> {
        val cleanEmail = email.trim().lowercase(Locale.US)
        val inviteId = inviteDocId(workspaceId, cleanEmail)
        val docPath = "workspace_invites/$inviteId"
        return try {
            val uid = requireUserId()
            val existingInvite = runCatching {
                db.collection("workspace_invites").document(inviteId).get().await()
            }.getOrNull()

            if (existingInvite != null && existingInvite.exists()) {
                db.collection("workspace_invites").document(inviteId).update(
                    mapOf(
                        "email" to cleanEmail.take(120),
                        "fullName" to fullName.trim().ifBlank { cleanEmail.substringBefore("@") }.take(100),
                        "workspaceId" to workspaceId,
                        "role" to role.name,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                db.collection("workspace_invites").document(inviteId).set(
                    mapOf(
                        "email" to cleanEmail.take(120),
                        "fullName" to fullName.trim().ifBlank { cleanEmail.substringBefore("@") }.take(100),
                        "workspaceId" to workspaceId,
                        "role" to role.name,
                        "invitedByUid" to uid,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "invitedEmails" to FieldValue.arrayUnion(cleanEmail.take(120)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun revokeInvite(workspaceId: String, invite: FirestoreWorkspaceInvite): Result<Unit> {
        val docPath = "workspace_invites/${invite.id}"
        return try {
            requireUserId()
            db.collection("workspace_invites").document(invite.id).delete().await()
            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "invitedEmails" to FieldValue.arrayRemove(invite.email.lowercase(Locale.US)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMemberByAdmin(
        workspaceId: String,
        targetUid: String,
        fullName: String,
        role: UserRole,
        active: Boolean,
        photoUrl: String? = null
    ): Result<Unit> {
        val docPath = "workspaces/$workspaceId/members/$targetUid"
        return try {
            val adminUid = requireUserId()
            val memberUpdates = mutableMapOf<String, Any>(
                "fullName" to fullName.trim().ifBlank { "Pengguna" }.take(100),
                "role" to role.name,
                "active" to active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (photoUrl != null) {
                memberUpdates["photoUrl"] = photoUrl.trim().take(1000)
            }
            db.collection("workspaces").document(workspaceId)
                .collection("members").document(targetUid)
                .update(memberUpdates).await()

            // Also sync global /admins/{targetUid} if promoting/demoting
            val adminDocRef = db.collection("admins").document(targetUid)
            if (role == UserRole.ADMIN && active) {
                val userSnap = runCatching { db.collection("users").document(targetUid).get().await() }.getOrNull()
                val email = userSnap?.getString("email").orEmpty().ifBlank { "$targetUid@google.user" }
                val adminSnap = runCatching { adminDocRef.get().await() }.getOrNull()
                if (adminSnap == null || !adminSnap.exists()) {
                    adminDocRef.set(
                        mapOf(
                            "userId" to targetUid,
                            "email" to email.take(120),
                            "grantedBy" to adminUid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else if (targetUid != adminUid) {
                runCatching { adminDocRef.delete().await() }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeMemberByAdmin(
        workspaceId: String,
        targetUid: String
    ): Result<Unit> {
        val docPath = "workspaces/$workspaceId/members/$targetUid"
        return try {
            val adminUid = requireUserId()
            require(targetUid != adminUid) { "Admin tidak dapat menghapus akun sendiri." }

            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "memberUids" to FieldValue.arrayRemove(targetUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("workspaces").document(workspaceId)
                .collection("members").document(targetUid)
                .delete().await()

            runCatching { db.collection("admins").document(targetUid).delete().await() }

            // Propagate updated memberUids to customers, members, and chat_messages
            val wsSnap = db.collection("workspaces").document(workspaceId).get().await()
            val updatedMembers = wsSnap.toObject(FirestoreWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.memberUids.orEmpty().distinct().take(50)
            if (updatedMembers.isNotEmpty()) {
                syncMemberUidsAcrossSubcollections(workspaceId, adminUid, updatedMembers)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncMemberUidsAcrossSubcollections(
        workspaceId: String,
        callerUid: String,
        memberUids: List<String>
    ) {
        val bounded = memberUids.distinct().take(50)
        val wsRef = db.collection("workspaces").document(workspaceId)
        val subcollections = listOf("members", "customers", "chat_messages")
        for (sub in subcollections) {
            val docs = runCatching {
                wsRef.collection(sub).whereArrayContains("memberUids", callerUid).get().await().documents
            }.getOrDefault(emptyList())
            docs.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { d ->
                    batch.update(
                        d.reference,
                        mapOf(
                            "memberUids" to bounded,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
        }
    }

    suspend fun fetchRegisteredSqlUsers(
        workspaceId: String,
        members: List<UserAccount>
    ): List<SqlUserRecord> {
        val currentUser = auth.currentUser
        return members.map { member ->
            val userSnap = runCatching {
                db.collection("users").document(member.id).get().await()
                    .toObject(FirestoreUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull()
            val adminSnap = if (member.role == UserRole.ADMIN) {
                runCatching {
                    db.collection("admins").document(member.id).get().await()
                        .toObject(FirestoreAdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()
            } else null

            val resolvedEmail = userSnap?.email?.takeIf { it.isNotBlank() }
                ?: adminSnap?.email?.takeIf { it.isNotBlank() }
                ?: if (currentUser?.uid == member.id) currentUser.email.orEmpty() else "${member.username}@ceko.online"

            SqlUserRecord(
                uid = member.id,
                email = resolvedEmail.lowercase(Locale.US),
                fullName = member.fullName,
                username = member.username,
                role = member.role,
                isActive = member.isActive,
                photoUrl = member.profilePhotoUri,
                workspaceId = workspaceId,
                lastSeenMs = member.lastSeenEpochMs,
                createdAtMs = member.createdAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                updatedAtMs = System.currentTimeMillis(),
                grantedBy = adminSnap?.grantedBy.orEmpty()
            )
        }
    }

    companion object {
        private fun createOnlineOnlyFirestore(context: Context): FirebaseFirestore {
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            runCatching {
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
                db.firestoreSettings = settings
            }
            return db
        }

        const val BOOTSTRAPPED_ADMIN_EMAIL = "feby.bhakti@gmail.com"
        const val DEFAULT_TEAM_WORKSPACE_ID = "ulp_cicurug"
        private val SAFE_ID_REGEX = Regex("""^[a-zA-Z0-9_-]{1,128}$""")

        fun toSafeCustomerDocId(customer: Customer): String {
            val trimmedId = customer.id.trim()
            if (trimmedId.startsWith("cust_") && SAFE_ID_REGEX.matches(trimmedId)) {
                return trimmedId
            }
            val raw = customer.idPelanggan.trim().ifBlank { trimmedId }.ifBlank { customer.name.trim() }
            return "cust_${toSafeDocId(raw)}".take(128)
        }

        fun toSafeDocId(raw: String): String {
            val trimmed = raw.trim()
            if (SAFE_ID_REGEX.matches(trimmed) && (trimmed.startsWith("msg-") || trimmed.startsWith("cust_") || trimmed.startsWith("inv_"))) {
                return trimmed
            }
            val cleaned = trimmed.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(80)
            val hash = sha256Short(trimmed.ifBlank { System.nanoTime().toString() })
            return if (cleaned.isBlank()) "doc_$hash" else "${cleaned}_$hash".take(120)
        }

        fun inviteDocId(workspaceId: String, email: String): String {
            val hash = sha256Short("${workspaceId}_${email.trim().lowercase(Locale.US)}")
            return "inv_${toSafeDocId(workspaceId).take(24)}_$hash".take(120)
        }

        private fun sanitizeHandle(raw: String, fallbackUid: String): String {
            val clean = raw.trim().lowercase(Locale.US).replace(Regex("""[^a-z0-9._-]"""), "_")
            return clean.ifBlank { "user_${fallbackUid.take(6)}" }.take(60)
        }

        private fun sha256Short(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return bytes.take(6).joinToString("") { "%02x".format(it) }
        }
    }
}
