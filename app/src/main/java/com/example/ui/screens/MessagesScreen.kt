package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PriorityHigh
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MessageChannel
import com.example.data.model.MessagePriority
import com.example.data.model.SyncedList
import com.example.data.model.SyncedMessage
import com.example.data.model.UiState
import com.example.notifications.MessageNotificationHelper
import com.example.ui.theme.RoseUrgent
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun MessagesScreen(
    messagesState: UiState<SyncedList<SyncedMessage>>,
    isOnline: Boolean,
    onSendMessage: (MessageChannel, String, MessagePriority, String?, Boolean) -> Unit,
    onToggleRead: (SyncedMessage, Boolean) -> Unit,
    onDeleteMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var hasNotifPermission by remember {
        mutableStateOf(MessageNotificationHelper.hasNotificationPermission(context))
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasNotifPermission = granted },
    )

    var selectedChannelFilter by remember { mutableStateOf<MessageChannel?>(null) }
    var composeChannel by remember { mutableStateOf(MessageChannel.MAIN_SITE) }
    var composePriority by remember { mutableStateOf(MessagePriority.NORMAL) }
    var draftBody by remember { mutableStateOf("") }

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
                            text = "Synced Messages",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "Real-time dispatches & offline queue",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                onSendMessage(
                                    MessageChannel.BLOG_SITE,
                                    "Instant alert check: New update synced from walkerentnet.blog.",
                                    MessagePriority.URGENT,
                                    "WalkerEntNet Alert",
                                    true,
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("test_alert_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Alert", style = MaterialTheme.typography.labelMedium)
                        }
                        SyncStatusBadge(
                            isOnline = isOnline,
                            hasPendingWrites = (messagesState as? UiState.Success)?.data?.hasPendingWrites == true,
                        )
                    }
                }

                // Channel Filter Row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedChannelFilter == null,
                            onClick = { selectedChannelFilter = null },
                            label = { Text("All Channels") },
                        )
                    }
                    items(MessageChannel.entries) { channel ->
                        FilterChip(
                            selected = selectedChannelFilter == channel,
                            onClick = { selectedChannelFilter = channel },
                            label = { Text(channel.label) },
                        )
                    }
                }
            }
        }

        // Notification Permission Banner for Android 13+
        AnimatedVisibility(visible = !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsNone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.notifications_banner_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.notifications_banner_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        modifier = Modifier.testTag("enable_notifications_button"),
                    ) {
                        Text(stringResource(R.string.notifications_enable_cta))
                    }
                }
            }
        }

        // Messages Feed
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (messagesState) {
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
                            text = messagesState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is UiState.Success -> {
                    val filtered = messagesState.data.items.filter { msg ->
                        selectedChannelFilter == null || msg.channelEnum() == selectedChannelFilter
                    }
                    if (filtered.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No messages in this channel",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Send a synced note below or tap Test Alert to trigger an instant notification.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filtered, key = { it.id }) { msg ->
                                MessageCard(
                                    message = msg,
                                    onToggleRead = { onToggleRead(msg, !msg.readFlag) },
                                    onDelete = { onDeleteMessage(msg.id) },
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
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MessageChannel.entries.forEach { channel ->
                        FilterChip(
                            selected = composeChannel == channel,
                            onClick = { composeChannel = channel },
                            label = {
                                Text(
                                    text = when (channel) {
                                        MessageChannel.MAIN_SITE -> ".com"
                                        MessageChannel.BLOG_SITE -> ".blog"
                                        MessageChannel.GENERAL -> "General"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    FilterChip(
                        selected = composePriority == MessagePriority.URGENT,
                        onClick = {
                            composePriority = if (composePriority == MessagePriority.URGENT) {
                                MessagePriority.NORMAL
                            } else {
                                MessagePriority.URGENT
                            }
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PriorityHigh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text("Urgent") },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draftBody,
                        onValueChange = { draftBody = it.take(2000) },
                        placeholder = { Text("Write a synced dispatch or note...") },
                        maxLines = 3,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("message_composer_input"),
                    )
                    Button(
                        onClick = {
                            if (draftBody.isNotBlank()) {
                                onSendMessage(
                                    composeChannel,
                                    draftBody,
                                    composePriority,
                                    null,
                                    false,
                                )
                                draftBody = ""
                            }
                        },
                        enabled = draftBody.isNotBlank(),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("send_message_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(
    message: SyncedMessage,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
) {
    val isUrgent = message.priorityEnum() == MessagePriority.URGENT
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timestampText = remember(message.createdAt) {
        message.createdAt?.toDate()?.let { formatter.format(it) } ?: "Syncing..."
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (!message.readFlag) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        shape = MaterialTheme.shapes.medium,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        color = if (isUrgent) {
                            RoseUrgent.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (isUrgent) "URGENT • ${message.channelEnum().label}" else message.channelEnum().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUrgent) RoseUrgent else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = timestampText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = message.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleRead) {
                    Icon(
                        imageVector = if (message.readFlag) Icons.Rounded.MarkEmailRead else Icons.Rounded.MarkEmailUnread,
                        contentDescription = if (message.readFlag) "Mark unread" else "Mark read",
                        tint = if (message.readFlag) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete message",
                    )
                }
            }
        }
    }
}
