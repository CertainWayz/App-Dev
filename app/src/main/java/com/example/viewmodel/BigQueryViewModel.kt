package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bigquery.BigQueryApiException
import com.example.bigquery.BigQueryAuthState
import com.example.bigquery.BigQueryClient
import com.example.bigquery.BigQueryDataset
import com.example.bigquery.BigQueryOAuthHelper
import com.example.bigquery.BigQueryProject
import com.example.bigquery.BigQueryQueryResult
import com.example.bigquery.BigQueryQueryUiState
import com.example.bigquery.BigQueryTable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BigQueryViewModel(
    private val client: BigQueryClient = BigQueryClient(),
) : ViewModel() {

    private val _authState = MutableStateFlow<BigQueryAuthState>(BigQueryAuthState.Unauthenticated)
    val authState: StateFlow<BigQueryAuthState> = _authState.asStateFlow()

    private val _projects = MutableStateFlow<List<BigQueryProject>>(emptyList())
    val projects: StateFlow<List<BigQueryProject>> = _projects.asStateFlow()

    private val _selectedProjectId = MutableStateFlow(BigQueryOAuthHelper.DEFAULT_PROJECT_ID)
    val selectedProjectId: StateFlow<String> = _selectedProjectId.asStateFlow()

    private val _datasets = MutableStateFlow<List<BigQueryDataset>>(emptyList())
    val datasets: StateFlow<List<BigQueryDataset>> = _datasets.asStateFlow()

    private val _selectedDatasetId = MutableStateFlow<String?>(null)
    val selectedDatasetId: StateFlow<String?> = _selectedDatasetId.asStateFlow()

    private val _tables = MutableStateFlow<List<BigQueryTable>>(emptyList())
    val tables: StateFlow<List<BigQueryTable>> = _tables.asStateFlow()

    private val _isLoadingMetadata = MutableStateFlow(false)
    val isLoadingMetadata: StateFlow<Boolean> = _isLoadingMetadata.asStateFlow()

    private val _metadataNote = MutableStateFlow<String?>(null)
    val metadataNote: StateFlow<String?> = _metadataNote.asStateFlow()

    private val _sqlQuery = MutableStateFlow(SAMPLE_SHAKESPEARE_SQL)
    val sqlQuery: StateFlow<String> = _sqlQuery.asStateFlow()

    private val _queryState = MutableStateFlow<BigQueryQueryUiState>(BigQueryQueryUiState.Idle)
    val queryState: StateFlow<BigQueryQueryUiState> = _queryState.asStateFlow()

    fun setAuthorizing() {
        _authState.value = BigQueryAuthState.Authorizing
    }

    fun onOAuthTokenReady(accessToken: String) {
        _authState.value = BigQueryAuthState.Authorized(accessToken)
        refreshExplorerMetadata()
    }

    fun onOAuthError(message: String) {
        _authState.value = BigQueryAuthState.Error(message)
    }

    fun disconnectOAuth() {
        _authState.value = BigQueryAuthState.Unauthenticated
        _projects.value = emptyList()
        _datasets.value = emptyList()
        _selectedDatasetId.value = null
        _tables.value = emptyList()
        _metadataNote.value = null
        _queryState.value = BigQueryQueryUiState.Idle
    }

    fun updateProjectIdInput(projectId: String) {
        _selectedProjectId.value = projectId.trim()
    }

    fun selectProject(projectId: String) {
        val cleaned = projectId.trim()
        if (cleaned.isEmpty()) return
        _selectedProjectId.value = cleaned
        _selectedDatasetId.value = null
        _tables.value = emptyList()
        loadDatasetsForCurrentProject()
    }

    fun selectDataset(datasetId: String) {
        _selectedDatasetId.value = datasetId
        loadTablesForDataset(datasetId)
    }

    fun selectTable(table: BigQueryTable) {
        _sqlQuery.value = "SELECT *\nFROM ${table.qualifiedName}\nLIMIT 25"
    }

    fun useSamplePublicQuery() {
        _sqlQuery.value = SAMPLE_SHAKESPEARE_SQL
    }

    fun updateSqlQuery(sql: String) {
        _sqlQuery.value = sql.take(4000)
    }

    fun refreshExplorerMetadata() {
        val token = (_authState.value as? BigQueryAuthState.Authorized)?.accessToken ?: return
        viewModelScope.launch {
            _isLoadingMetadata.value = true
            _metadataNote.value = null
            try {
                val foundProjects = client.listProjects(token)
                _projects.value = foundProjects
                val targetProject = _selectedProjectId.value.ifBlank {
                    foundProjects.firstOrNull()?.projectId ?: BigQueryOAuthHelper.DEFAULT_PROJECT_ID
                }
                _selectedProjectId.value = targetProject
                loadDatasetsInternal(token, targetProject)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BigQueryApiException) {
                if (e.isAuthFailure) {
                    _metadataNote.value = "BigQuery metadata access denied (${e.statusCode}): ${e.message}"
                } else {
                    _metadataNote.value = e.message
                }
            } catch (e: Exception) {
                _metadataNote.value = e.localizedMessage ?: "Failed to load BigQuery projects."
            } finally {
                _isLoadingMetadata.value = false
            }
        }
    }

    fun loadDatasetsForCurrentProject() {
        val token = (_authState.value as? BigQueryAuthState.Authorized)?.accessToken ?: return
        val projectId = _selectedProjectId.value.trim()
        if (projectId.isEmpty()) return
        viewModelScope.launch {
            _isLoadingMetadata.value = true
            _metadataNote.value = null
            try {
                loadDatasetsInternal(token, projectId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _datasets.value = emptyList()
                _tables.value = emptyList()
                _metadataNote.value = e.localizedMessage ?: "Unable to list datasets for $projectId."
            } finally {
                _isLoadingMetadata.value = false
            }
        }
    }

    private suspend fun loadDatasetsInternal(token: String, projectId: String) {
        val loadedDatasets = client.listDatasets(token, projectId)
        _datasets.value = loadedDatasets
        if (loadedDatasets.isEmpty()) {
            _selectedDatasetId.value = null
            _tables.value = emptyList()
            _metadataNote.value =
                "No custom datasets in $projectId yet. You can still run public Sandbox SQL queries below."
        } else {
            val firstDataset = loadedDatasets.first().datasetId
            _selectedDatasetId.value = firstDataset
            _tables.value = client.listTables(token, projectId, firstDataset)
        }
    }

    private fun loadTablesForDataset(datasetId: String) {
        val token = (_authState.value as? BigQueryAuthState.Authorized)?.accessToken ?: return
        val projectId = _selectedProjectId.value.trim()
        if (projectId.isEmpty()) return
        viewModelScope.launch {
            _isLoadingMetadata.value = true
            try {
                _tables.value = client.listTables(token, projectId, datasetId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _tables.value = emptyList()
                _metadataNote.value = e.localizedMessage ?: "Unable to list tables in $datasetId."
            } finally {
                _isLoadingMetadata.value = false
            }
        }
    }

    fun executeQuery(dryRun: Boolean) {
        val token = (_authState.value as? BigQueryAuthState.Authorized)?.accessToken ?: run {
            _queryState.value = BigQueryQueryUiState.Error(
                message = "Please authorize BigQuery via OAuth first.",
                isAuthFailure = true,
            )
            return
        }
        val projectId = _selectedProjectId.value.trim()
        val sql = _sqlQuery.value.trim()
        if (projectId.isEmpty() || sql.isEmpty()) {
            _queryState.value = BigQueryQueryUiState.Error("Project ID and SQL query are required.")
            return
        }

        viewModelScope.launch {
            _queryState.value = BigQueryQueryUiState.Running
            try {
                val result = client.runQuery(
                    accessToken = token,
                    projectId = projectId,
                    sql = sql,
                    dryRun = dryRun,
                )
                _queryState.value = BigQueryQueryUiState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BigQueryApiException) {
                _queryState.value = BigQueryQueryUiState.Error(
                    message = e.message,
                    isAuthFailure = e.isAuthFailure,
                )
            } catch (e: Exception) {
                _queryState.value = BigQueryQueryUiState.Error(
                    message = e.localizedMessage ?: "BigQuery query execution failed."
                )
            }
        }
    }

    fun formatResultAsCsv(result: BigQueryQueryResult): String = buildString {
        appendLine("# Project: ${_selectedProjectId.value}")
        appendLine("# Bytes Processed: ${formatByteCount(result.totalBytesProcessed)}")
        appendLine("# SQL: ${_sqlQuery.value.replace('\n', ' ')}")
        appendLine()
        if (result.columns.isNotEmpty()) {
            appendLine(result.columns.joinToString(","))
            result.rows.forEach { row ->
                appendLine(row.joinToString(",") { cell ->
                    if (cell.contains(",") || cell.contains("\"")) {
                        "\"${cell.replace("\"", "\"\"")}\""
                    } else {
                        cell
                    }
                })
            }
        }
    }

    companion object {
        const val SAMPLE_SHAKESPEARE_SQL =
            "SELECT word, SUM(word_count) AS total_count\n" +
                "FROM `bigquery-public-data.samples.shakespeare`\n" +
                "GROUP BY word\n" +
                "ORDER BY total_count DESC\n" +
                "LIMIT 20"

        fun formatByteCount(bytes: Long): String = when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
