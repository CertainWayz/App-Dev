package com.example.bigquery

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.example.auth.findActivity
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

object BigQueryOAuthHelper {
    const val BIGQUERY_READONLY_SCOPE = "https://www.googleapis.com/auth/bigquery.readonly"
    const val DEFAULT_PROJECT_ID = "gen-lang-client-0959561370"

    sealed interface AuthorizeOutcome {
        data class TokenReady(val accessToken: String) : AuthorizeOutcome
        data class NeedsResolution(val intentSenderRequest: IntentSenderRequest) : AuthorizeOutcome
        data class Failed(val message: String) : AuthorizeOutcome
    }

    suspend fun authorizeBigQuery(context: Context): AuthorizeOutcome {
        val activity: Activity = context.findActivity()
            ?: return AuthorizeOutcome.Failed("Unable to start OAuth without an active screen.")

        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(BIGQUERY_READONLY_SCOPE)))
                .build()

            val result: AuthorizationResult = Identity.getAuthorizationClient(activity)
                .authorize(request)
                .await()

            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                    ?: return AuthorizeOutcome.Failed("OAuth consent screen could not be created.")
                AuthorizeOutcome.NeedsResolution(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    AuthorizeOutcome.Failed("Google returned an empty BigQuery OAuth access token.")
                } else {
                    AuthorizeOutcome.TokenReady(token)
                }
            }
        } catch (e: Exception) {
            AuthorizeOutcome.Failed(
                e.localizedMessage ?: "Failed to authorize BigQuery read-only access."
            )
        }
    }

    fun extractTokenFromIntent(context: Context, resultCode: Int, data: Intent?): Result<String> {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return Result.failure(IllegalStateException("BigQuery OAuth authorization was cancelled."))
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("No BigQuery OAuth access token returned."))
            } else {
                Result.success(token)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
