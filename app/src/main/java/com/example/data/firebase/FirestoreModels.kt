package com.example.data.firebase

import androidx.annotation.Keep
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ConnectionMode
import com.example.model.Customer
import com.example.model.UserAccount
import com.example.model.UserRole
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val photoUrl: String = "",
    val role: String = UserRole.VIEWER.name,
    val activeWorkspaceId: String = "",
    val active: Boolean = true,
    val lastSeenAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): UserRole =
        enumValues<UserRole>().firstOrNull { it.name == role } ?: UserRole.VIEWER
}

@Keep
@IgnoreExtraProperties
data class FirestoreAdminRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val grantedBy: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreWorkspaceInvite(
    @DocumentId val id: String = "",
    val email: String = "",
    val fullName: String = "",
    val workspaceId: String = "",
    val role: String = UserRole.VIEWER.name,
    val invitedByUid: String = "",
    val active: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): UserRole =
        enumValues<UserRole>().firstOrNull { it.name == role } ?: UserRole.VIEWER
}

@Keep
@IgnoreExtraProperties
data class FirestoreWorkspace(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val title: String = "ULP CICURUG P2TL",
    val memberUids: List<String> = emptyList(),
    val invitedEmails: List<String> = emptyList(),
    val sheetUrl: String = "",
    val appsScriptUrl: String = "",
    val connectionMode: String = ConnectionMode.LOCAL_ADMIN_SHEET.name,
    val chatDisabled: Boolean = false,
    val disabledBy: String = "",
    val disabledNotice: String = "",
    val lastCustomerAddedSummary: String = "",
    val lastCustomerAddedAtMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedConnectionMode(): ConnectionMode =
        enumValues<ConnectionMode>().firstOrNull { it.name == connectionMode }
            ?: ConnectionMode.LOCAL_ADMIN_SHEET

    fun toChatCommunityState(): ChatCommunityState = ChatCommunityState(
        isChatDisabled = chatDisabled,
        disabledBy = disabledBy,
        disabledNotice = disabledNotice.ifBlank { "Chat dinonaktifkan sementara oleh Admin." },
        updatedAtMs = updatedAt?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreWorkspaceMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val memberUids: List<String> = emptyList(),
    val fullName: String = "",
    val handle: String = "",
    val role: String = UserRole.VIEWER.name,
    val photoUrl: String = "",
    val active: Boolean = true,
    val lastSeenAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): UserRole =
        enumValues<UserRole>().firstOrNull { it.name == role } ?: UserRole.VIEWER

    fun toUserAccount(): UserAccount = UserAccount(
        id = userId.ifBlank { id },
        fullName = fullName.ifBlank { handle.ifBlank { "Pengguna" } },
        username = handle.ifBlank { userId.take(8) },
        passwordHash = "",
        role = resolvedRole(),
        isActive = active,
        profilePhotoUri = photoUrl,
        createdAtMs = createdAt?.toDate()?.time ?: 0L,
        lastSeenEpochMs = lastSeenAt?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreCustomer(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val no: String = "",
    val idPelanggan: String = "",
    val name: String = "",
    val address: String = "",
    val tarif: String = "",
    val daya: String = "",
    val gardu: String = "",
    val tiang: String = "",
    val phone: String = "",
    val email: String = "",
    val category: String = "Normal",
    val merekKwh: String = "",
    val nomorKwh: String = "",
    val kategoriDlpd: String = "",
    val subDlpd: String = "",
    val tanggalTerakhirDiperiksa: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val mapsUrl: String = "",
    val housePhotoUrl: String = "",
    val notes: String = "",
    val geocoded: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCustomer(): Customer = Customer(
        id = id,
        no = no,
        idPelanggan = idPelanggan,
        name = name,
        address = address,
        tarif = tarif,
        daya = daya,
        gardu = gardu,
        tiang = tiang,
        phone = phone,
        email = email,
        category = category,
        merekKwh = merekKwh,
        nomorKwh = nomorKwh,
        kategoriDlpd = kategoriDlpd,
        subDlpd = subDlpd,
        tanggalTerakhirDiperiksa = tanggalTerakhirDiperiksa,
        latitude = latitude,
        longitude = longitude,
        mapsUrl = mapsUrl,
        housePhotoUrl = housePhotoUrl,
        notes = notes,
        isGeocoded = geocoded
    )

    companion object {
        fun toCreateMap(
            workspaceId: String,
            ownerId: String,
            memberUids: List<String>,
            customer: Customer
        ): Map<String, Any> {
            val raw = mutableMapOf<String, Any?>(
                "workspaceId" to workspaceId,
                "ownerId" to ownerId,
                "memberUids" to memberUids.distinct().take(50),
                "no" to customer.no.trim().take(40),
                "idPelanggan" to customer.idPelanggan.trim().take(60),
                "name" to customer.name.trim().ifBlank { "Pelanggan TO" }.take(160),
                "address" to customer.address.trim().take(300),
                "tarif" to customer.tarif.trim().take(40),
                "daya" to customer.daya.trim().take(40),
                "gardu" to customer.gardu.trim().take(60),
                "tiang" to customer.tiang.trim().take(60),
                "phone" to customer.phone.trim().take(40),
                "email" to customer.email.trim().take(120),
                "category" to customer.category.trim().take(60),
                "merekKwh" to customer.merekKwh.trim().take(60),
                "nomorKwh" to customer.nomorKwh.trim().take(60),
                "kategoriDlpd" to customer.kategoriDlpd.trim().take(80),
                "subDlpd" to customer.subDlpd.trim().take(100),
                "tanggalTerakhirDiperiksa" to customer.tanggalTerakhirDiperiksa.trim().take(40),
                "latitude" to customer.latitude?.takeIf { it in -90.0..90.0 },
                "longitude" to customer.longitude?.takeIf { it in -180.0..180.0 },
                "mapsUrl" to customer.mapsUrl.trim().take(1000),
                "housePhotoUrl" to customer.housePhotoUrl.trim().take(1000),
                "notes" to customer.notes.trim().take(1000),
                "geocoded" to customer.isGeocoded,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            return raw.filterValues { it != null }.mapValues { it.value!! }
        }

        fun toUpdateMap(
            memberUids: List<String>,
            customer: Customer
        ): Map<String, Any> {
            val raw = mutableMapOf<String, Any?>(
                "memberUids" to memberUids.distinct().take(50),
                "no" to customer.no.trim().take(40),
                "idPelanggan" to customer.idPelanggan.trim().take(60),
                "name" to customer.name.trim().ifBlank { "Pelanggan TO" }.take(160),
                "address" to customer.address.trim().take(300),
                "tarif" to customer.tarif.trim().take(40),
                "daya" to customer.daya.trim().take(40),
                "gardu" to customer.gardu.trim().take(60),
                "tiang" to customer.tiang.trim().take(60),
                "phone" to customer.phone.trim().take(40),
                "email" to customer.email.trim().take(120),
                "category" to customer.category.trim().take(60),
                "merekKwh" to customer.merekKwh.trim().take(60),
                "nomorKwh" to customer.nomorKwh.trim().take(60),
                "kategoriDlpd" to customer.kategoriDlpd.trim().take(80),
                "subDlpd" to customer.subDlpd.trim().take(100),
                "tanggalTerakhirDiperiksa" to customer.tanggalTerakhirDiperiksa.trim().take(40),
                "latitude" to customer.latitude?.takeIf { it in -90.0..90.0 },
                "longitude" to customer.longitude?.takeIf { it in -180.0..180.0 },
                "mapsUrl" to customer.mapsUrl.trim().take(1000),
                "housePhotoUrl" to customer.housePhotoUrl.trim().take(1000),
                "notes" to customer.notes.trim().take(1000),
                "geocoded" to customer.isGeocoded,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            return raw.filterValues { it != null }.mapValues { it.value!! }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class FirestoreChatMessage(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val senderName: String = "",
    val senderHandle: String = "",
    val senderRole: String = UserRole.VIEWER.name,
    val senderPhotoUrl: String = "",
    val message: String = "",
    val question: Boolean = false,
    val referencedIdPel: String = "",
    val referencedCustomerName: String = "",
    val clientTimestampMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toChatMessage(): ChatMessage = ChatMessage(
        id = id,
        senderId = senderId,
        senderName = senderName,
        senderUsername = senderHandle,
        senderRole = enumValues<UserRole>().firstOrNull { it.name == senderRole } ?: UserRole.VIEWER,
        senderPhotoUri = senderPhotoUrl,
        message = message,
        isQuestion = question,
        referencedIdPel = referencedIdPel,
        referencedCustomerName = referencedCustomerName,
        timestampMs = createdAt?.toDate()?.time ?: clientTimestampMs
    )
}
