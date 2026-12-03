package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.ChatMessage
import com.example.model.Customer
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.CustomerUiState
import com.example.ui.components.FullScreenPhotoDialog
import com.example.ui.components.PhotoSourcePickerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.rememberPhotoPickerActions
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.FileAttachmentHelper
import com.example.util.ImageStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val OnlineGreen = Color(0xFF16A34A)
private val OfflineGray = Color(0xFF94A3B8)
private val ActiveMentionRegex = Regex("""(?:^|\s)@([a-zA-Z0-9._-]{0,32})$""")
private val HighlightMentionRegex = Regex("""@[a-zA-Z0-9._-]{3,32}""")

@Composable
fun ChatScreen(
    uiState: CustomerUiState,
    onSendMessage: (text: String, isQuestion: Boolean, referencedCustomer: Customer?, replyTo: ChatMessage?, imageUri: Uri?, fileUri: Uri?) -> Unit,
    onToggleChatDisabled: (Boolean) -> Unit,
    onClearAllChat: () -> Unit,
    onRefreshChat: () -> Unit,
    onOpenCustomerDetail: (Customer) -> Unit,
    onChatVisibilityChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) {
        onChatVisibilityChange(true)
        onDispose { onChatVisibilityChange(false) }
    }

    val context = LocalContext.current
    var messageDraft by remember { mutableStateOf("") }
    var isQuestion by remember { mutableStateOf(false) }
    var attachedCustomer by remember { mutableStateOf<Customer?>(null) }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    var attachedFileUri by remember { mutableStateOf<Uri?>(null) }
    var attachedFileMeta by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showPhotoSourceDialog by remember { mutableStateOf(false) }
    var showOnlineUsersExpanded by remember { mutableStateOf(false) }
    var showClearChatConfirm by remember { mutableStateOf(false) }
    var fullScreenChatImageUrl by remember { mutableStateOf<String?>(null) }

    val photoActions = rememberPhotoPickerActions(cameraPrefix = "chat") { uri ->
        attachedImageUri = uri
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val (name, size) = FileAttachmentHelper.inspectFileMetadata(context, uri)
            if (size > FileAttachmentHelper.MAX_ATTACHMENT_BYTES) {
                Toast.makeText(
                    context,
                    "Ukuran file melebihi batas maksimum 10 MB.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                attachedFileUri = uri
                attachedFileMeta = name to size
            }
        }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(uiState.chatMessages.size) {
        if (uiState.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.chatMessages.lastIndex)
        }
    }

    val sortedUsers = remember(uiState.activeUsers, uiState.onlineUserIds) {
        uiState.activeUsers.sortedWith(
            compareByDescending<UserAccount> { uiState.onlineUserIds.contains(it.id) }
                .thenBy { if (it.role == UserRole.ADMIN) 0 else 1 }
                .thenBy { it.fullName.lowercase() }
        )
    }

    val mentionQuery = remember(messageDraft) {
        ActiveMentionRegex.find(messageDraft)?.groupValues?.getOrNull(1)
    }
    val mentionSuggestions = remember(mentionQuery, sortedUsers, uiState.currentUser?.id) {
        val q = mentionQuery ?: return@remember emptyList()
        val ql = q.trim().lowercase(Locale.US)
        sortedUsers.filter { u ->
            u.id != uiState.currentUser?.id && (
                ql.isEmpty() ||
                    u.username.lowercase(Locale.US).contains(ql) ||
                    u.fullName.lowercase(Locale.US).contains(ql)
                )
        }.take(6)
    }

    val canSend = !uiState.chatConfig.isChatDisabled || uiState.isAdmin

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            // Simple Compact Active Users & Controls Bar
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("chat_presence_card")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showOnlineUsersExpanded = !showOnlineUsersExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = OnlineGreen.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(OnlineGreen)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${uiState.onlineUsersCount} User Aktif",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = OnlineGreen
                                    )
                                }
                            }
                            Text(
                                text = "dari ${uiState.totalActiveUsersCount} terdaftar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (uiState.isAdmin && uiState.chatMessages.isNotEmpty()) {
                                IconButton(
                                    onClick = { showClearChatConfirm = true },
                                    enabled = uiState.isNetworkOnline && !uiState.isSavingMutation,
                                    modifier = Modifier.size(36.dp).testTag("chat_clear_all_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = "Bersihkan chat",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onRefreshChat,
                                modifier = Modifier.size(36.dp).testTag("chat_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = "Muat ulang chat",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Icon(
                                imageVector = if (showOnlineUsersExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Lihat daftar user aktif",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AnimatedVisibility(visible = showOnlineUsersExpanded) {
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sortedUsers.forEach { user ->
                                    val isOnline = uiState.onlineUserIds.contains(user.id)
                                    PresenceUserChip(
                                        user = user,
                                        isOnline = isOnline,
                                        isSelf = user.id == uiState.currentUser?.id,
                                        onClick = {
                                            if (user.id != uiState.currentUser?.id && canSend) {
                                                val prefix = if (messageDraft.isNotBlank() && !messageDraft.endsWith(" ")) " " else ""
                                                messageDraft = "$messageDraft$prefix@${user.username} "
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Admin Chat Lock Toggle (Compact)
            if (uiState.isAdmin) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (uiState.chatConfig.isChatDisabled) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = if (uiState.chatConfig.isChatDisabled) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.chatConfig.isChatDisabled) "Chat Dikunci Admin" else "Kunci Chat Sementara",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Switch(
                            checked = uiState.chatConfig.isChatDisabled,
                            onCheckedChange = onToggleChatDisabled,
                            modifier = Modifier.testTag("admin_disable_chat_switch")
                        )
                    }
                }
            } else if (uiState.chatConfig.isChatDisabled) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("chat_disabled_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = uiState.chatConfig.disabledNotice.ifBlank {
                                "Chat dinonaktifkan sementara oleh Admin."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Message List
            Box(modifier = Modifier.weight(1f)) {
                if (uiState.chatMessages.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Belum ada percakapan",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Kirim pesan, sebut rekan dengan @username, atau geser kanan pesan untuk membalas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val referencedCustomersByKey = remember(uiState.chatMessages, uiState.allCustomers) {
                        val neededKeys = HashSet<String>()
                        for (m in uiState.chatMessages) {
                            val k = m.referencedIdPel.trim().lowercase()
                            if (k.isNotBlank()) neededKeys.add(k)
                        }
                        if (neededKeys.isEmpty()) {
                            emptyMap()
                        } else {
                            val map = HashMap<String, Customer>(neededKeys.size * 2)
                            for (c in uiState.allCustomers) {
                                val idPel = c.idPelanggan.trim().lowercase()
                                val docId = c.id.trim().lowercase()
                                if (idPel in neededKeys) map[idPel] = c
                                if (docId in neededKeys) map[docId] = c
                                if (map.size >= neededKeys.size) break
                            }
                            map
                        }
                    }

                    val messageIndexById = remember(uiState.chatMessages) {
                        uiState.chatMessages.mapIndexed { idx, m -> m.id to idx }.toMap()
                    }
                    val senderPhotoById = remember(uiState.users) {
                        uiState.users.associate { it.id to it.profilePhotoUri }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("chat_messages_list"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = uiState.chatMessages,
                            key = { it.id }
                        ) { msg ->
                            val isMe = msg.senderId == uiState.currentUser?.id ||
                                msg.senderUsername.equals(uiState.currentUser?.username, ignoreCase = true)
                            val linkedCustomer = referencedCustomersByKey[msg.referencedIdPel.trim().lowercase()]
                            val resolvedAvatar = senderPhotoById[msg.senderId]?.takeIf { it.isNotBlank() }
                                ?: msg.senderPhotoUri
                            SwipeableReplyChatBubble(
                                message = msg,
                                senderPhotoUri = resolvedAvatar,
                                isMe = isMe,
                                canReply = canSend,
                                onReply = {
                                    replyingTo = msg
                                },
                                onQuotedMessageClick = { targetId ->
                                    val targetIdx = messageIndexById[targetId]
                                    if (targetIdx != null) {
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(targetIdx)
                                        }
                                    }
                                },
                                onReferenceClick = linkedCustomer?.let { c -> { onOpenCustomerDetail(c) } },
                                onImageClick = { imgUrl -> fullScreenChatImageUrl = imgUrl }
                            )
                        }
                    }
                }
            }

            // @Mention Autocomplete Strip
            AnimatedVisibility(visible = mentionSuggestions.isNotEmpty() && canSend) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        mentionSuggestions.forEach { user ->
                            val isOnline = uiState.onlineUserIds.contains(user.id)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .clickable {
                                        messageDraft = ActiveMentionRegex.replace(messageDraft) { m ->
                                            val leadingSpace = if (m.value.startsWith(" ")) " " else ""
                                            "$leadingSpace@${user.username} "
                                        }
                                    }
                                    .testTag("mention_suggestion_${user.username}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (isOnline) OnlineGreen else OfflineGray)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "@${user.username}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = user.fullName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    // WhatsApp-style Reply Preview Bar
                    AnimatedVisibility(visible = replyingTo != null) {
                        replyingTo?.let { target ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .testTag("chat_reply_preview_bar")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Membalas ${target.senderName} (@${target.senderUsername})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = target.message.ifBlank {
                                                when {
                                                    target.hasFileAttachment -> "📎 ${target.fileName}"
                                                    target.imageUrl.isNotBlank() -> "📷 Foto"
                                                    else -> ""
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { replyingTo = null },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Batalkan balasan",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = attachedImageUri != null) {
                        attachedImageUri?.let { uri ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .testTag("chat_image_preview_bar")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Pratinjau foto chat",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Foto siap dikirim",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Tambahkan keterangan atau langsung tekan Kirim",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { attachedImageUri = null },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Hapus foto terlampir",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = attachedFileUri != null) {
                        attachedFileMeta?.let { (fileName, fileSize) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .testTag("chat_file_preview_bar")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Description,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = fileName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sizeText = if (fileSize > 0L) {
                                            "${FileAttachmentHelper.formatFileSize(fileSize)} • Maks. 10 MB"
                                        } else {
                                            "Siap dikirim • Maks. 10 MB"
                                        }
                                        Text(
                                            text = sizeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            attachedFileUri = null
                                            attachedFileMeta = null
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Hapus file terlampir",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = isQuestion,
                            enabled = canSend,
                            onClick = { isQuestion = !isQuestion },
                            label = { Text("Tanya TO", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.HelpOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("chat_question_chip")
                        )

                        FilterChip(
                            selected = attachedCustomer != null,
                            enabled = canSend && uiState.allCustomers.isNotEmpty(),
                            onClick = {
                                if (attachedCustomer != null) {
                                    attachedCustomer = null
                                } else {
                                    showCustomerPicker = true
                                }
                            },
                            label = {
                                Text(
                                    text = attachedCustomer?.let {
                                        val idPel = it.idPelanggan.ifBlank { it.id }
                                        "TO: $idPel"
                                    } ?: "Lampirkan TO",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (attachedCustomer != null) Icons.Rounded.Close else Icons.Rounded.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("chat_attach_to_chip")
                        )

                        FilterChip(
                            selected = mentionQuery != null,
                            enabled = canSend && sortedUsers.size > 1,
                            onClick = {
                                val prefix = if (messageDraft.isNotBlank() && !messageDraft.endsWith(" ")) " " else ""
                                messageDraft = "$messageDraft$prefix@"
                            },
                            label = { Text("Sebut @", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AlternateEmail,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("chat_mention_chip")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { showPhotoSourceDialog = true },
                            enabled = canSend,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddAPhoto,
                                contentDescription = "Ambil atau pilih foto",
                                tint = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                            enabled = canSend,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_file_attach_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Lampirkan file maks 10 MB",
                                tint = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = messageDraft,
                            onValueChange = { messageDraft = it },
                            enabled = canSend,
                            placeholder = {
                                Text(
                                    if (!canSend) "Chat dinonaktifkan sementara oleh Admin"
                                    else "Tulis pesan, foto, atau file (maks 10 MB)…"
                                )
                            },
                            maxLines = 3,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        FilledIconButton(
                            onClick = {
                                if (messageDraft.isNotBlank() || attachedImageUri != null || attachedFileUri != null) {
                                    onSendMessage(
                                        messageDraft,
                                        isQuestion,
                                        attachedCustomer,
                                        replyingTo,
                                        attachedImageUri,
                                        attachedFileUri
                                    )
                                    messageDraft = ""
                                    isQuestion = false
                                    attachedCustomer = null
                                    attachedImageUri = null
                                    attachedFileUri = null
                                    attachedFileMeta = null
                                    replyingTo = null
                                }
                            },
                            enabled = canSend && (messageDraft.isNotBlank() || attachedImageUri != null || attachedFileUri != null),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("chat_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Kirim pesan"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPhotoSourceDialog) {
        PhotoSourcePickerDialog(
            title = "Kirim Foto di Chat",
            onDismiss = { showPhotoSourceDialog = false },
            onCamera = photoActions.captureFromCamera,
            onGallery = photoActions.pickFromGallery
        )
    }

    fullScreenChatImageUrl?.let { imgUrl ->
        FullScreenPhotoDialog(
            imagePathOrUrl = imgUrl,
            title = "Foto Chat Tim",
            onDismiss = { fullScreenChatImageUrl = null }
        )
    }

    if (showCustomerPicker) {
        AttachCustomerDialog(
            customers = uiState.allCustomers,
            onDismiss = { showCustomerPicker = false },
            onSelect = { customer ->
                attachedCustomer = customer
                isQuestion = true
                showCustomerPicker = false
            }
        )
    }

    if (showClearChatConfirm && uiState.isAdmin) {
        AlertDialog(
            onDismissRequest = { showClearChatConfirm = false },
            title = { Text("Bersihkan Semua Chat?") },
            text = {
                Text(
                    "Seluruh ${uiState.chatMessages.size} pesan chat tim yang tersimpan di Database Online SQL akan dihapus permanen. Hanya Admin yang memiliki akses ini."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearChatConfirm = false
                        onClearAllChat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("chat_clear_confirm_button")
                ) {
                    Text("Bersihkan Chat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun PresenceUserChip(
    user: UserAccount,
    isOnline: Boolean,
    isSelf: Boolean,
    onClick: () -> Unit
) {
    val isAdmin = user.role == UserRole.ADMIN
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isOnline) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (isOnline) OnlineGreen.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.clickable(enabled = !isSelf, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Box {
                UserAvatar(
                    fullName = user.fullName,
                    profilePhotoUri = user.profilePhotoUri,
                    isAdmin = isAdmin,
                    size = 28.dp
                )
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(if (isOnline) OnlineGreen else OfflineGray)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = user.fullName + if (isSelf) " (Anda)" else "",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "@${user.username} • ${if (isOnline) "Aktif" else "Offline"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isOnline) OnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SwipeableReplyChatBubble(
    message: ChatMessage,
    senderPhotoUri: String,
    isMe: Boolean,
    canReply: Boolean,
    onReply: () -> Unit,
    onQuotedMessageClick: (String) -> Unit,
    onReferenceClick: (() -> Unit)?,
    onImageClick: (String) -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offsetX = remember(message.id) { Animatable(0f) }
    val maxSwipePx = with(density) { 64.dp.toPx() }
    val triggerSwipePx = with(density) { 38.dp.toPx() }
    var triggeredThisSwipe by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        val progress = (offsetX.value / triggerSwipePx).coerceIn(0f, 1f)
        if (progress > 0.05f) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = progress),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .size(34.dp)
                    .alpha(progress)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = "Balas",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(message.id, canReply) {
                    if (!canReply) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { triggeredThisSwipe = false },
                        onHorizontalDrag = { _, dragAmount ->
                            if (dragAmount > 0f || offsetX.value > 0f) {
                                val next = (offsetX.value + dragAmount).coerceIn(0f, maxSwipePx)
                                scope.launch { offsetX.snapTo(next) }
                                if (!triggeredThisSwipe && next >= triggerSwipePx) {
                                    triggeredThisSwipe = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onReply()
                                }
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                offsetX.animateTo(0f, animationSpec = spring())
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                offsetX.animateTo(0f, animationSpec = spring())
                            }
                        }
                    )
                }
        ) {
            ChatMessageBubble(
                message = message,
                senderPhotoUri = senderPhotoUri,
                isMe = isMe,
                canReply = canReply,
                onReply = onReply,
                onQuotedMessageClick = onQuotedMessageClick,
                onReferenceClick = onReferenceClick,
                onImageClick = onImageClick
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    senderPhotoUri: String,
    isMe: Boolean,
    canReply: Boolean,
    onReply: () -> Unit,
    onQuotedMessageClick: (String) -> Unit,
    onReferenceClick: (() -> Unit)?,
    onImageClick: (String) -> Unit
) {
    val isSenderAdmin = message.senderRole == UserRole.ADMIN
    val bubbleContext = LocalContext.current
    val bubbleScope = rememberCoroutineScope()
    val formattedTime = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }
    val mentionColor = MaterialTheme.colorScheme.primary
    val annotatedBody = remember(message.message, mentionColor) {
        buildMentionAnnotatedText(message.message, mentionColor)
    }
    val attachedImageModel = remember(message.imageUrl) {
        ImageStorageHelper.resolveDisplayImageModel(message.imageUrl)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isMe) {
            UserAvatar(
                fullName = message.senderName,
                profilePhotoUri = senderPhotoUri,
                isAdmin = isSenderAdmin,
                size = 32.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Surface(
            shape = RoundedCornerShape(
                topStart = if (isMe) 16.dp else 4.dp,
                topEnd = if (isMe) 4.dp else 16.dp,
                bottomStart = 16.dp,
                bottomEnd = 16.dp
            ),
            color = if (isMe) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
            border = if (isMe) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = if (isMe) 1.dp else 0.dp,
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isMe) "Anda" else message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    if (isSenderAdmin) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (message.isQuestion) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = "Tanya",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                // Quoted Reply Block (WhatsApp style)
                if (message.replyToMessageId.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onQuotedMessageClick(message.replyToMessageId) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.replyToSenderName.ifBlank { "@${message.replyToSenderUsername}" },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = message.replyToText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (message.referencedIdPel.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = if (onReferenceClick != null) {
                            Modifier.clickable(onClick = onReferenceClick)
                        } else Modifier
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PinDrop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${message.referencedIdPel} • ${message.referencedCustomerName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (attachedImageModel != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    AsyncImage(
                        model = attachedImageModel,
                        contentDescription = "Foto dari ${message.senderName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 230.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onImageClick(message.imageUrl) }
                    )
                }

                if (message.hasFileAttachment) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                bubbleScope.launch {
                                    val openRes = FileAttachmentHelper.openAttachmentDataUrl(
                                        context = bubbleContext,
                                        fileName = message.fileName,
                                        mimeType = message.fileMimeType,
                                        dataUrl = message.fileDataUrl
                                    )
                                    if (openRes.isFailure) {
                                        Toast.makeText(
                                            bubbleContext,
                                            openRes.exceptionOrNull()?.message ?: "Gagal membuka lampiran file.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                            .testTag("chat_file_bubble_${message.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.fileName.ifBlank { "Lampiran File" },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeStr = if (message.fileSizeBytes > 0L) {
                                    "${FileAttachmentHelper.formatFileSize(message.fileSizeBytes)} • Ketuk untuk buka"
                                } else {
                                    "Ketuk untuk buka"
                                }
                                Text(
                                    text = sizeStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (message.message.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = annotatedBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canReply) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onReply)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Reply,
                                contentDescription = "Balas pesan",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Balas",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildMentionAnnotatedText(text: String, mentionColor: Color): AnnotatedString {
    return buildAnnotatedString {
        append(text)
        HighlightMentionRegex.findAll(text).forEach { match ->
            addStyle(
                style = SpanStyle(
                    color = mentionColor,
                    fontWeight = FontWeight.Bold
                ),
                start = match.range.first,
                end = match.range.last + 1
            )
        }
    }
}

@Composable
private fun AttachCustomerDialog(
    customers: List<Customer>,
    onDismiss: () -> Unit,
    onSelect: (Customer) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filtered by remember { mutableStateOf(customers.take(40)) }

    LaunchedEffect(customers, query) {
        val q = query.trim().lowercase()
        if (q.isNotBlank()) delay(150L)
        filtered = withContext(Dispatchers.Default) {
            if (q.isBlank()) {
                customers.take(40)
            } else {
                val out = ArrayList<Customer>(40)
                for (c in customers) {
                    if (c.name.lowercase().contains(q) ||
                        c.idPelanggan.lowercase().contains(q) ||
                        c.gardu.lowercase().contains(q)
                    ) {
                        out.add(c)
                        if (out.size >= 40) break
                    }
                }
                out
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lampirkan Data TO") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari IDPEL, nama, gardu…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.id }) { customer ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(customer) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = customer.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "IDPEL: ${customer.idPelanggan.ifBlank { customer.id }} • ${customer.effectiveDlpdCategory}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}
