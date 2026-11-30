package com.example.data.local

import android.content.Context
import com.example.model.ChatCommunityState
import com.example.model.ChatMessage
import com.example.model.ToNotificationEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ChatCommunityStore(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val messagesFile = File(appContext.filesDir, CHAT_MESSAGES_FILE)
    private val configFile = File(appContext.filesDir, CHAT_CONFIG_FILE)
    private val notificationsFile = File(appContext.filesDir, TO_NOTIFICATIONS_FILE)

    private val _messagesFlow = MutableStateFlow(readMessagesSync())
    val messagesFlow: StateFlow<List<ChatMessage>> = _messagesFlow.asStateFlow()

    private val _chatConfigFlow = MutableStateFlow(readConfigSync())
    val chatConfigFlow: StateFlow<ChatCommunityState> = _chatConfigFlow.asStateFlow()

    private val _notificationsFlow = MutableStateFlow(readNotificationsSync())
    val notificationsFlow: StateFlow<List<ToNotificationEvent>> = _notificationsFlow.asStateFlow()

    private fun readMessagesSync(): List<ChatMessage> {
        if (!messagesFile.exists()) return emptyList()
        return runCatching {
            val raw = messagesFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<ChatMessage>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun readConfigSync(): ChatCommunityState {
        if (!configFile.exists()) return ChatCommunityState()
        return runCatching {
            val raw = configFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) ChatCommunityState() else json.decodeFromString<ChatCommunityState>(raw)
        }.getOrDefault(ChatCommunityState())
    }

    private fun readNotificationsSync(): List<ToNotificationEvent> {
        if (!notificationsFile.exists()) return emptyList()
        return runCatching {
            val raw = notificationsFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<ToNotificationEvent>>(raw)
        }.getOrDefault(emptyList())
    }

    suspend fun saveMessages(messages: List<ChatMessage>) {
        val trimmed = messages.sortedBy { it.timestampMs }.takeLast(MAX_STORED_MESSAGES)
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeTextAtomic(messagesFile, json.encodeToString(trimmed))
            }
            _messagesFlow.value = trimmed
        }
    }

    suspend fun saveChatConfig(config: ChatCommunityState) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeTextAtomic(configFile, json.encodeToString(config))
            }
            _chatConfigFlow.value = config
        }
    }

    suspend fun appendNotification(event: ToNotificationEvent) {
        mutex.withLock {
            val updated = (listOf(event) + _notificationsFlow.value).take(MAX_STORED_NOTIFICATIONS)
            withContext(Dispatchers.IO) {
                writeTextAtomic(notificationsFile, json.encodeToString(updated))
            }
            _notificationsFlow.value = updated
        }
    }

    suspend fun markAllNotificationsRead() {
        mutex.withLock {
            val updated = _notificationsFlow.value.map { if (it.isRead) it else it.copy(isRead = true) }
            withContext(Dispatchers.IO) {
                writeTextAtomic(notificationsFile, json.encodeToString(updated))
            }
            _notificationsFlow.value = updated
        }
    }

    suspend fun clearNotifications() {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeTextAtomic(notificationsFile, "[]")
            }
            _notificationsFlow.value = emptyList()
        }
    }

    private fun writeTextAtomic(target: File, content: String) {
        val parent = target.parentFile ?: appContext.filesDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val CHAT_MESSAGES_FILE = "ceko_chat_messages.json"
        const val CHAT_CONFIG_FILE = "ceko_chat_config.json"
        const val TO_NOTIFICATIONS_FILE = "ceko_to_notifications.json"
        private const val MAX_STORED_MESSAGES = 300
        private const val MAX_STORED_NOTIFICATIONS = 50
    }
}
