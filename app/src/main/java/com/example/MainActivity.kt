package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.age.AgeGateStatus
import com.example.age.AgeGateStore
import com.example.ai.configureAppCheck
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.notifications.MessageNotificationHelper
import com.example.ui.screens.AgeGateScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.WalkerAppShell
import com.example.ui.theme.WalkerEntNetTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var incomingUrlState by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        MessageNotificationHelper.ensureChannel(this)
        val initialTab = if (intent?.getStringExtra("open_tab") == "messages") 1 else 0
        incomingUrlState = intent?.dataString

        setContent {
            WalkerEntNetTheme {
                AppContent(
                    initialTab = initialTab,
                    initialUrl = incomingUrlState,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { incomingUrlState = it }
    }
}

@Composable
private fun AppContent(
    initialTab: Int,
    initialUrl: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ageGateStore = remember(context) { AgeGateStore(context.applicationContext) }
    val ageGateStatus by ageGateStore.statusFlow.collectAsStateWithLifecycle(
        initialValue = AgeGateStatus.LOADING,
    )

    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val credentialManager = remember(context) { CredentialManager.create(context) }

    LaunchedEffect(ageGateStatus) {
        if (ageGateStatus == AgeGateStatus.VERIFIED_ADULT && auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope,
            )
        }
    }

    when (ageGateStatus) {
        AgeGateStatus.LOADING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        AgeGateStatus.UNVERIFIED, AgeGateStatus.RESTRICTED_UNDERAGE -> {
            AgeGateScreen(
                status = ageGateStatus,
                ageGateStore = ageGateStore,
            )
        }
        AgeGateStatus.VERIFIED_ADULT -> {
            val user = currentUser
            if (user == null) {
                AuthScreen(
                    onAuthSuccess = {},
                    onResetAgeVerification = {
                        scope.launch { ageGateStore.resetVerification() }
                    },
                )
            } else {
                key(user.uid) {
                    WalkerAppShell(
                        user = user,
                        initialTab = initialTab,
                        initialUrl = initialUrl,
                    )
                }
            }
        }
    }
}
