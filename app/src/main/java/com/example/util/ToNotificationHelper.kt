package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.Customer

object ToNotificationHelper {

    private const val CHANNEL_ID = "ceko_to_updates"
    private const val CHANNEL_NAME = "Pembaruan Data TO P2TL"
    private const val CHANNEL_DESC = "Notifikasi data TO baru dan laporan pemeriksaan TO dari lapangan"

    private const val CHAT_CHANNEL_ID = "ceko_chat_messages"
    private const val CHAT_CHANNEL_NAME = "Chat Tim P2TL"
    private const val CHAT_CHANNEL_DESC = "Notifikasi pesan baru, balasan, dan mention @nama di Chat Tim"

    private const val UPDATE_CHANNEL_ID = "ceko_app_updates"
    private const val UPDATE_CHANNEL_NAME = "Pembaruan Aplikasi TOPCER"
    private const val UPDATE_CHANNEL_DESC = "Notifikasi pembaruan versi APK GitHub beserta changelog Bahasa Indonesia"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = CHANNEL_DESC
                    }
                )
            }
            if (manager.getNotificationChannel(CHAT_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHAT_CHANNEL_ID,
                        CHAT_CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = CHAT_CHANNEL_DESC
                    }
                )
            }
            if (manager.getNotificationChannel(UPDATE_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        UPDATE_CHANNEL_ID,
                        UPDATE_CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = UPDATE_CHANNEL_DESC
                    }
                )
            }
        }
    }

    fun showNewToAddedNotification(
        context: Context,
        addedCustomers: List<Customer>,
        sourceLabel: String = "Database Online"
    ) {
        if (addedCustomers.isEmpty()) return
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val previewNames = addedCustomers.take(3).joinToString(", ") { c ->
            val idPel = c.idPelanggan.ifBlank { c.id }
            if (idPel.isNotBlank()) "${c.name} ($idPel)" else c.name
        }
        val extraSuffix = if (addedCustomers.size > 3) " +${addedCustomers.size - 3} lainnya" else ""
        val title = if (addedCustomers.size == 1) {
            "Data TO Baru Ditambahkan"
        } else {
            "${addedCustomers.size} Data TO Baru Ditambahkan"
        }
        val body = "Admin menambahkan di $sourceLabel: $previewNames$extraSuffix"

        val pendingIntent = buildMainPendingIntent(context, 1001)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        }
    }

    fun showToCompletedNotification(
        context: Context,
        customerName: String,
        idPel: String,
        statusLabel: String,
        reason: String,
        actorName: String
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val idSuffix = if (idPel.isNotBlank()) " ($idPel)" else ""
        val title = "TO Dikerjakan: $statusLabel"
        val body = buildString {
            append("$actorName menandai $customerName$idSuffix sebagai $statusLabel.")
            if (reason.isNotBlank()) append(" Alasan: $reason")
        }

        val pendingIntent = buildMainPendingIntent(context, 1002)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        }
    }

    fun showNewChatNotification(
        context: Context,
        senderName: String,
        messageText: String,
        isMentionOrReply: Boolean
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val title = if (isMentionOrReply) {
            "$senderName membalas / menyebut Anda"
        } else {
            "Pesan baru dari $senderName"
        }
        val body = messageText.take(180)
        val pendingIntent = buildMainPendingIntent(context, 1003, openTab = "chat")

        val notification = NotificationCompat.Builder(context, CHAT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            val notifId = 20000 + ((System.currentTimeMillis() and 0x7FFF).toInt())
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun showAppUpdateNotification(
        context: Context,
        versionLabel: String,
        changelogIndonesian: String
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val title = "Pembaruan TOPCER $versionLabel Tersedia"
        val body = changelogIndonesian.take(360)
        val pendingIntent = buildMainPendingIntent(
            context = context,
            requestCode = 1004,
            openUpdateDialog = true
        )

        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(30001, notification)
        }
    }

    private fun buildMainPendingIntent(
        context: Context,
        requestCode: Int,
        openTab: String = "",
        openUpdateDialog: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openTab.isNotBlank()) {
                putExtra("open_tab", openTab)
            }
            if (openUpdateDialog) {
                putExtra("open_update_dialog", true)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
