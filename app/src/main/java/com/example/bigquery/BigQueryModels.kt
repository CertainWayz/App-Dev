package com.example.bigquery

data class BigQueryProject(
    val projectId: String,
    val friendlyName: String,
)

data class BigQueryDataset(
    val projectId: String,
    val datasetId: String,
    val friendlyName: String,
    val location: String?,
)

data class BigQueryTable(
    val projectId: String,
    val datasetId: String,
    val tableId: String,
    val type: String,
) {
    val qualifiedName: String
        get() = "`$projectId.$datasetId.$tableId`"
}

data class BigQueryQueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val totalRows: Long,
    val totalBytesProcessed: Long,
    val totalBytesBilled: Long,
    val cacheHit: Boolean,
    val dryRunOnly: Boolean,
    val jobComplete: Boolean,
)

sealed interface BigQueryAuthState {
    data object Unauthenticated : BigQueryAuthState
    data object Authorizing : BigQueryAuthState
    data class Authorized(val accessToken: String) : BigQueryAuthState
    data class Error(val message: String) : BigQueryAuthState
}

sealed interface BigQueryQueryUiState {
    data object Idle : BigQueryQueryUiState
    data object Running : BigQueryQueryUiState
    data class Success(val result: BigQueryQueryResult) : BigQueryQueryUiState
    data class Error(val message: String, val isAuthFailure: Boolean = false) : BigQueryQueryUiState
}
