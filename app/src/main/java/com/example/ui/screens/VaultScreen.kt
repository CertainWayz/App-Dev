package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.SyncedList
import com.example.data.model.UiState
import com.example.data.model.VaultCategory
import com.example.data.model.VaultItem
import com.example.data.model.VaultSiteTarget
import com.example.ui.theme.EmeraldSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

private data class PickedFileMeta(
    val title: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val inlinePreview: String?,
)

@Composable
fun VaultScreen(
    vaultState: UiState<SyncedList<VaultItem>>,
    isOnline: Boolean,
    onAddVaultItem: (
        title: String,
        siteTarget: VaultSiteTarget,
        category: VaultCategory,
        mimeType: String,
        sizeBytes: Long,
        checksumSha256: String,
        notes: String,
        inlinePreview: String?,
        encryptedFlag: Boolean,
    ) -> Unit,
    onToggleLock: (VaultItem) -> Unit,
    onDeleteItem: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedSiteFilter by remember { mutableStateOf<VaultSiteTarget?>(null) }
    var pendingFileMeta by remember { mutableStateOf<PickedFileMeta?>(null) }
    var showCreateNoteDialog by remember { mutableStateOf(false) }
    var inspectingItem by remember { mutableStateOf<VaultItem?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    pendingFileMeta = inspectUriMetadata(context, uri)
                }
            }
        },
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    pendingFileMeta = inspectUriMetadata(context, uri)
                }
            }
        },
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Secure Cloud Vault",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "Verified asset & config sync for your sites",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SyncStatusBadge(
                        isOnline = isOnline,
                        hasPendingWrites = (vaultState as? UiState.Success)?.data?.hasPendingWrites == true,
                    )
                }

                // Zero-permission Pickers + Synced Note Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("vault_pick_photo_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Photo", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            documentPickerLauncher.launch(
                                arrayOf("text/*", "application/json", "application/pdf", "*/*")
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("vault_pick_doc_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Document", maxLines = 1)
                    }

                    Button(
                        onClick = { showCreateNoteDialog = true },
                        modifier = Modifier.weight(1f).testTag("vault_add_note_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Note", maxLines = 1)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedSiteFilter == null,
                            onClick = { selectedSiteFilter = null },
                            label = { Text("All Targets") },
                        )
                    }
                    items(VaultSiteTarget.entries) { target ->
                        FilterChip(
                            selected = selectedSiteFilter == target,
                            onClick = { selectedSiteFilter = target },
                            label = { Text(target.label) },
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (vaultState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = vaultState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is UiState.Success -> {
                    val items = vaultState.data.items.filter { item ->
                        selectedSiteFilter == null || item.siteTargetEnum() == selectedSiteFilter
                    }
                    if (items.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_vault),
                                contentDescription = "Secure cloud vault illustration",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth(0.8f)
                                    .height(180.dp)
                                    .clip(MaterialTheme.shapes.large),
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Text(
                                text = stringResource(R.string.vault_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.vault_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(items, key = { it.id }) { item ->
                                VaultItemCard(
                                    item = item,
                                    onInspect = { inspectingItem = item },
                                    onToggleLock = { onToggleLock(item) },
                                    onDelete = { onDeleteItem(item.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingFileMeta?.let { meta ->
        SaveVaultDialog(
            initialTitle = meta.title,
            mimeType = meta.mimeType,
            sizeBytes = meta.sizeBytes,
            sha256 = meta.sha256,
            initialPreview = meta.inlinePreview,
            allowEditingPreview = false,
            onDismiss = { pendingFileMeta = null },
            onSave = { title, target, category, notes, preview, locked ->
                onAddVaultItem(
                    title,
                    target,
                    category,
                    meta.mimeType,
                    meta.sizeBytes,
                    meta.sha256,
                    notes,
                    preview,
                    locked,
                )
                pendingFileMeta = null
            },
        )
    }

    if (showCreateNoteDialog) {
        SaveVaultDialog(
            initialTitle = "site-config.json",
            mimeType = "text/plain",
            sizeBytes = 0L,
            sha256 = "",
            initialPreview = "",
            allowEditingPreview = true,
            onDismiss = { showCreateNoteDialog = false },
            onSave = { title, target, category, notes, preview, locked ->
                val contentBytes = (preview ?: "").toByteArray(Charsets.UTF_8)
                val sha = sha256Hex(contentBytes)
                onAddVaultItem(
                    title,
                    target,
                    category,
                    "text/plain",
                    contentBytes.size.toLong(),
                    sha,
                    notes,
                    preview,
                    locked,
                )
                showCreateNoteDialog = false
            },
        )
    }

    inspectingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { inspectingItem = null },
            title = { Text(item.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Target: ${item.siteTargetEnum().label} • ${item.categoryEnum().label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = "MIME: ${item.mimeType} (${formatSize(item.sizeBytes)})",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (item.checksumSha256.isNotBlank()) {
                        Text(
                            text = "SHA-256: ${item.checksumSha256.take(32)}...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (item.notes.isNotBlank()) {
                        Text(
                            text = item.notes,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!item.inlinePreview.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = item.inlinePreview.take(800),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingItem = null }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun VaultItemCard(
    item: VaultItem,
    onInspect: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
) {
    val categoryIcon = when (item.categoryEnum()) {
        VaultCategory.MEDIA -> Icons.Rounded.Image
        VaultCategory.DOCUMENT -> Icons.Rounded.Description
        VaultCategory.CONFIG -> Icons.Rounded.SettingsApplications
        VaultCategory.BACKUP -> Icons.Rounded.Backup
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.siteTargetEnum().label} • ${formatSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                if (item.notes.isNotBlank()) {
                    Text(
                        text = item.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onToggleLock) {
                Icon(
                    imageVector = if (item.encryptedFlag) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = if (item.encryptedFlag) "Protected" else "Unlocked",
                    tint = if (item.encryptedFlag) EmeraldSync else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete vault item",
                )
            }
        }
    }
}

@Composable
private fun SaveVaultDialog(
    initialTitle: String,
    mimeType: String,
    sizeBytes: Long,
    sha256: String,
    initialPreview: String?,
    allowEditingPreview: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        target: VaultSiteTarget,
        category: VaultCategory,
        notes: String,
        preview: String?,
        locked: Boolean,
    ) -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var target by remember { mutableStateOf(VaultSiteTarget.MAIN_SITE) }
    var category by remember {
        mutableStateOf(
            if (mimeType.startsWith("image/")) VaultCategory.MEDIA else VaultCategory.DOCUMENT
        )
    }
    var notes by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf(initialPreview ?: "") }
    var locked by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync to Cloud Vault") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(160) },
                    label = { Text("Asset Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_title_input"),
                )
                if (sizeBytes > 0L) {
                    Text(
                        text = "$mimeType • ${formatSize(sizeBytes)} • SHA256 ${sha256.take(12)}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VaultSiteTarget.entries) { entry ->
                        FilterChip(
                            selected = target == entry,
                            onClick = { target = entry },
                            label = { Text(entry.label) },
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VaultCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                        )
                    }
                }
                if (allowEditingPreview) {
                    OutlinedTextField(
                        value = preview,
                        onValueChange = { preview = it.take(8192) },
                        label = { Text("Synced Content / Config Snippet") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("vault_content_input"),
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(1000) },
                    label = { Text("Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                FilterChip(
                    selected = locked,
                    onClick = { locked = !locked },
                    leadingIcon = {
                        Icon(
                            imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(if (locked) "Protected Record" else "Standard Record") },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        title,
                        target,
                        category,
                        notes,
                        preview.ifBlank { null },
                        locked,
                    )
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("vault_save_confirm_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private suspend fun inspectUriMetadata(context: Context, uri: Uri): PickedFileMeta =
    withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val mime = cr.getType(uri) ?: "application/octet-stream"
        var displayName = "asset_${System.currentTimeMillis()}"
        var size = 0L

        cr.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var computedSize = 0L
        val previewBuilder = StringBuilder()
        val isTextLike = mime.startsWith("text/") || mime == "application/json"

        cr.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(8192)
            var read: Int
            while (stream.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
                computedSize += read
                if (isTextLike && previewBuilder.length < 4096) {
                    previewBuilder.append(String(buffer, 0, read, Charsets.UTF_8))
                }
            }
        }

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        PickedFileMeta(
            title = displayName.take(160),
            mimeType = mime.take(120),
            sizeBytes = if (size > 0) size else computedSize,
            sha256 = shaHex,
            inlinePreview = previewBuilder.toString().takeIf { it.isNotBlank() }?.take(4096),
        )
    }

private fun sha256Hex(bytes: ByteArray): String {
    return MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}
