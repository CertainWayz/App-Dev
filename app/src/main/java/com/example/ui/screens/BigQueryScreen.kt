package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.bigquery.BigQueryAuthState
import com.example.bigquery.BigQueryOAuthHelper
import com.example.bigquery.BigQueryQueryResult
import com.example.bigquery.BigQueryQueryUiState
import com.example.data.model.VaultCategory
import com.example.data.model.VaultSiteTarget
import com.example.ui.theme.EmeraldSync
import com.example.viewmodel.BigQueryViewModel
import kotlinx.coroutines.launch
import java.security.MessageDigest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BigQueryScreen(
    isOnline: Boolean,
    onBack: () -> Unit,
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
    onShowFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bqViewModel: BigQueryViewModel = viewModel()

    val authState by bqViewModel.authState.collectAsStateWithLifecycle()
    val projects by bqViewModel.projects.collectAsStateWithLifecycle()
    val selectedProjectId by bqViewModel.selectedProjectId.collectAsStateWithLifecycle()
    val datasets by bqViewModel.datasets.collectAsStateWithLifecycle()
    val selectedDatasetId by bqViewModel.selectedDatasetId.collectAsStateWithLifecycle()
    val tables by bqViewModel.tables.collectAsStateWithLifecycle()
    val isLoadingMetadata by bqViewModel.isLoadingMetadata.collectAsStateWithLifecycle()
    val metadataNote by bqViewModel.metadataNote.collectAsStateWithLifecycle()
    val sqlQuery by bqViewModel.sqlQuery.collectAsStateWithLifecycle()
    val queryState by bqViewModel.queryState.collectAsStateWithLifecycle()

    val resolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        BigQueryOAuthHelper.extractTokenFromIntent(
            context = context,
            resultCode = activityResult.resultCode,
            data = activityResult.data,
        ).onSuccess { token ->
            bqViewModel.onOAuthTokenReady(token)
        }.onFailure { err ->
            bqViewModel.onOAuthError(err.localizedMessage ?: "BigQuery OAuth cancelled.")
        }
    }

    fun startOAuthAuthorization() {
        bqViewModel.setAuthorizing()
        scope.launch {
            when (val outcome = BigQueryOAuthHelper.authorizeBigQuery(context)) {
                is BigQueryOAuthHelper.AuthorizeOutcome.TokenReady -> {
                    bqViewModel.onOAuthTokenReady(outcome.accessToken)
                }
                is BigQueryOAuthHelper.AuthorizeOutcome.NeedsResolution -> {
                    resolutionLauncher.launch(outcome.intentSenderRequest)
                }
                is BigQueryOAuthHelper.AuthorizeOutcome.Failed -> {
                    bqViewModel.onOAuthError(outcome.message)
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.bigquery_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(R.string.bigquery_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("bigquery_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                    )
                }
            },
            actions = {
                if (authState is BigQueryAuthState.Authorized) {
                    IconButton(
                        onClick = { bqViewModel.refreshExplorerMetadata() },
                        modifier = Modifier.testTag("bigquery_refresh_metadata_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh BigQuery metadata")
                    }
                    IconButton(
                        onClick = { bqViewModel.disconnectOAuth() },
                        modifier = Modifier.testTag("bigquery_disconnect_button"),
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = "Disconnect OAuth")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // OAuth Status & Authorization Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (val auth = authState) {
                            is BigQueryAuthState.Authorized -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldSync,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "BigQuery OAuth Connected (Read-Only)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Scope: bigquery.readonly • Short-lived session token (no refresh token stored)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            is BigQueryAuthState.Authorizing -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Requesting BigQuery read-only OAuth consent...",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            is BigQueryAuthState.Unauthenticated, is BigQueryAuthState.Error -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Connect BigQuery Sandbox with OAuth",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Text(
                                    text = "Authorize read-only access to browse your BigQuery projects, datasets, and run low-cost SQL queries (10 MB scan cap, free Sandbox tier friendly).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (auth is BigQueryAuthState.Error) {
                                    Text(
                                        text = auth.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                Button(
                                    onClick = { startOAuthAuthorization() },
                                    enabled = isOnline,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("bigquery_authorize_button"),
                                ) {
                                    Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (isOnline) stringResource(R.string.bigquery_authorize_cta)
                                        else "Offline (Network Required)",
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (authState is BigQueryAuthState.Authorized) {
                // Project / Dataset / Table Browser
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Project & Dataset Explorer",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (isLoadingMetadata) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = selectedProjectId,
                                    onValueChange = { bqViewModel.updateProjectIdInput(it) },
                                    label = { Text("GCP Project ID") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("bigquery_project_input"),
                                )
                                OutlinedButton(
                                    onClick = { bqViewModel.loadDatasetsForCurrentProject() },
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("bigquery_load_datasets_button"),
                                ) {
                                    Text("Load")
                                }
                            }

                            if (projects.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(projects, key = { it.projectId }) { proj ->
                                        FilterChip(
                                            selected = proj.projectId == selectedProjectId,
                                            onClick = { bqViewModel.selectProject(proj.projectId) },
                                            label = { Text(proj.projectId) },
                                        )
                                    }
                                }
                            }

                            if (datasets.isNotEmpty()) {
                                Text(
                                    text = "Datasets (${datasets.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(datasets, key = { it.datasetId }) { ds ->
                                        FilterChip(
                                            selected = ds.datasetId == selectedDatasetId,
                                            onClick = { bqViewModel.selectDataset(ds.datasetId) },
                                            label = { Text(ds.datasetId) },
                                        )
                                    }
                                }
                            }

                            if (tables.isNotEmpty()) {
                                Text(
                                    text = "Tables (tap to query)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(tables, key = { it.tableId }) { table ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { bqViewModel.selectTable(table) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.TableChart,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                            label = { Text(table.tableId) },
                                        )
                                    }
                                }
                            }

                            metadataNote?.let { note ->
                                Text(
                                    text = note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Low-Cost SQL Query Editor
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Sandbox SQL Query",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { bqViewModel.useSamplePublicQuery() },
                                    label = { Text("Sample (~2 MB)") },
                                    modifier = Modifier.testTag("bigquery_sample_chip"),
                                )
                            }

                            OutlinedTextField(
                                value = sqlQuery,
                                onValueChange = { bqViewModel.updateSqlQuery(it) },
                                label = { Text("Standard SQL (LIMIT & 10 MB scan cap)") },
                                textStyle = MaterialTheme.typography.labelSmall,
                                minLines = 4,
                                maxLines = 8,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bigquery_sql_input"),
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Savings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Cost guard: dry-run check supported, max 10 MB billed per query, 50 rows max.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { bqViewModel.executeQuery(dryRun = true) },
                                    enabled = isOnline && queryState !is BigQueryQueryUiState.Running,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("bigquery_dry_run_button"),
                                ) {
                                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Dry Run", maxLines = 1)
                                }
                                Button(
                                    onClick = { bqViewModel.executeQuery(dryRun = false) },
                                    enabled = isOnline && queryState !is BigQueryQueryUiState.Running,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("bigquery_run_query_button"),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Run Query", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Query Results / Error Output
                item {
                    when (val state = queryState) {
                        is BigQueryQueryUiState.Idle -> Unit
                        is BigQueryQueryUiState.Running -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = MaterialTheme.shapes.large,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text("Executing BigQuery job...", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        is BigQueryQueryUiState.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                ),
                                shape = MaterialTheme.shapes.large,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Query Error",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    if (state.isAuthFailure) {
                                        OutlinedButton(
                                            onClick = { startOAuthAuthorization() },
                                            modifier = Modifier.height(48.dp),
                                        ) {
                                            Text("Re-Authorize BigQuery OAuth")
                                        }
                                    }
                                }
                            }
                        }
                        is BigQueryQueryUiState.Success -> {
                            BigQueryResultCard(
                                result = state.result,
                                onSaveToVault = {
                                    val csv = bqViewModel.formatResultAsCsv(state.result)
                                    val bytes = csv.toByteArray(Charsets.UTF_8)
                                    val sha = MessageDigest.getInstance("SHA-256")
                                        .digest(bytes)
                                        .joinToString("") { "%02x".format(it) }
                                    onSaveToVault(
                                        "bigquery-export-$selectedProjectId.csv",
                                        VaultSiteTarget.SHARED,
                                        VaultCategory.DOCUMENT,
                                        "text/csv",
                                        bytes.size.toLong(),
                                        sha,
                                        "BigQuery Sandbox result (${state.result.rows.size} rows, ${BigQueryViewModel.formatByteCount(state.result.totalBytesProcessed)})",
                                        csv,
                                        true,
                                    )
                                    onShowFeedback("BigQuery result saved to Vault")
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigQueryResultCard(
    result: BigQueryQueryResult,
    onSaveToVault: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (result.dryRunOnly) "Dry-Run Cost Estimate" else "Query Results (${result.rows.size} rows)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    color = if (result.cacheHit || result.dryRunOnly) {
                        EmeraldSync.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = when {
                            result.dryRunOnly -> "Est: ${BigQueryViewModel.formatByteCount(result.totalBytesProcessed)}"
                            result.cacheHit -> "Cached (0 B billed)"
                            else -> "Processed: ${BigQueryViewModel.formatByteCount(result.totalBytesProcessed)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (result.cacheHit || result.dryRunOnly) EmeraldSync else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (result.dryRunOnly) {
                Text(
                    text = "Dry run succeeded with 0 bytes billed. Estimated bytes to scan: ${BigQueryViewModel.formatByteCount(result.totalBytesProcessed)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (result.columns.isEmpty()) {
                Text(
                    text = "Query completed with 0 columns returned.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            result.columns.forEach { col ->
                                Text(
                                    text = col,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(120.dp),
                                )
                            }
                        }
                        HorizontalDivider()
                        result.rows.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { cell ->
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(120.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onSaveToVault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bigquery_save_vault_button"),
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save CSV Export to Cloud Vault")
                }
            }
        }
    }
}
