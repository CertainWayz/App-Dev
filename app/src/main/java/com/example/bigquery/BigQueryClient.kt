package com.example.bigquery

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class BigQueryApiException(
    val statusCode: Int,
    override val message: String,
) : Exception(message) {
    val isAuthFailure: Boolean
        get() = statusCode == 401 || statusCode == 403
}

class BigQueryClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun listProjects(accessToken: String): List<BigQueryProject> = withContext(Dispatchers.IO) {
        val url = "$BASE_URL/projects?maxResults=50"
        val json = executeGet(url, accessToken)
        val array = json.optJSONArray("projects") ?: JSONArray()
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val ref = obj.optJSONObject("projectReference")
                val projectId = ref?.optString("projectId").orEmpty().ifBlank { obj.optString("id") }
                if (projectId.isNotBlank()) {
                    val friendly = obj.optString("friendlyName").ifBlank { projectId }
                    add(BigQueryProject(projectId = projectId, friendlyName = friendly))
                }
            }
        }
    }

    suspend fun listDatasets(
        accessToken: String,
        projectId: String,
    ): List<BigQueryDataset> = withContext(Dispatchers.IO) {
        val encodedProject = encodeSegment(projectId)
        val url = "$BASE_URL/projects/$encodedProject/datasets?maxResults=50"
        val json = executeGet(url, accessToken)
        val array = json.optJSONArray("datasets") ?: JSONArray()
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val ref = obj.optJSONObject("datasetReference")
                val datasetId = ref?.optString("datasetId").orEmpty()
                val dsProjectId = ref?.optString("projectId").orEmpty().ifBlank { projectId }
                if (datasetId.isNotBlank()) {
                    add(
                        BigQueryDataset(
                            projectId = dsProjectId,
                            datasetId = datasetId,
                            friendlyName = obj.optString("friendlyName").ifBlank { datasetId },
                            location = obj.optString("location").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }
    }

    suspend fun listTables(
        accessToken: String,
        projectId: String,
        datasetId: String,
    ): List<BigQueryTable> = withContext(Dispatchers.IO) {
        val encodedProject = encodeSegment(projectId)
        val encodedDataset = encodeSegment(datasetId)
        val url = "$BASE_URL/projects/$encodedProject/datasets/$encodedDataset/tables?maxResults=50"
        val json = executeGet(url, accessToken)
        val array = json.optJSONArray("tables") ?: JSONArray()
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val ref = obj.optJSONObject("tableReference")
                val tableId = ref?.optString("tableId").orEmpty()
                if (tableId.isNotBlank()) {
                    add(
                        BigQueryTable(
                            projectId = ref?.optString("projectId").orEmpty().ifBlank { projectId },
                            datasetId = ref?.optString("datasetId").orEmpty().ifBlank { datasetId },
                            tableId = tableId,
                            type = obj.optString("type").ifBlank { "TABLE" },
                        )
                    )
                }
            }
        }
    }

    suspend fun runQuery(
        accessToken: String,
        projectId: String,
        sql: String,
        dryRun: Boolean,
        maxBytesBilled: Long = DEFAULT_MAX_BYTES_BILLED,
    ): BigQueryQueryResult = withContext(Dispatchers.IO) {
        val encodedProject = encodeSegment(projectId)
        val url = "$BASE_URL/projects/$encodedProject/queries"
        val payload = JSONObject().apply {
            put("query", sql)
            put("useLegacySql", false)
            put("maxResults", 50)
            put("timeoutMs", 15000)
            put("dryRun", dryRun)
            put("maximumBytesBilled", maxBytesBilled.toString())
        }

        val json = executePost(url, accessToken, payload)
        parseQueryResult(json, dryRun)
    }

    private fun executeGet(url: String, accessToken: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .get()
            .build()
        return executeJsonRequest(request)
    }

    private fun executePost(url: String, accessToken: String, body: JSONObject): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeJsonRequest(request)
    }

    private fun executeJsonRequest(request: Request): JSONObject {
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            val parsed = runCatching {
                if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
            }.getOrNull()

            if (!response.isSuccessful) {
                val apiMsg = parsed?.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: rawBody.takeIf { it.isNotBlank() }
                    ?: "BigQuery request failed (HTTP ${response.code})"
                throw BigQueryApiException(response.code, apiMsg)
            }
            return parsed ?: JSONObject()
        }
    }

    private fun parseQueryResult(json: JSONObject, dryRun: Boolean): BigQueryQueryResult {
        val errorsArray = json.optJSONArray("errors")
        if (errorsArray != null && errorsArray.length() > 0) {
            val firstMsg = errorsArray.optJSONObject(0)?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: "Query returned errors."
            throw BigQueryApiException(400, firstMsg)
        }

        val schemaFields = json.optJSONObject("schema")?.optJSONArray("fields") ?: JSONArray()
        val columns = buildList {
            for (i in 0 until schemaFields.length()) {
                val colName = schemaFields.optJSONObject(i)?.optString("name").orEmpty()
                add(colName.ifBlank { "col_${i + 1}" })
            }
        }

        val rawRows = json.optJSONArray("rows") ?: JSONArray()
        val rows = buildList {
            for (r in 0 until rawRows.length()) {
                val rowObj = rawRows.optJSONObject(r) ?: continue
                val cells = rowObj.optJSONArray("f") ?: JSONArray()
                val rowValues = buildList {
                    for (c in 0 until cells.length()) {
                        val cellObj = cells.optJSONObject(c)
                        val value = if (cellObj == null || cellObj.isNull("v")) {
                            "null"
                        } else {
                            cellObj.opt("v")?.toString() ?: "null"
                        }
                        add(value)
                    }
                }
                add(rowValues)
            }
        }

        val totalRows = json.optString("totalRows").toLongOrNull() ?: rows.size.toLong()
        val totalBytesProcessed = json.optString("totalBytesProcessed").toLongOrNull() ?: 0L
        val totalBytesBilled = json.optString("totalBytesBilled").toLongOrNull() ?: 0L
        val cacheHit = json.optBoolean("cacheHit", false)
        val jobComplete = json.optBoolean("jobComplete", true)

        return BigQueryQueryResult(
            columns = columns,
            rows = rows,
            totalRows = totalRows,
            totalBytesProcessed = totalBytesProcessed,
            totalBytesBilled = totalBytesBilled,
            cacheHit = cacheHit,
            dryRunOnly = dryRun,
            jobComplete = jobComplete,
        )
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    private companion object {
        const val BASE_URL = "https://bigquery.googleapis.com/bigquery/v2"
        const val DEFAULT_MAX_BYTES_BILLED = 10L * 1024L * 1024L // 10 MB cap for low-cost Sandbox usage
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
