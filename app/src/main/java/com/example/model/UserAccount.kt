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
    val lastSeenEpochMs: Long = 0L
) {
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
