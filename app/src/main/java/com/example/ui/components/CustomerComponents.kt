package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditLocationAlt
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Streetview
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.gsheet.GoogleSheetUrlParser
import com.example.model.Customer
import com.example.model.ToInspectionStatus
import com.example.ui.CustomerUiState
import com.example.ui.SyncUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusActiveColor
import com.example.ui.theme.StatusProspectColor
import com.example.ui.theme.StatusVipColor
import com.example.ui.theme.WhatsAppGreen
import com.example.util.ImageStorageHelper
import com.example.util.LocationAndIntentHelper
import com.example.util.PreviewCandidate
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class CategoryVisualStyle(
    val accent: Color,
    val container: Color,
    val onContainer: Color,
    val pinArgb: Int
)

@Composable
fun rememberCategoryStyle(category: String): CategoryVisualStyle {
    val norm = category.trim().lowercase()
    return when {
        norm.contains("macet") || norm.contains("rusak") || norm.contains("nol") ||
            norm.contains("anomali") || norm.contains("ilegal") || norm.contains("putus") -> {
            CategoryVisualStyle(
                accent = Color(0xFFDC2626),
                container = MaterialTheme.colorScheme.errorContainer,
                onContainer = MaterialTheme.colorScheme.onErrorContainer,
                pinArgb = 0xFFDC2626.toInt()
            )
        }
        norm.contains("drop") || norm.contains("turun") || norm.contains("lonjak") ||
            norm.contains("periksa") || norm.contains("dlpd") || norm.contains("vip") ||
            norm.contains("prioritas") || norm.contains("segel") -> {
            CategoryVisualStyle(
                accent = StatusVipColor,
                container = MaterialTheme.colorScheme.secondaryContainer,
                onContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                pinArgb = 0xFFD97706.toInt()
            )
        }
        norm.contains("prospek") || norm.contains("baru") || norm.contains("pasang") ||
            norm.contains("jadwal") -> {
            CategoryVisualStyle(
                accent = StatusProspectColor,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                onContainer = MaterialTheme.colorScheme.onTertiaryContainer,
                pinArgb = 0xFF3B5BDB.toInt()
            )
        }
        norm.contains("nonaktif") || norm.contains("tutup") || norm.contains("bongkar") -> {
            CategoryVisualStyle(
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
                container = MaterialTheme.colorScheme.surfaceVariant,
                onContainer = MaterialTheme.colorScheme.onSurfaceVariant,
                pinArgb = 0xFF64748B.toInt()
            )
        }
        else -> {
            CategoryVisualStyle(
                accent = StatusActiveColor,
                container = MaterialTheme.colorScheme.primaryContainer,
                onContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                pinArgb = 0xFF0F766E.toInt()
            )
        }
    }
}

@Composable
fun UserAvatar(
    fullName: String,
    profilePhotoUri: String,
    isAdmin: Boolean,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val imageModel = remember(profilePhotoUri) {
        ImageStorageHelper.resolveDisplayImageModel(profilePhotoUri)
    }
    val containerColor = if (isAdmin) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isAdmin) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = "Foto profil $fullName",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val initials = remember(fullName) {
                fullName.trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                    .take(2)
                    .map { it.first().uppercaseChar() }
                    .joinToString("")
                    .ifEmpty { "U" }
            }
            Text(
                text = initials,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
        }
    }
}

@Composable
fun CustomerAvatar(
    name: String,
    category: String,
    size: Dp = 46.dp
) {
    val style = rememberCategoryStyle(category)
    val initials = remember(name) {
        name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifEmpty { "P" }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(style.container),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = style.onContainer
        )
    }
}

@Composable
fun CategoryBadge(category: String) {
    val style = rememberCategoryStyle(category)
    Surface(
        shape = RoundedCornerShape(50),
        color = style.container
    ) {
        Text(
            text = category.ifBlank { "Aktif" },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = style.onContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun InspectionStatusBadge(
    status: ToInspectionStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg, icon) = when (status) {
        ToInspectionStatus.SUDAH_PERIKSA -> Triple(
            Color(0xFF16A34A).copy(alpha = 0.14f),
            Color(0xFF15803D),
            Icons.Rounded.CheckCircle
        )
        ToInspectionStatus.TIDAK_KETEMU -> Triple(
            Color(0xFFD97706).copy(alpha = 0.15f),
            Color(0xFFB45309),
            Icons.Rounded.LocationOff
        )
        ToInspectionStatus.ALASAN_LAIN -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.EditNote
        )
        ToInspectionStatus.BELUM_DIPERIKSA -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.RadioButtonUnchecked
        )
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun HousePhotoPreviewBox(
    housePhotoUrl: String,
    customerName: String,
    modifier: Modifier = Modifier,
    customer: Customer? = null,
    showZoomHint: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val candidates = remember(customer?.id, housePhotoUrl, customer?.latitude, customer?.longitude) {
        if (customer != null) {
            LocationAndIntentHelper.buildLocationPreviewCandidates(customer)
        } else if (housePhotoUrl.isNotBlank()) {
            listOf(
                PreviewCandidate(
                    url = housePhotoUrl,
                    isAutoMap = false,
                    label = "Foto Lokasi",
                    showPinOverlay = false
                )
            )
        } else {
            emptyList()
        }
    }
    var candidateIdx by remember(customer?.id, housePhotoUrl, customer?.latitude, customer?.longitude) {
        mutableIntStateOf(0)
    }
    var allCandidatesFailed by remember(customer?.id, housePhotoUrl, customer?.latitude, customer?.longitude) {
        mutableStateOf(false)
    }
    val activeCandidate = candidates.getOrNull(candidateIdx)
    val model = remember(activeCandidate?.url) {
        activeCandidate?.url?.let { ImageStorageHelper.resolveDisplayImageModel(it) }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.let { m ->
            if (onClick != null && model != null && !allCandidatesFailed) m.clickable(onClick = onClick) else m
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val boxWidthPx = constraints.maxWidth
            val boxHeightPx = constraints.maxHeight
            val targetW = if (boxWidthPx in 1..2048) boxWidthPx.coerceIn(96, 720) else 256
            val targetH = if (boxHeightPx in 1..2048) boxHeightPx.coerceIn(96, 720) else 256
            val isCompactThumb = targetW <= 220 && targetH <= 220

            val imageRequest = remember(model, context, targetW, targetH, isCompactThumb) {
                model?.let { resolvedModel ->
                    ImageRequest.Builder(context)
                        .data(resolvedModel)
                        .size(targetW, targetH)
                        .allowRgb565(true)
                        .apply {
                            if (resolvedModel is String && resolvedModel.startsWith("http", ignoreCase = true)) {
                                addHeader("User-Agent", "TOPCER-P2TL-Cicurug/2.1 (Android)")
                            }
                            if (!isCompactThumb) {
                                crossfade(120)
                            }
                        }
                        .build()
                }
            }

            if (imageRequest != null && activeCandidate != null && !allCandidatesFailed) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "Foto lokasi $customerName",
                    contentScale = ContentScale.Crop,
                    onError = {
                        if (candidateIdx + 1 < candidates.size) {
                            candidateIdx += 1
                        } else {
                            allCandidatesFailed = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (activeCandidate.showPinOverlay && boxWidthPx > 0 && boxHeightPx > 0) {
                    val pinX = (activeCandidate.pinNormX * boxWidthPx).roundToInt()
                    val pinY = (activeCandidate.pinNormY * boxHeightPx).roundToInt()
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = Color(0xFFDC2626),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(pinX - 24, pinY - 40) }
                            .size(28.dp)
                    )
                }

                if (activeCandidate.isAutoMap) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.66f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Streetview,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = activeCandidate.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
                if (showZoomHint) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Perbesar",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            } else if (allCandidatesFailed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (customer?.hasValidCoordinates == true) customer.geotagString else "Foto Gagal Dimuat",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Tanpa Foto",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun FullScreenPhotoDialog(
    imagePathOrUrl: String,
    title: String,
    onDismiss: () -> Unit
) {
    val model = remember(imagePathOrUrl) {
        ImageStorageHelper.resolveDisplayImageModel(imagePathOrUrl)
    } ?: return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = model,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup foto",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

class PhotoPickerActions(
    val pickFromGallery: () -> Unit,
    val captureFromCamera: () -> Unit
)

@Composable
fun rememberPhotoPickerActions(
    cameraPrefix: String = "cam",
    onImageSelected: (Uri) -> Unit
): PhotoPickerActions {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onImageSelected(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCameraUri
        pendingCameraUri = null
        if (success && captured != null) {
            onImageSelected(captured)
        }
    }

    fun launchCameraCapture() {
        runCatching {
            val uri = ImageStorageHelper.createCameraCaptureUri(context, cameraPrefix)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure {
            pendingCameraUri = null
            Toast.makeText(context, "Kamera tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "Izin kamera diperlukan untuk mengambil foto.", Toast.LENGTH_SHORT).show()
        }
    }

    return remember(cameraPrefix) {
        PhotoPickerActions(
            pickFromGallery = {
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            captureFromCamera = {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPermission) {
                    launchCameraCapture()
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
        )
    }
}

@Composable
fun PhotoSourcePickerDialog(
    title: String = "Pilih Sumber Foto",
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Ambil foto baru langsung menggunakan kamera atau pilih gambar dari galeri perangkat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        onDismiss()
                        onCamera()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("photo_source_camera_button")
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ambil dari Kamera")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onGallery()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("photo_source_gallery_button")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pilih dari Galeri")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerCard(
    customer: Customer,
    distanceKm: Double?,
    onClick: () -> Unit,
    onViewOnMap: () -> Unit,
    onNavigate: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onMarkStatus: (() -> Unit)? = null,
    isAdmin: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dlpdCategory = customer.effectiveDlpdCategory
    val canEditInspection = !customer.isToCompleted || isAdmin
    val headerTitle = remember(customer.idPelanggan, customer.name) {
        if (customer.idPelanggan.isNotBlank()) {
            "${customer.idPelanggan} - ${customer.name}"
        } else {
            customer.name
        }
    }
    val dlpdSummary = remember(dlpdCategory, customer.subDlpd) {
        buildString {
            append("DLPD: $dlpdCategory")
            if (customer.subDlpd.isNotBlank()) {
                append(" - ${customer.subDlpd}")
            }
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("customer_card_${customer.id}")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CustomerAvatar(name = customer.name, category = dlpdCategory)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = dlpdSummary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (customer.tarifDayaSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = customer.tarifDayaSummary,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (customer.address.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(top = 2.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = customer.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (customer.housePhotoUrl.isNotBlank() || customer.hasValidCoordinates) {
                    Spacer(modifier = Modifier.width(10.dp))
                    HousePhotoPreviewBox(
                        housePhotoUrl = customer.housePhotoUrl,
                        customerName = customer.name,
                        customer = customer,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }

            if (customer.isToCompleted) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF16A34A).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_epm_notice_${customer.id}")
                ) {
                    Text(
                        text = "PASTIKAN SUDAH DIPERIKSA & SUDAH ENTRI EPM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF15803D),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (customer.isToCompleted) {
                    InspectionStatusBadge(status = customer.resolvedInspectionStatus)
                    if (customer.inspectionReason.isNotBlank()) {
                        InfoPillChip(text = customer.inspectionReason)
                    }
                }
                if (customer.garduTiangSummary.isNotBlank()) {
                    InfoPillChip(text = customer.garduTiangSummary)
                }
                if (customer.hasValidCoordinates) {
                    InfoPillChip(text = "Geotag: ${customer.geotagString}", isMono = true)
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "Geotag belum ada",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (distanceKm != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = LocationAndIntentHelper.formatDistance(distanceKm),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_epm_metadata_${customer.id}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Upload TO: ${customer.displayUploadToDate}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Periksa: ${customer.displayTerakhirDiperiksaDatabase}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = Customer.EPM_SOURCE_NOTE,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onMarkStatus != null) {
                        if (canEditInspection) {
                            FilledTonalButton(
                                onClick = onMarkStatus,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (customer.isToCompleted) {
                                        Color(0xFF16A34A).copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    contentColor = if (customer.isToCompleted) {
                                        Color(0xFF15803D)
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("card_mark_to_button_${customer.id}")
                            ) {
                                Icon(
                                    imageVector = if (customer.isToCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.TaskAlt,
                                    contentDescription = "Tandai status TO",
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (customer.isToCompleted) "Ubah" else "Tandai TO",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("card_locked_to_pill_${customer.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "Hanya Admin yang dapat mengubah",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Terkunci",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (customer.hasValidCoordinates) {
                        FilledTonalButton(
                            onClick = onViewOnMap,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("card_map_button_${customer.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Map,
                                contentDescription = "Lihat di Peta",
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Peta", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedButton(
                        onClick = onNavigate,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("card_nav_button_${customer.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Directions,
                            contentDescription = "Navigasi Google Maps",
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rute", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (customer.idPelanggan.isNotBlank()) {
                        FilledTonalIconButton(
                            onClick = {
                                LocationAndIntentHelper.copyToClipboard(context, "IDPELANGGAN", customer.idPelanggan)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Salin ID Pelanggan"
                            )
                        }
                    }
                    if (customer.phone.isNotBlank()) {
                        FilledTonalIconButton(
                            onClick = onWhatsApp,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = WhatsAppGreen.copy(alpha = 0.14f),
                                contentColor = WhatsAppGreen
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("card_wa_button_${customer.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Chat,
                                contentDescription = "Hubungi lewat WhatsApp"
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onCall,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("card_call_button_${customer.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Telepon Pelanggan"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPillChip(
    text: String,
    isMono: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = if (isMono) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomerDetailBottomSheet(
    customer: Customer,
    distanceKm: Double?,
    isAdmin: Boolean,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onViewOnMap: () -> Unit,
    onNavigate: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onMarkStatus: () -> Unit,
    onCaptureLocationPhotoAfterInspection: (Uri) -> Unit = {},
    onCorrectGpsTagging: (Double, Double) -> Unit = { _, _ -> },
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var zoomPhotoUrl by remember { mutableStateOf<String?>(null) }
    var zoomPhotoTitle by remember { mutableStateOf("") }
    var isFetchingCorrectGps by remember { mutableStateOf(false) }
    var pendingGpsCorrection by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    val dlpdCategory = customer.effectiveDlpdCategory
    val (effectivePhotoUrl, _) = remember(customer.housePhotoUrl, customer.latitude, customer.longitude) {
        LocationAndIntentHelper.resolveEffectiveLocationPhoto(customer)
    }

    val cameraLocationActions = rememberPhotoPickerActions(cameraPrefix = "lokasi_periksa") { uri ->
        onCaptureLocationPhotoAfterInspection(uri)
    }

    val gpsCorrectionPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                isFetchingCorrectGps = true
                val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                isFetchingCorrectGps = false
                if (loc != null) {
                    pendingGpsCorrection = loc
                } else {
                    Toast.makeText(context, "Lokasi GPS perangkat belum tersedia.", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(context, "Izin lokasi GPS diperlukan untuk koreksi tagging.", Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Clean Identity Header (IDPEL - NAMA PELANGGAN -> DLPD - Sub DLPD)
            val detailHeaderTitle = if (customer.idPelanggan.isNotBlank()) {
                "${customer.idPelanggan} - ${customer.name}"
            } else {
                customer.name
            }
            val detailDlpdSummary = buildString {
                append("DLPD: $dlpdCategory")
                if (customer.subDlpd.isNotBlank()) {
                    append(" - ${customer.subDlpd}")
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CustomerAvatar(
                    name = customer.name,
                    category = dlpdCategory,
                    size = 54.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detailHeaderTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = detailDlpdSummary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (customer.no.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "No. Urut: ${customer.no}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup detail")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CategoryBadge(dlpdCategory)
                if (customer.tarifDayaSummary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = customer.tarifDayaSummary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (distanceKm != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "${LocationAndIntentHelper.formatDistance(distanceKm)} dari Anda",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (customer.gpsCorrected) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF0EA5E9).copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "Tagging GPS Dikoreksi",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0369A1),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 2. Location Photo & Street View Card
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Foto Lokasi & Pratinjau Peta",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (effectivePhotoUrl.isNotBlank()) {
                        HousePhotoPreviewBox(
                            housePhotoUrl = customer.housePhotoUrl,
                            customerName = customer.name,
                            customer = customer,
                            showZoomHint = true,
                            onClick = {
                                zoomPhotoUrl = effectivePhotoUrl
                                zoomPhotoTitle = "Foto Lokasi • ${customer.name}"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(185.dp)
                        )
                    } else {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Home,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Koordinat atau foto lokasi belum tersedia.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (customer.hasValidCoordinates || customer.mapsUrl.isNotBlank() || customer.address.isNotBlank()) {
                            OutlinedButton(
                                onClick = { LocationAndIntentHelper.openGoogleMapsStreetView(context, customer) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_streetview_button")
                            ) {
                                Icon(Icons.Rounded.Streetview, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Street View", maxLines = 1)
                            }
                        }
                        if (customer.isToCompleted) {
                            FilledTonalButton(
                                onClick = cameraLocationActions.captureFromCamera,
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_camera_location_photo_button")
                            ) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Foto Lokasi (Kamera)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // 3. Inspection Status, Geotagged Inspection Photo & Post-Inspection GPS Correction Card
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = if (customer.isToCompleted) {
                        Color(0xFF16A34A).copy(alpha = 0.08f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                    }
                ),
                border = BorderStroke(
                    1.dp,
                    if (customer.isToCompleted) Color(0xFF16A34A).copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val canEditInspection = !customer.isToCompleted || isAdmin
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Status Pemeriksaan TO",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            InspectionStatusBadge(status = customer.resolvedInspectionStatus)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (canEditInspection) {
                            Button(
                                onClick = onMarkStatus,
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_mark_to_button")
                            ) {
                                Icon(Icons.Rounded.TaskAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(if (customer.isToCompleted) "Ubah Status" else "Periksa TO")
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("detail_locked_to_pill")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Terkunci (Admin)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (customer.isToCompleted) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF16A34A).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_epm_notice")
                        ) {
                            Text(
                                text = "PASTIKAN SUDAH DIPERIKSA & SUDAH ENTRI EPM",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF15803D),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (customer.inspectedBy.isNotBlank()) {
                                Text(
                                    text = "Petugas: ${customer.inspectedBy}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (customer.inspectedAtMs > 0L) {
                                Text(
                                    text = "Waktu Periksa: ${LocationAndIntentHelper.formatTimestamp(customer.inspectedAtMs)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (customer.inspectionReason.isNotBlank()) {
                                Text(
                                    text = "Catatan/Hasil: ${customer.inspectionReason}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        if (customer.inspectionPhotoUrl.isNotBlank()) {
                            val inspModel = remember(customer.inspectionPhotoUrl) {
                                ImageStorageHelper.resolveDisplayImageModel(customer.inspectionPhotoUrl)
                            }
                            if (inspModel != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            zoomPhotoUrl = customer.inspectionPhotoUrl
                                            zoomPhotoTitle = "Foto Hasil Periksa • ${customer.name}"
                                        }
                                        .testTag("detail_inspection_photo_preview")
                                ) {
                                    Column {
                                        AsyncImage(
                                            model = inspModel,
                                            contentDescription = "Foto hasil pemeriksaan ${customer.name}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(155.dp)
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = buildString {
                                                    append("Foto Hasil Periksa")
                                                    if (customer.inspectionPhotoLat != null && customer.inspectionPhotoLng != null) {
                                                        append(
                                                            String.format(
                                                                Locale.US,
                                                                " • %.5f, %.5f",
                                                                customer.inspectionPhotoLat,
                                                                customer.inspectionPhotoLng
                                                            )
                                                        )
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ZoomIn,
                                                contentDescription = "Perbesar foto pemeriksaan",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Koreksi Tagging GPS (Available after inspection)
                        OutlinedButton(
                            onClick = {
                                if (LocationAndIntentHelper.hasLocationPermission(context)) {
                                    scope.launch {
                                        isFetchingCorrectGps = true
                                        val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                                        isFetchingCorrectGps = false
                                        if (loc != null) {
                                            pendingGpsCorrection = loc
                                        } else {
                                            Toast.makeText(context, "Lokasi GPS belum tersedia.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    gpsCorrectionPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            enabled = !isSaving && !isFetchingCorrectGps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("detail_correct_gps_button")
                        ) {
                            if (isFetchingCorrectGps) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Membaca GPS Lokasi Langsung…")
                            } else {
                                Icon(Icons.Rounded.GpsFixed, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Koreksi Tagging GPS (Lokasi Langsung)")
                            }
                        }
                    }
                }
            }

            // 4. Primary Navigation & Communication Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onNavigate,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("detail_navigate_button")
                ) {
                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Navigasi")
                }
                if (customer.hasValidCoordinates) {
                    FilledTonalButton(
                        onClick = onViewOnMap,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_view_map_button")
                    ) {
                        Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Di Peta")
                    }
                }
            }

            if (customer.phone.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onWhatsApp,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WhatsAppGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_whatsapp_button")
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("WhatsApp")
                    }
                    OutlinedButton(
                        onClick = onCall,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_call_button")
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Telepon")
                    }
                }
            }

            // 5. Tidy Grouped Customer & Network Details Card
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = "Informasi Pelanggan & Jaringan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    if (customer.idPelanggan.isNotBlank()) {
                        DetailInfoRow(
                            icon = Icons.Rounded.QrCode,
                            label = "IDPELANGGAN",
                            value = customer.idPelanggan,
                            isMono = true,
                            onCopy = {
                                LocationAndIntentHelper.copyToClipboard(context, "IDPELANGGAN", customer.idPelanggan)
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }

                    DetailInfoRow(
                        icon = Icons.Rounded.LocationOn,
                        label = "Alamat",
                        value = customer.address.ifBlank { "Belum tercantum di database" }
                    )

                    if (customer.tarifDayaSummary.isNotBlank() || customer.garduTiangSummary.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DetailInfoRow(
                            icon = Icons.Rounded.Bolt,
                            label = "Tarif, Daya, Gardu & Tiang",
                            value = listOfNotNull(
                                customer.tarif.takeIf { it.isNotBlank() }?.let { "Tarif: $it" },
                                customer.formattedDaya.takeIf { it.isNotBlank() }?.let { "Daya: $it" },
                                customer.gardu.takeIf { it.isNotBlank() }?.let { "Gardu: $it" },
                                customer.tiang.takeIf { it.isNotBlank() }?.let { "Tiang: $it" }
                            ).joinToString(" • ")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    DetailInfoRow(
                        icon = Icons.Rounded.Assignment,
                        label = "Kategori DLPD & Sub DLPD",
                        value = buildString {
                            append(dlpdCategory)
                            if (customer.subDlpd.isNotBlank()) append(" — ${customer.subDlpd}")
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    DetailInfoRow(
                        icon = Icons.Rounded.CloudUpload,
                        label = "Tanggal Upload TO (${Customer.EPM_SOURCE_NOTE})",
                        value = customer.displayUploadToDate,
                        isMono = true
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    DetailInfoRow(
                        icon = Icons.Rounded.CalendarToday,
                        label = "Data Terakhir Diperiksa (${Customer.EPM_SOURCE_NOTE})",
                        value = customer.displayTerakhirDiperiksaDatabase,
                        isMono = true
                    )

                    if (customer.hasValidCoordinates) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DetailInfoRow(
                            icon = Icons.Rounded.MyLocation,
                            label = if (customer.gpsCorrected) "Geotagging GPS (Dikoreksi)" else "Geotagging (Lat, Lng)",
                            value = "${customer.geotagString}\n${customer.geotagDmsString}",
                            isMono = true,
                            onCopy = {
                                LocationAndIntentHelper.copyToClipboard(context, "Geotag", customer.geotagString)
                            }
                        )
                    }

                    if (customer.notes.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DetailInfoRow(
                            icon = Icons.AutoMirrored.Rounded.Notes,
                            label = "Keterangan Tambahan",
                            value = customer.notes
                        )
                    }

                    if (customer.phone.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DetailInfoRow(
                            icon = Icons.Rounded.Call,
                            label = "Telepon / WhatsApp",
                            value = customer.phone,
                            isMono = true,
                            onCopy = {
                                LocationAndIntentHelper.copyToClipboard(context, "Nomor Telepon", customer.phone)
                            }
                        )
                    }

                    if (customer.email.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DetailInfoRow(
                            icon = Icons.Rounded.Email,
                            label = "Email",
                            value = customer.email,
                            onCopy = {
                                LocationAndIntentHelper.copyToClipboard(context, "Email", customer.email)
                            }
                        )
                    }
                }
            }

            val visibleExtras = remember(customer.extraFields) {
                customer.extraFields.filterKeys { k ->
                    val norm = k.trim().lowercase().replace(" ", "_")
                    norm != "updated_at_ms" &&
                        norm != "created_at_ms" &&
                        norm != "tanggal_upload_to" &&
                        norm != "terakhir_diperiksa_epm"
                }
            }
            if (visibleExtras.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Data Tambahan Pelanggan",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        visibleExtras.forEach { (key, value) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.42f)
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(0.58f)
                                )
                            }
                        }
                    }
                }
            }

            if (isAdmin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_edit_button")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit Data")
                    }
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = !isSaving,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_delete_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hapus")
                    }
                }
            }
        }
    }

    zoomPhotoUrl?.let { url ->
        FullScreenPhotoDialog(
            imagePathOrUrl = url,
            title = zoomPhotoTitle.ifBlank { "Foto • ${customer.name}" },
            onDismiss = { zoomPhotoUrl = null }
        )
    }

    pendingGpsCorrection?.let { (newLat, newLng) ->
        AlertDialog(
            onDismissRequest = { pendingGpsCorrection = null },
            title = { Text("Konfirmasi Koreksi Tagging GPS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Perbarui koordinat titik lokasi ${customer.name} dengan GPS perangkat saat ini & sinkronkan ke SQL?",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (customer.hasValidCoordinates) {
                        Text(
                            text = "Koordinat Lama: ${customer.geotagString}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "Koordinat Baru: %.6f, %.6f", newLat, newLng),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingGpsCorrection = null
                        onCorrectGpsTagging(newLat, newLng)
                    },
                    modifier = Modifier.testTag("confirm_gps_correction_button")
                ) {
                    Text("Simpan & Sinkron")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingGpsCorrection = null }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Hapus Pelanggan?") },
            text = { Text("Data ${customer.name} akan dihapus dari database SQL.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
fun MarkToStatusDialog(
    customer: Customer,
    isSaving: Boolean,
    isAdmin: Boolean = false,
    deviceLocation: Pair<Double, Double>? = null,
    onDismiss: () -> Unit,
    onSubmit: (
        status: ToInspectionStatus,
        reason: String,
        inspectionPhotoUri: Uri?,
        saveAsLocationPhoto: Boolean,
        correctedGpsLatLng: Pair<Double, Double>?
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedStatus by remember(customer.id) {
        mutableStateOf(
            if (customer.isToCompleted) customer.resolvedInspectionStatus
            else ToInspectionStatus.SUDAH_PERIKSA
        )
    }
    var reasonDraft by remember(customer.id) {
        mutableStateOf(customer.inspectionReason)
    }
    var reasonError by remember { mutableStateOf(false) }

    var pendingPhotoUri by remember(customer.id) { mutableStateOf<Uri?>(null) }
    var saveAsLocationPhoto by remember(customer.id) { mutableStateOf(true) }
    var showPhotoSourceDialog by remember { mutableStateOf(false) }
    var useGpsCorrection by remember(customer.id) { mutableStateOf(false) }
    var capturedGpsCoords by remember(customer.id) { mutableStateOf(deviceLocation) }
    var isFetchingGps by remember { mutableStateOf(false) }

    val inspectionPhotoActions = rememberPhotoPickerActions(cameraPrefix = "hasil_periksa") { uri ->
        pendingPhotoUri = uri
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                isFetchingGps = true
                val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                isFetchingGps = false
                if (loc != null) {
                    capturedGpsCoords = loc
                    useGpsCorrection = true
                } else {
                    Toast.makeText(context, "Lokasi GPS belum tersedia.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val options = remember {
        listOf(
            ToInspectionStatus.SUDAH_PERIKSA,
            ToInspectionStatus.TIDAK_KETEMU,
            ToInspectionStatus.ALASAN_LAIN
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Form Hasil Pemeriksaan TO") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = customer.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (customer.idPelanggan.isNotBlank()) {
                            Text(
                                text = "IDPEL: ${customer.idPelanggan}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                options.forEach { option ->
                    val selected = selectedStatus == option
                    val accentColor = when (option) {
                        ToInspectionStatus.SUDAH_PERIKSA -> Color(0xFF16A34A)
                        ToInspectionStatus.TIDAK_KETEMU -> Color(0xFFD97706)
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accentColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isSaving) {
                                selectedStatus = option
                                reasonError = false
                            }
                            .testTag("mark_to_option_${option.name}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = when (option) {
                                    ToInspectionStatus.SUDAH_PERIKSA -> Icons.Rounded.CheckCircle
                                    ToInspectionStatus.TIDAK_KETEMU -> Icons.Rounded.LocationOff
                                    else -> Icons.Rounded.EditNote
                                },
                                contentDescription = null,
                                tint = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Foto Hasil Pemeriksaan (kWh Meter / Foto Pelanggan) + Auto Geotag & Timestamp
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Foto Hasil Periksa (kWh / Pelanggan)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Foto otomatis diberi cap Geotag GPS & Timestamp pemeriksaan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val previewModel = remember(pendingPhotoUri, customer.inspectionPhotoUrl) {
                            pendingPhotoUri ?: ImageStorageHelper.resolveDisplayImageModel(customer.inspectionPhotoUrl)
                        }
                        if (previewModel != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp)
                            ) {
                                AsyncImage(
                                    model = previewModel,
                                    contentDescription = "Pratinjau foto hasil pemeriksaan",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = { showPhotoSourceDialog = true },
                            enabled = !isSaving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("mark_to_photo_button")
                        ) {
                            Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (pendingPhotoUri != null) "Ganti Foto Hasil Periksa" else "Ambil / Pilih Foto Periksa",
                                maxLines = 1
                            )
                        }

                        if (pendingPhotoUri != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isSaving) { saveAsLocationPhoto = !saveAsLocationPhoto }
                            ) {
                                Checkbox(
                                    checked = saveAsLocationPhoto,
                                    onCheckedChange = { saveAsLocationPhoto = it },
                                    enabled = !isSaving
                                )
                                Text(
                                    text = "Simpan foto ini juga sebagai Foto Lokasi pelanggan",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                // Koreksi Tagging GPS (Lokasi Langsung)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isSaving) {
                                    useGpsCorrection = !useGpsCorrection
                                    if (useGpsCorrection && capturedGpsCoords == null && LocationAndIntentHelper.hasLocationPermission(context)) {
                                        scope.launch {
                                            isFetchingGps = true
                                            capturedGpsCoords = LocationAndIntentHelper.fetchCurrentLocation(context)
                                            isFetchingGps = false
                                        }
                                    }
                                }
                        ) {
                            Checkbox(
                                checked = useGpsCorrection,
                                onCheckedChange = { checked ->
                                    useGpsCorrection = checked
                                    if (checked && capturedGpsCoords == null && LocationAndIntentHelper.hasLocationPermission(context)) {
                                        scope.launch {
                                            isFetchingGps = true
                                            capturedGpsCoords = LocationAndIntentHelper.fetchCurrentLocation(context)
                                            isFetchingGps = false
                                        }
                                    }
                                },
                                enabled = !isSaving
                            )
                            Text(
                                text = "Koreksi Tagging (Gunakan GPS Lokasi Langsung)",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        if (useGpsCorrection) {
                            val resolvedCoords = capturedGpsCoords
                            Text(
                                text = if (resolvedCoords != null) {
                                    String.format(Locale.US, "GPS Baru: %.6f, %.6f", resolvedCoords.first, resolvedCoords.second)
                                } else {
                                    "Koordinat GPS perangkat belum diperoleh."
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (resolvedCoords != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            OutlinedButton(
                                onClick = {
                                    if (LocationAndIntentHelper.hasLocationPermission(context)) {
                                        scope.launch {
                                            isFetchingGps = true
                                            val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                                            isFetchingGps = false
                                            if (loc != null) capturedGpsCoords = loc
                                            else Toast.makeText(context, "Lokasi GPS belum tersedia.", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        gpsPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                enabled = !isSaving && !isFetchingGps,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("mark_to_capture_gps_button")
                            ) {
                                if (isFetchingGps) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Membaca GPS…")
                                } else {
                                    Icon(Icons.Rounded.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ambil GPS Lokasi Langsung")
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = reasonDraft,
                    onValueChange = {
                        reasonDraft = it
                        reasonError = false
                    },
                    enabled = !isSaving,
                    label = {
                        Text(
                            if (selectedStatus == ToInspectionStatus.ALASAN_LAIN) "Alasan / Keterangan *"
                            else "Catatan / Hasil Periksa (Opsional)"
                        )
                    },
                    placeholder = {
                        Text(
                            when (selectedStatus) {
                                ToInspectionStatus.SUDAH_PERIKSA -> "Contoh: kWh meter normal, segel utuh"
                                ToInspectionStatus.TIDAK_KETEMU -> "Contoh: Rumah kosong / alamat pindah"
                                else -> "Tulis alasan atau kondisi di lapangan…"
                            }
                        )
                    },
                    isError = reasonError,
                    supportingText = if (reasonError) {
                        { Text("Isi alasan terlebih dahulu.") }
                    } else null,
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mark_to_reason_input")
                )

                if (customer.isToCompleted && isAdmin) {
                    TextButton(
                        onClick = { onSubmit(ToInspectionStatus.BELUM_DIPERIKSA, "", null, false, null) },
                        enabled = !isSaving,
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text("Kembalikan ke Belum Diperiksa")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedStatus == ToInspectionStatus.ALASAN_LAIN && reasonDraft.trim().isBlank()) {
                        reasonError = true
                    } else {
                        val gpsOverride = if (useGpsCorrection) capturedGpsCoords else null
                        onSubmit(selectedStatus, reasonDraft, pendingPhotoUri, saveAsLocationPhoto, gpsOverride)
                    }
                },
                enabled = !isSaving,
                modifier = Modifier.testTag("mark_to_submit_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Simpan & Sinkron Otomatis")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Batal")
            }
        }
    )

    if (showPhotoSourceDialog) {
        PhotoSourcePickerDialog(
            title = "Foto Hasil Periksa TO",
            onDismiss = { showPhotoSourceDialog = false },
            onCamera = inspectionPhotoActions.captureFromCamera,
            onGallery = inspectionPhotoActions.pickFromGallery
        )
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    isMono: Boolean = false,
    onCopy: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = if (isMono) {
                    MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                } else {
                    MaterialTheme.typography.bodyLarge
                }
            )
        }
        if (onCopy != null) {
            IconButton(
                onClick = onCopy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Salin $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun CustomerFormDialog(
    initialCustomer: Customer?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (Customer) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var no by remember { mutableStateOf(initialCustomer?.no.orEmpty()) }
    var idPelanggan by remember { mutableStateOf(initialCustomer?.idPelanggan.orEmpty()) }
    var name by remember { mutableStateOf(initialCustomer?.name.orEmpty()) }
    var address by remember { mutableStateOf(initialCustomer?.address.orEmpty()) }
    var tarif by remember { mutableStateOf(initialCustomer?.tarif.orEmpty()) }
    var daya by remember { mutableStateOf(initialCustomer?.daya.orEmpty()) }
    var gardu by remember { mutableStateOf(initialCustomer?.gardu.orEmpty()) }
    var tiang by remember { mutableStateOf(initialCustomer?.tiang.orEmpty()) }
    var latText by remember {
        mutableStateOf(initialCustomer?.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
    }
    var lngText by remember {
        mutableStateOf(initialCustomer?.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
    }
    var housePhotoUrl by remember { mutableStateOf(initialCustomer?.housePhotoUrl.orEmpty()) }
    var kategoriDlpd by remember {
        mutableStateOf(initialCustomer?.effectiveDlpdCategory.orEmpty().ifBlank { "Normal" })
    }
    var subDlpd by remember { mutableStateOf(initialCustomer?.subDlpd.orEmpty()) }
    var tanggalDiperiksa by remember { mutableStateOf(initialCustomer?.tanggalTerakhirDiperiksa.orEmpty()) }
    var tanggalUploadTo by remember { mutableStateOf(initialCustomer?.tanggalUploadTo.orEmpty()) }
    var terakhirDiperiksaEpm by remember { mutableStateOf(initialCustomer?.terakhirDiperiksaEpm.orEmpty()) }
    var notes by remember { mutableStateOf(initialCustomer?.notes.orEmpty()) }
    var nameError by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }
    var showHousePhotoSourceDialog by remember { mutableStateOf(false) }

    val parsedCoordsPreview = remember(latText, lngText) {
        val lat = GoogleSheetUrlParser.parseCoordinate(latText)
        val lng = GoogleSheetUrlParser.parseCoordinate(lngText)
        if (lat != null && lng != null) {
            GoogleSheetUrlParser.validateLatLngPair(lat, lng)
        } else {
            GoogleSheetUrlParser.parseGeotag(latText)
        }
    }

    val photoActions = rememberPhotoPickerActions(cameraPrefix = "lokasi") { uri ->
        scope.launch {
            val encodedRes = ImageStorageHelper.encodeImageToDataUri(
                context = context,
                sourceUri = uri,
                maxDimensionPx = 640,
                quality = 72
            )
            if (encodedRes.isSuccess) {
                housePhotoUrl = encodedRes.getOrThrow()
                if (latText.isBlank() && lngText.isBlank()) {
                    ImageStorageHelper.readExifLatLng(context, uri)?.let { exif ->
                        latText = String.format(Locale.US, "%.6f", exif.first)
                        lngText = String.format(Locale.US, "%.6f", exif.second)
                        Toast.makeText(
                            context,
                            "Latitude & Longitude otomatis terbaca dari metadata foto!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } else {
                val res = ImageStorageHelper.savePickedImage(
                    context = context,
                    sourceUri = uri,
                    subDir = "house_photos",
                    fileNamePrefix = "lokasi",
                    maxDimensionPx = 960
                )
                res.onSuccess { saved ->
                    housePhotoUrl = saved.internalPath
                    if (saved.exifGeotag != null && latText.isBlank() && lngText.isBlank()) {
                        latText = String.format(Locale.US, "%.6f", saved.exifGeotag.first)
                        lngText = String.format(Locale.US, "%.6f", saved.exifGeotag.second)
                        Toast.makeText(
                            context,
                            "Latitude & Longitude otomatis terbaca dari metadata foto!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: "Gagal menyimpan foto lokasi.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                isFetchingGps = true
                val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                isFetchingGps = false
                if (loc != null) {
                    latText = String.format(Locale.US, "%.6f", loc.first)
                    lngText = String.format(Locale.US, "%.6f", loc.second)
                } else {
                    Toast.makeText(context, "Lokasi GPS belum tersedia.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(if (initialCustomer == null) "Tambah Data Pelanggan" else "Edit Data Pelanggan")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Foto Lokasi Section
                Text(
                    text = "Foto Lokasi",
                    style = MaterialTheme.typography.labelLarge
                )
                if (housePhotoUrl.isNotBlank()) {
                    HousePhotoPreviewBox(
                        housePhotoUrl = housePhotoUrl,
                        customerName = name.ifBlank { "Foto Lokasi Pelanggan" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showHousePhotoSourceDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("form_pick_house_photo_button")
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (housePhotoUrl.isNotBlank()) "Ganti Foto Lokasi" else "Ambil / Pilih Foto",
                            maxLines = 1
                        )
                    }
                    if (housePhotoUrl.isNotBlank()) {
                        TextButton(
                            onClick = { housePhotoUrl = "" },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Hapus")
                        }
                    }
                }

                if (showHousePhotoSourceDialog) {
                    PhotoSourcePickerDialog(
                        title = "Foto Lokasi Pelanggan",
                        onDismiss = { showHousePhotoSourceDialog = false },
                        onCamera = photoActions.captureFromCamera,
                        onGallery = photoActions.pickFromGallery
                    )
                }
                OutlinedTextField(
                    value = housePhotoUrl,
                    onValueChange = { housePhotoUrl = it },
                    label = { Text("URL Foto lokasi (Google Drive / HTTPS)") },
                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Identitas Pelanggan
                Text(
                    text = "Identitas Pelanggan",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = no,
                        onValueChange = { no = it },
                        label = { Text("NO") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.32f)
                    )
                    OutlinedTextField(
                        value = idPelanggan,
                        onValueChange = { idPelanggan = it },
                        label = { Text("IDPELANGGAN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(0.68f)
                            .testTag("form_idpel_input")
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = false
                    },
                    label = { Text("Nama *") },
                    isError = nameError,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_name_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Alamat") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                // Tarif, Daya, Gardu, Tiang
                Text(
                    text = "Tarif, Daya & Jaringan",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = tarif,
                        onValueChange = { tarif = it },
                        label = { Text("Tarif (mis. R1)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = daya,
                        onValueChange = { daya = it },
                        label = { Text("Daya (VA)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = gardu,
                        onValueChange = { gardu = it },
                        label = { Text("Gardu") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tiang,
                        onValueChange = { tiang = it },
                        label = { Text("Tiang") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // DLPD & Pemeriksaan
                Text(
                    text = "Status DLPD & Pemeriksaan",
                    style = MaterialTheme.typography.labelLarge
                )
                OutlinedTextField(
                    value = kategoriDlpd,
                    onValueChange = { kategoriDlpd = it },
                    label = { Text("kategori DLPD (mis. Normal / KWH Macet)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subDlpd,
                    onValueChange = { subDlpd = it },
                    label = { Text("Sub DLPD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = tanggalDiperiksa,
                        onValueChange = { tanggalDiperiksa = it },
                        label = { Text("Tanggal Terakhir diperiksa") },
                        placeholder = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            tanggalDiperiksa = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Hari Ini", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = tanggalUploadTo,
                        onValueChange = { tanggalUploadTo = it },
                        label = { Text("Upload TO (EPM)") },
                        placeholder = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = terakhirDiperiksaEpm,
                        onValueChange = { terakhirDiperiksaEpm = it },
                        label = { Text("Diperiksa (EPM)") },
                        placeholder = { Text("BELUM PERIKSA") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Geotagging Section (Latitude & Longitude)
                Text(
                    text = "Geotagging (Latitude & Longitude)",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { input ->
                            val autoPair = GoogleSheetUrlParser.parseGeotag(input)
                            if (autoPair != null && (input.contains(",") || input.contains("°"))) {
                                latText = String.format(Locale.US, "%.6f", autoPair.first)
                                lngText = String.format(Locale.US, "%.6f", autoPair.second)
                            } else {
                                latText = input
                            }
                        },
                        label = { Text("Latitude") },
                        placeholder = { Text("-6.208800") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_lat_input")
                    )
                    OutlinedTextField(
                        value = lngText,
                        onValueChange = { lngText = it },
                        label = { Text("Longitude") },
                        placeholder = { Text("106.845600") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_lng_input")
                    )
                }
                if (parsedCoordsPreview != null) {
                    val dummy = Customer(
                        id = "",
                        name = "",
                        latitude = parsedCoordsPreview.first,
                        longitude = parsedCoordsPreview.second
                    )
                    Text(
                        text = "Geotag DMS: ${dummy.geotagDmsString}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (LocationAndIntentHelper.hasLocationPermission(context)) {
                            scope.launch {
                                isFetchingGps = true
                                val loc = LocationAndIntentHelper.fetchCurrentLocation(context)
                                isFetchingGps = false
                                if (loc != null) {
                                    latText = String.format(Locale.US, "%.6f", loc.first)
                                    lngText = String.format(Locale.US, "%.6f", loc.second)
                                } else {
                                    Toast.makeText(context, "Lokasi GPS belum tersedia.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            gpsPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    enabled = !isFetchingGps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("form_gps_geotag_button")
                ) {
                    if (isFetchingGps) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mengambil GPS…")
                    } else {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ambil Geotag GPS Saat Ini")
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Keterangan tambahan") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    if (name.isBlank() && idPelanggan.isBlank()) {
                        nameError = true
                        return@Button
                    }
                    val lat = GoogleSheetUrlParser.parseCoordinate(latText)
                    val lng = GoogleSheetUrlParser.parseCoordinate(lngText)
                    val parsedGeo = if (lat != null && lng != null) {
                        GoogleSheetUrlParser.validateLatLngPair(lat, lng)
                    } else {
                        GoogleSheetUrlParser.parseGeotag(latText)
                            ?: GoogleSheetUrlParser.extractCoordsFromMapsUrl(initialCustomer?.mapsUrl)
                    }
                    val cleanIdPel = idPelanggan.trim()
                    val cleanDlpd = kategoriDlpd.trim().ifBlank { "Normal" }
                    onSave(
                        Customer(
                            id = initialCustomer?.id ?: cleanIdPel.ifBlank { "CUST-${System.currentTimeMillis()}" },
                            no = no.trim(),
                            idPelanggan = cleanIdPel,
                            name = name.trim().ifBlank { "IDPEL $cleanIdPel" },
                            address = address.trim(),
                            tarif = tarif.trim(),
                            daya = daya.trim(),
                            gardu = gardu.trim(),
                            tiang = tiang.trim(),
                            phone = initialCustomer?.phone.orEmpty(),
                            email = initialCustomer?.email.orEmpty(),
                            category = cleanDlpd,
                            kategoriDlpd = cleanDlpd,
                            subDlpd = subDlpd.trim(),
                            tanggalTerakhirDiperiksa = tanggalDiperiksa.trim(),
                            tanggalUploadTo = tanggalUploadTo.trim(),
                            terakhirDiperiksaEpm = terakhirDiperiksaEpm.trim(),
                            latitude = parsedGeo?.first,
                            longitude = parsedGeo?.second,
                            mapsUrl = initialCustomer?.mapsUrl.orEmpty(),
                            housePhotoUrl = housePhotoUrl.trim(),
                            notes = notes.trim(),
                            extraFields = initialCustomer?.extraFields.orEmpty(),
                            isGeocoded = initialCustomer?.isGeocoded ?: false,
                            inspectionStatus = initialCustomer?.inspectionStatus.orEmpty(),
                            inspectionReason = initialCustomer?.inspectionReason.orEmpty(),
                            inspectedBy = initialCustomer?.inspectedBy.orEmpty(),
                            inspectedAtMs = initialCustomer?.inspectedAtMs ?: 0L,
                            inspectionPhotoUrl = initialCustomer?.inspectionPhotoUrl.orEmpty(),
                            inspectionPhotoTimestampMs = initialCustomer?.inspectionPhotoTimestampMs ?: 0L,
                            inspectionPhotoLat = initialCustomer?.inspectionPhotoLat,
                            inspectionPhotoLng = initialCustomer?.inspectionPhotoLng,
                            gpsCorrected = initialCustomer?.gpsCorrected ?: false
                        )
                    )
                },
                modifier = Modifier.testTag("form_save_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun EmptyDatabaseStateCard(
    isAdmin: Boolean,
    onConnectClick: () -> Unit,
    onLogoutClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Image(
                painter = painterResource(id = R.drawable.img_gsheet_map_hero),
                contentDescription = "Ilustrasi koneksi peta dan database SQL online",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.TableChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isAdmin) "Database Online & SQL P2TL Siap" else "Data Pelanggan Masih Kosong",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isAdmin) {
                    "Database Online & file tetap (${com.example.data.local.CustomerDatabaseFileStore.CUSTOMER_DB_FILE_NAME}) siap digunakan. Tambah data TO, impor .CSV, atau hubungkan server Database SQL Online."
                } else {
                    "Database Online aktif, namun Admin belum mengisi atau menyinkronkan data TO P2TL."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (isAdmin) {
                Button(
                    onClick = onConnectClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("empty_connect_gsheet_button")
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Kelola Database & SQL")
                }
            } else {
                OutlinedButton(
                    onClick = onLogoutClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("empty_viewer_logout_button")
                ) {
                    Text("Ganti Akun / Masuk sebagai Admin")
                }
            }
        }
    }
}

@Composable
fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "customer_skeleton_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = -350f,
        targetValue = 1100f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceVariant
    val shimmerColors = listOf(
        baseColor.copy(alpha = 0.48f),
        baseColor.copy(alpha = 0.92f),
        baseColor.copy(alpha = 0.48f)
    )
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(x = translateAnim, y = 0f),
        end = Offset(x = translateAnim + 320f, y = 260f)
    )
}

@Composable
fun LargeDatasetProgressBanner(
    title: String,
    subtitle: String,
    progressFraction: Float?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("customer_list_progress_banner")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (progressFraction != null) {
                    val pct = (progressFraction.coerceIn(0f, 1f) * 100).toInt()
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )
            } else {
                LinearProgressIndicator(
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
        }
    }
}

@Composable
fun CustomerCardSkeleton(
    brush: Brush,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(brush)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(brush)
                        )
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(50))
                                .background(brush)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(brush)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .width(110.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .width(74.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(brush)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(brush)
                )
            }
        }
    }
}

enum class SyncBadgeLevel {
    SYNCED_SQL,
    SYNCED_CLOUD,
    SYNCING,
    NEEDS_SYNC,
    ERROR,
    OFFLINE
}

fun resolveSyncBadgeLevel(uiState: CustomerUiState): SyncBadgeLevel {
    val isSyncing = uiState.syncState is SyncUiState.Loading ||
        uiState.isLoadingLargeDataset ||
        uiState.isInitialCustomersLoading ||
        uiState.isSavingMutation
    if (isSyncing) return SyncBadgeLevel.SYNCING
    if (!uiState.isNetworkOnline) return SyncBadgeLevel.OFFLINE
    if (uiState.pendingUploadCount > 0) return SyncBadgeLevel.NEEDS_SYNC
    if (uiState.syncState is SyncUiState.Error) return SyncBadgeLevel.ERROR
    if (uiState.sqlConfig.isConfigured) {
        val hasError = uiState.sqlConfig.lastStatusMessage.startsWith("Error:", ignoreCase = true)
        val hasSyncedBefore = uiState.sqlConfig.lastSyncEpochMs > 0L
        val countMatches = uiState.sqlConfig.sqlCustomersCount == uiState.allCustomers.size
        return if (!hasError && hasSyncedBefore && countMatches) {
            SyncBadgeLevel.SYNCED_SQL
        } else {
            SyncBadgeLevel.NEEDS_SYNC
        }
    }
    return SyncBadgeLevel.SYNCED_CLOUD
}

@Composable
fun TopBarSyncStatusIndicator(
    uiState: CustomerUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val level = remember(
        uiState.syncState,
        uiState.isLoadingLargeDataset,
        uiState.isInitialCustomersLoading,
        uiState.isSavingMutation,
        uiState.isNetworkOnline,
        uiState.pendingUploadCount,
        uiState.sqlConfig,
        uiState.allCustomers.size
    ) {
        resolveSyncBadgeLevel(uiState)
    }

    val pulseTransition = rememberInfiniteTransition(label = "sync_dot_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sync_dot_alpha"
    )

    val dotColor: Color
    val containerColor: Color
    val textColor: Color
    val labelText: String
    when (level) {
        SyncBadgeLevel.SYNCED_SQL -> {
            dotColor = Color(0xFF16A34A)
            containerColor = Color(0xFF16A34A).copy(alpha = 0.12f)
            textColor = Color(0xFF15803D)
            labelText = "SQL Tersinkron"
        }
        SyncBadgeLevel.SYNCED_CLOUD -> {
            dotColor = Color(0xFF16A34A)
            containerColor = Color(0xFF16A34A).copy(alpha = 0.12f)
            textColor = Color(0xFF15803D)
            labelText = "Online"
        }
        SyncBadgeLevel.SYNCING -> {
            dotColor = Color(0xFFF59E0B)
            containerColor = Color(0xFFF59E0B).copy(alpha = 0.16f)
            textColor = Color(0xFFB45309)
            labelText = "Sinkronisasi…"
        }
        SyncBadgeLevel.NEEDS_SYNC -> {
            dotColor = Color(0xFFF59E0B)
            containerColor = Color(0xFFF59E0B).copy(alpha = 0.15f)
            textColor = Color(0xFFB45309)
            labelText = if (uiState.pendingUploadCount > 0) {
                "Antre (${uiState.pendingUploadCount})"
            } else {
                "Perlu Sinkron"
            }
        }
        SyncBadgeLevel.ERROR -> {
            dotColor = Color(0xFFDC2626)
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
            textColor = MaterialTheme.colorScheme.onErrorContainer
            labelText = "Sinkron Gagal"
        }
        SyncBadgeLevel.OFFLINE -> {
            dotColor = Color(0xFFDC2626)
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
            textColor = MaterialTheme.colorScheme.onErrorContainer
            labelText = if (uiState.pendingUploadCount > 0) {
                "Offline (${uiState.pendingUploadCount})"
            } else {
                "Offline"
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("top_bar_sync_status_indicator")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            dotColor.copy(
                                alpha = if (level == SyncBadgeLevel.SYNCING) pulseAlpha * 0.45f else 0.24f
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            dotColor.copy(
                                alpha = if (level == SyncBadgeLevel.SYNCING) pulseAlpha else 1f
                            )
                        )
                )
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SyncStatusDetailDialog(
    uiState: CustomerUiState,
    onSyncSqlNow: () -> Unit,
    onRefreshCloudNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val level = resolveSyncBadgeLevel(uiState)
    val statusHeadline = when (level) {
        SyncBadgeLevel.SYNCED_SQL -> "Cache Lokal Tersinkron dengan SQL"
        SyncBadgeLevel.SYNCED_CLOUD -> "Online & Tersinkron (Cloud)"
        SyncBadgeLevel.SYNCING -> "Sedang Menyinkronkan Data…"
        SyncBadgeLevel.NEEDS_SYNC -> "Cache Lokal Belum Tersinkron ke SQL"
        SyncBadgeLevel.ERROR -> "Sinkronisasi Terakhir Gagal"
        SyncBadgeLevel.OFFLINE -> "Perangkat Sedang Offline"
    }
    val dotColor = when (level) {
        SyncBadgeLevel.SYNCED_SQL, SyncBadgeLevel.SYNCED_CLOUD -> Color(0xFF16A34A)
        SyncBadgeLevel.SYNCING, SyncBadgeLevel.NEEDS_SYNC -> Color(0xFFF59E0B)
        SyncBadgeLevel.ERROR, SyncBadgeLevel.OFFLINE -> Color(0xFFDC2626)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = "Status Sinkronisasi",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = statusHeadline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SyncMetaRow(
                    label = "Jaringan",
                    value = if (uiState.isNetworkOnline) "Online" else "Offline"
                )
                SyncMetaRow(
                    label = "Cache Lokal",
                    value = "${uiState.allCustomers.size} data TO"
                )
                SyncMetaRow(
                    label = "Antrean Upload Turso",
                    value = if (uiState.pendingUploadCount > 0) {
                        "${uiState.pendingUploadCount} data menunggu upload"
                    } else {
                        "Semua terunggah"
                    }
                )
                if (!uiState.pendingSyncError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Kendala upload antrean: ${uiState.pendingSyncError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (uiState.sqlConfig.isConfigured) {
                    SyncMetaRow(
                        label = "Backend SQL",
                        value = "${uiState.sqlConfig.sqlCustomersCount} TO • ${uiState.sqlConfig.sqlAdminsCount} Admin • ${uiState.sqlConfig.sqlUsersCount} User"
                    )
                    SyncMetaRow(
                        label = "Terakhir Sinkron SQL",
                        value = if (uiState.sqlConfig.lastSyncEpochMs > 0L) {
                            LocationAndIntentHelper.formatTimestamp(uiState.sqlConfig.lastSyncEpochMs)
                        } else {
                            "Belum pernah disinkronkan"
                        }
                    )
                    if (uiState.sqlConfig.lastStatusMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.sqlConfig.lastStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Endpoint / Auth Token SQL Online belum aktif di perangkat ini. Buka tab SQL DB (Admin) untuk menghubungkan database Turso agar antrean otomatis terunggah.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            val isSyncing = level == SyncBadgeLevel.SYNCING
            Button(
                onClick = {
                    if (uiState.pendingUploadCount > 0) {
                        onRefreshCloudNow()
                    } else if (uiState.isAdmin && uiState.sqlConfig.isConfigured) {
                        onSyncSqlNow()
                    } else {
                        onRefreshCloudNow()
                    }
                    onDismiss()
                },
                enabled = uiState.isNetworkOnline && !isSyncing
            ) {
                Text(
                    when {
                        uiState.pendingUploadCount > 0 -> "Upload & Sinkron (${uiState.pendingUploadCount})"
                        uiState.isAdmin && uiState.sqlConfig.isConfigured -> "Sinkron SQL Sekarang"
                        else -> "Segarkan & Sinkron"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

@Composable
private fun SyncMetaRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}


