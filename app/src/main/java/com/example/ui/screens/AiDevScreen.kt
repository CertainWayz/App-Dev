package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SaveAlt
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.MessageChannel
import com.example.data.model.MessagePriority
import com.example.data.model.VaultCategory
import com.example.data.model.VaultSiteTarget
import com.example.viewmodel.AiDevUiState
import com.example.viewmodel.AiDevViewModel
import com.example.viewmodel.DevTargetSite
import com.example.viewmodel.DevTaskPreset
import java.security.MessageDigest

@Composable
fun AiDevScreen(
    isOnline: Boolean,
    onSaveToVault: (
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
    onShareToMessages: (MessageChannel, String, MessagePriority) -> Unit,
    onOpenBigQuery: () -> Unit,
    onShowFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val aiViewModel: AiDevViewModel = viewModel()
    val uiState by aiViewModel.uiState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    var selectedTarget by remember { mutableStateOf(DevTargetSite.MAIN_SITE) }
    var selectedPreset by remember { mutableStateOf(DevTaskPreset.WEB_WIDGET) }
    var promptText by remember { mutableStateOf(DevTaskPreset.WEB_WIDGET.defaultPrompt) }
    var useLightweightOnly by remember { mutableStateOf(true) }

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
                            text = "AI Dev Studio",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "Generate & debug code for your sites",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = false,
                            onClick = onOpenBigQuery,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Analytics,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("BigQuery") },
                            modifier = Modifier.testTag("open_bigquery_from_ai_button"),
                        )
                        FilterChip(
                            selected = useLightweightOnly,
                            onClick = { useLightweightOnly = !useLightweightOnly },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(if (useLightweightOnly) "Eco Fast" else "Deep Mode")
                            },
                            modifier = Modifier.testTag("ai_eco_mode_chip"),
                        )
                    }
                }

                // Target Site Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DevTargetSite.entries) { site ->
                        FilterChip(
                            selected = selectedTarget == site,
                            onClick = { selectedTarget = site },
                            label = { Text(site.label) },
                        )
                    }
                }

                // Task Presets
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DevTaskPreset.entries) { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = {
                                selectedPreset = preset
                                promptText = preset.defaultPrompt
                            },
                            label = { Text(preset.label) },
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it.take(4000) },
                label = { Text("Describe what to build or debug") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_dev_prompt_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        aiViewModel.generateDevOutput(
                            targetSite = selectedTarget,
                            preset = selectedPreset,
                            userPrompt = promptText,
                            useLightweightOnly = useLightweightOnly,
                        )
                    },
                    enabled = isOnline && promptText.isNotBlank() && uiState !is AiDevUiState.Loading,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ai_generate_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isOnline) "Generate Code / Draft" else "Offline (Requires Network)")
                }

                if (uiState !is AiDevUiState.Idle) {
                    IconButton(
                        onClick = { aiViewModel.clearOutput() },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear output")
                    }
                }
            }

            when (val state = uiState) {
                is AiDevUiState.Idle -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Ready to assist",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Choose a preset or enter a custom coding prompt for walkerentnet.com or walkerentnet.blog. Generated code streams live and can be saved directly to your Cloud Vault.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                is AiDevUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Generating response...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                is AiDevUiState.Streaming -> {
                    OutputCard(
                        title = "Streaming output...",
                        content = state.text,
                        actionsEnabled = false,
                        onCopy = {},
                        onSaveVault = {},
                        onShareMessage = {},
                    )
                }
                is AiDevUiState.Success -> {
                    OutputCard(
                        title = state.suggestedTitle,
                        content = state.text,
                        actionsEnabled = true,
                        onCopy = {
                            clipboard.setText(AnnotatedString(state.text))
                            onShowFeedback("Copied output to clipboard")
                        },
                        onSaveVault = {
                            val bytes = state.text.toByteArray(Charsets.UTF_8)
                            val sha = MessageDigest.getInstance("SHA-256")
                                .digest(bytes)
                                .joinToString("") { "%02x".format(it) }
                            val target = when (state.targetSite) {
                                DevTargetSite.MAIN_SITE -> VaultSiteTarget.MAIN_SITE
                                DevTargetSite.BLOG_SITE -> VaultSiteTarget.BLOG_SITE
                                DevTargetSite.ANDROID_APP -> VaultSiteTarget.SHARED
                            }
                            onSaveToVault(
                                state.suggestedTitle,
                                target,
                                if (state.suggestedTitle.endsWith(".json")) VaultCategory.CONFIG else VaultCategory.DOCUMENT,
                                "text/plain",
                                bytes.size.toLong(),
                                sha,
                                "Generated by AI Dev Studio for ${state.targetSite.label}",
                                state.text,
                                true,
                            )
                        },
                        onShareMessage = {
                            val channel = when (state.targetSite) {
                                DevTargetSite.MAIN_SITE -> MessageChannel.MAIN_SITE
                                DevTargetSite.BLOG_SITE -> MessageChannel.BLOG_SITE
                                DevTargetSite.ANDROID_APP -> MessageChannel.GENERAL
                            }
                            onShareToMessages(
                                channel,
                                "[AI Dev Studio] ${state.suggestedTitle}:\n${state.text.take(1500)}",
                                MessagePriority.NORMAL,
                            )
                        },
                    )
                }
                is AiDevUiState.Error -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        ),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputCard(
    title: String,
    content: String,
    actionsEnabled: Boolean,
    onCopy: () -> Unit,
    onSaveVault: () -> Unit,
    onShareMessage: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                if (actionsEnabled) {
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy code",
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = MaterialTheme.shapes.medium,
            ) {
                SelectionContainer {
                    Text(
                        text = content,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
            }

            if (actionsEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onSaveVault,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).testTag("ai_save_to_vault_button"),
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to Vault", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShareMessage,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).testTag("ai_share_message_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Post Note", maxLines = 1)
                    }
                }
            }
        }
    }
}
