package com.example.model

import kotlinx.serialization.Serializable

@Serializable
data class ChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String,
    val senderRole: UserRole = UserRole.VIEWER,
    val senderPhotoUri: String = "",
    val message: String,
    val imageUrl: String = "",
    val isQuestion: Boolean = false,
    val referencedIdPel: String = "",
    val referencedCustomerName: String = "",
    val replyToMessageId: String = "",
    val replyToSenderName: String = "",
    val replyToSenderUsername: String = "",
    val replyToText: String = "",
    val mentionedUsernames: List<String> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
    val fileName: String = "",
    val fileMimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val fileDataUrl: String = ""
) {
    val hasFileAttachment: Boolean
        get() = fileName.isNotBlank() && fileDataUrl.isNotBlank()
}

@Serializable
data class ChatCommunityState(
    val isChatDisabled: Boolean = false,
    val disabledBy: String = "",
    val disabledNotice: String = "Chat dinonaktifkan sementara oleh Admin.",
    val updatedAtMs: Long = 0L
)

@Serializable
data class ToNotificationEvent(
    val id: String,
    val title: String,
    val message: String,
    val addedCount: Int = 1,
    val timestampMs: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val eventType: String = "TO_NEW",
    val customerId: String = "",
    val statusLabel: String = "",
    val reason: String = "",
    val actorName: String = ""
)
