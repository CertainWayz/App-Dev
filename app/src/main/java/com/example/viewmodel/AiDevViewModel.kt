package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class DevTargetSite(val label: String, val domainHint: String) {
    MAIN_SITE("walkerentnet.com", "https://www.walkerentnet.com"),
    BLOG_SITE("walkerentnet.blog", "https://www.walkerentnet.blog (Blogger)"),
    ANDROID_APP("Android / App", "Kotlin + Jetpack Compose mobile client"),
}

enum class DevTaskPreset(
    val label: String,
    val defaultPrompt: String,
    val suggestedFilename: String,
) {
    WEB_WIDGET(
        label = "HTML/CSS Widget",
        defaultPrompt = "Create a responsive announcement banner card in clean HTML and CSS for WalkerEntNet.",
        suggestedFilename = "announcement-widget.html",
    ),
    BLOG_DRAFT(
        label = "Blog Draft",
        defaultPrompt = "Write a concise, engaging technical blog post outline and intro HTML for walkerentnet.blog.",
        suggestedFilename = "blog-post-draft.html",
    ),
    JSON_CONFIG(
        label = "JSON Config",
        defaultPrompt = "Generate a clean JSON navigation & feature flags config for walkerentnet.com and walkerentnet.blog.",
        suggestedFilename = "portal-config.json",
    ),
    DEBUG_CODE(
        label = "Debug / Optimize",
        defaultPrompt = "Review and optimize this snippet for performance, accessibility, and mobile responsiveness:",
        suggestedFilename = "optimized-snippet.txt",
    ),
    BIGQUERY_SQL(
        label = "BigQuery SQL",
        defaultPrompt = "Write a low-cost Standard SQL query for BigQuery Sandbox with partition filters and LIMIT 25:",
        suggestedFilename = "sandbox-query.sql",
    ),
}

sealed interface AiDevUiState {
    data object Idle : AiDevUiState
    data object Loading : AiDevUiState
    data class Streaming(val text: String) : AiDevUiState
    data class Success(val text: String, val targetSite: DevTargetSite, val suggestedTitle: String) : AiDevUiState
    data class Error(val message: String) : AiDevUiState
}

class AiDevViewModel : ViewModel() {

    private val sharedInstruction = content {
        text(
            "You are a concise, practical senior software & web developer assistant for WalkerEntNet " +
                "(walkerentnet.com and walkerentnet.blog). Produce clean, production-ready code, " +
                "HTML/CSS/JS widgets, Blogger templates, JSON configs, or debugging fixes. Keep responses " +
                "focused and compact without unnecessary filler."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 3072
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedInstruction,
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val _uiState = MutableStateFlow<AiDevUiState>(AiDevUiState.Idle)
    val uiState: StateFlow<AiDevUiState> = _uiState.asStateFlow()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        useLightweightOnly: Boolean,
        block: suspend (GenerativeModel) -> T,
    ): T {
        if (useLightweightOnly) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun generateDevOutput(
        targetSite: DevTargetSite,
        preset: DevTaskPreset,
        userPrompt: String,
        useLightweightOnly: Boolean,
    ) {
        val cleanPrompt = userPrompt.trim()
        if (cleanPrompt.isEmpty()) return

        val compositePrompt = buildString {
            append("Target property: ${targetSite.domainHint}\n")
            append("Task type: ${preset.label}\n\n")
            append(cleanPrompt)
        }

        viewModelScope.launch {
            _uiState.value = AiDevUiState.Loading
            try {
                val fullText = runWithFallback(useLightweightOnly) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(compositePrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            _uiState.value = AiDevUiState.Streaming(buffer.toString())
                        }
                    }
                    buffer.toString()
                }
                if (fullText.isNotBlank()) {
                    _uiState.value = AiDevUiState.Success(
                        text = fullText,
                        targetSite = targetSite,
                        suggestedTitle = preset.suggestedFilename,
                    )
                } else {
                    _uiState.value = AiDevUiState.Error("Assistant returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI Dev Studio timed out after fallback attempt", e)
                _uiState.value = AiDevUiState.Error("Generation timed out. Please try a shorter prompt.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Dev Studio generation failed", e)
                _uiState.value = AiDevUiState.Error(
                    e.localizedMessage ?: "AI generation failed."
                )
            }
        }
    }

    fun clearOutput() {
        _uiState.value = AiDevUiState.Idle
    }

    private companion object {
        const val TAG = "AiDevVM"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L

        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }
}
