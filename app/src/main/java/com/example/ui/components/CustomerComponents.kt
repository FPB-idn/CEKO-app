package com.example.ui.components

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.gsheet.GoogleSheetUrlParser
import com.example.model.Customer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusActiveColor
import com.example.ui.theme.StatusProspectColor
import com.example.ui.theme.StatusVipColor
import com.example.ui.theme.WhatsAppGreen
import com.example.util.ImageStorageHelper
import com.example.util.LocationAndIntentHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
fun HousePhotoPreviewBox(
    housePhotoUrl: String,
    customerName: String,
    modifier: Modifier = Modifier,
    showZoomHint: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val model = remember(housePhotoUrl) {
        ImageStorageHelper.resolveDisplayImageModel(housePhotoUrl)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.let { m ->
            if (onClick != null && model != null) m.clickable(onClick = onClick) else m
        }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = "Foto rumah lokasi $customerName",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (showZoomHint) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.55f),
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
                                text = "Perbesar Foto",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dlpdCategory = customer.effectiveDlpdCategory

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = customer.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        CategoryBadge(dlpdCategory)
                    }
                    if (customer.idPelanggan.isNotBlank() || customer.tarifDayaSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        val idLine = buildString {
                            if (customer.idPelanggan.isNotBlank()) {
                                append("IDPEL: ${customer.idPelanggan}")
                            }
                            if (customer.tarifDayaSummary.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append(customer.tarifDayaSummary)
                            }
                        }
                        Text(
                            text = idLine,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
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
                if (customer.housePhotoUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    HousePhotoPreviewBox(
                        housePhotoUrl = customer.housePhotoUrl,
                        customerName = customer.name,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (customer.garduTiangSummary.isNotBlank()) {
                    InfoPillChip(text = customer.garduTiangSummary)
                }
                if (customer.merekKwh.isNotBlank() || customer.nomorKwh.isNotBlank()) {
                    val kwhText = listOf(customer.merekKwh, customer.nomorKwh)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    InfoPillChip(text = "KWH: $kwhText", isMono = true)
                }
                if (customer.subDlpd.isNotBlank()) {
                    InfoPillChip(text = "Sub DLPD: ${customer.subDlpd}")
                }
                if (customer.tanggalTerakhirDiperiksa.isNotBlank()) {
                    InfoPillChip(text = "Periksa: ${customer.tanggalTerakhirDiperiksa}")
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

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (customer.hasValidCoordinates) {
                        FilledTonalButton(
                            onClick = onViewOnMap,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("card_map_button_${customer.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Map,
                                contentDescription = "Lihat di Peta",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Peta", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedButton(
                        onClick = onNavigate,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("card_nav_button_${customer.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Directions,
                            contentDescription = "Navigasi Google Maps",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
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
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showZoomPhoto by remember { mutableStateOf(false) }
    val dlpdCategory = customer.effectiveDlpdCategory

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CustomerAvatar(
                    name = customer.name,
                    category = dlpdCategory,
                    size = 56.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = customer.name,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (customer.idPelanggan.isNotBlank() || customer.no.isNotBlank()) {
                        Text(
                            text = listOfNotNull(
                                customer.no.takeIf { it.isNotBlank() }?.let { "No. $it" },
                                customer.idPelanggan.takeIf { it.isNotBlank() }?.let { "IDPEL: $it" }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        if (customer.isGeocoded) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "Geocoded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup detail")
                }
            }

            // Location Photo Banner (Foto lokasi)
            Spacer(modifier = Modifier.height(16.dp))
            if (customer.housePhotoUrl.isNotBlank()) {
                HousePhotoPreviewBox(
                    housePhotoUrl = customer.housePhotoUrl,
                    customerName = customer.name,
                    showZoomHint = true,
                    onClick = { showZoomPhoto = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Foto lokasi belum ditambahkan oleh Admin",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isAdmin) {
                            TextButton(onClick = onEdit) {
                                Text("Isi Foto")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Action Grid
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
                Spacer(modifier = Modifier.height(8.dp))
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

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(14.dp))

            // Structured Customer & Technical Info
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
            }

            DetailInfoRow(
                icon = Icons.Rounded.LocationOn,
                label = "Alamat",
                value = customer.address.ifBlank { "Belum tercantum di database" }
            )

            if (customer.tarifDayaSummary.isNotBlank() || customer.garduTiangSummary.isNotBlank()) {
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

            if (customer.merekKwh.isNotBlank() || customer.nomorKwh.isNotBlank()) {
                DetailInfoRow(
                    icon = Icons.Rounded.Speed,
                    label = "Meter KWH (MEREKKWH / NOMORKWH)",
                    value = listOfNotNull(
                        customer.merekKwh.takeIf { it.isNotBlank() }?.let { "Merek: $it" },
                        customer.nomorKwh.takeIf { it.isNotBlank() }?.let { "No. KWH: $it" }
                    ).joinToString("\n"),
                    isMono = true,
                    onCopy = customer.nomorKwh.takeIf { it.isNotBlank() }?.let { noKwh ->
                        { LocationAndIntentHelper.copyToClipboard(context, "Nomor KWH", noKwh) }
                    }
                )
            }

            DetailInfoRow(
                icon = Icons.Rounded.Assignment,
                label = "Kategori DLPD & Sub DLPD",
                value = buildString {
                    append(dlpdCategory)
                    if (customer.subDlpd.isNotBlank()) append(" — ${customer.subDlpd}")
                }
            )

            if (customer.tanggalTerakhirDiperiksa.isNotBlank()) {
                DetailInfoRow(
                    icon = Icons.Rounded.CalendarToday,
                    label = "Tanggal Terakhir Diperiksa",
                    value = customer.tanggalTerakhirDiperiksa,
                    isMono = true
                )
            }

            if (customer.hasValidCoordinates) {
                DetailInfoRow(
                    icon = Icons.Rounded.MyLocation,
                    label = "Geotagging (Latitude, Longitude)",
                    value = "${customer.geotagString}\n${customer.geotagDmsString}",
                    isMono = true,
                    onCopy = {
                        LocationAndIntentHelper.copyToClipboard(context, "Geotag", customer.geotagString)
                    }
                )
            }

            if (customer.notes.isNotBlank()) {
                DetailInfoRow(
                    icon = Icons.AutoMirrored.Rounded.Notes,
                    label = "Keterangan Tambahan",
                    value = customer.notes
                )
            }

            if (customer.phone.isNotBlank()) {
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
                DetailInfoRow(
                    icon = Icons.Rounded.Email,
                    label = "Email",
                    value = customer.email,
                    onCopy = {
                        LocationAndIntentHelper.copyToClipboard(context, "Email", customer.email)
                    }
                )
            }

            if (customer.extraFields.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Kolom Tambahan dari Sheet",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        customer.extraFields.forEach { (key, value) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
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
                Spacer(modifier = Modifier.height(20.dp))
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

    if (showZoomPhoto && customer.housePhotoUrl.isNotBlank()) {
        FullScreenPhotoDialog(
            imagePathOrUrl = customer.housePhotoUrl,
            title = "Foto Lokasi • ${customer.name}",
            onDismiss = { showZoomPhoto = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Hapus Pelanggan?") },
            text = { Text("Data ${customer.name} akan dihapus dari database spreadsheet.") },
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
    var merekKwh by remember { mutableStateOf(initialCustomer?.merekKwh.orEmpty()) }
    var nomorKwh by remember { mutableStateOf(initialCustomer?.nomorKwh.orEmpty()) }
    var kategoriDlpd by remember {
        mutableStateOf(initialCustomer?.effectiveDlpdCategory.orEmpty().ifBlank { "Normal" })
    }
    var subDlpd by remember { mutableStateOf(initialCustomer?.subDlpd.orEmpty()) }
    var tanggalDiperiksa by remember { mutableStateOf(initialCustomer?.tanggalTerakhirDiperiksa.orEmpty()) }
    var notes by remember { mutableStateOf(initialCustomer?.notes.orEmpty()) }
    var nameError by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }

    val parsedCoordsPreview = remember(latText, lngText) {
        val lat = GoogleSheetUrlParser.parseCoordinate(latText)
        val lng = GoogleSheetUrlParser.parseCoordinate(lngText)
        if (lat != null && lng != null) {
            GoogleSheetUrlParser.validateLatLngPair(lat, lng)
        } else {
            GoogleSheetUrlParser.parseGeotag(latText)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("form_pick_house_photo_button")
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (housePhotoUrl.isBlank()) "Pilih Foto Lokasi" else "Ganti Foto")
                    }
                    if (housePhotoUrl.isNotBlank()) {
                        TextButton(
                            onClick = { housePhotoUrl = "" },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Hapus Foto")
                        }
                    }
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

                // Merek KWH & Nomor KWH
                Text(
                    text = "Meter KWH",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = merekKwh,
                        onValueChange = { merekKwh = it },
                        label = { Text("MEREKKWH") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = nomorKwh,
                        onValueChange = { nomorKwh = it },
                        label = { Text("NOMORKWH") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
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
                            merekKwh = merekKwh.trim(),
                            nomorKwh = nomorKwh.trim(),
                            kategoriDlpd = cleanDlpd,
                            subDlpd = subDlpd.trim(),
                            tanggalTerakhirDiperiksa = tanggalDiperiksa.trim(),
                            latitude = parsedGeo?.first,
                            longitude = parsedGeo?.second,
                            mapsUrl = initialCustomer?.mapsUrl.orEmpty(),
                            housePhotoUrl = housePhotoUrl.trim(),
                            notes = notes.trim(),
                            extraFields = initialCustomer?.extraFields.orEmpty()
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
