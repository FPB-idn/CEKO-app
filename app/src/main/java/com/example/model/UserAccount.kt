package com.example.model

import kotlinx.serialization.Serializable

@Serializable
enum class UserRole(val label: String, val shortLabel: String) {
    ADMIN("Admin (Hak Akses Penuh)", "Admin"),
    VIEWER("User (Lihat Peta & Info)", "Lihat Peta")
}

@Serializable
data class UserAccount(
    val id: String,
    val fullName: String,
    val username: String,
    val passwordHash: String,
    val role: UserRole,
    val isActive: Boolean = true,
    val profilePhotoUri: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastSeenEpochMs: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationUpdatedAtMs: Long = 0L
) {
    val hasValidLocation: Boolean
        get() = latitude != null && longitude != null &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)

    fun isOnline(nowMs: Long = System.currentTimeMillis()): Boolean {
        return isActive && lastSeenEpochMs > 0L && (nowMs - lastSeenEpochMs) <= ONLINE_THRESHOLD_MS
    }

    companion object {
        const val ONLINE_THRESHOLD_MS = 3 * 60 * 1000L
    }
}

@Serializable
data class AuthSession(
    val userId: String,
    val rememberMe: Boolean = true
)
