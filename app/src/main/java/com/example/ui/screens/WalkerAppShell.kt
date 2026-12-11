package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.signOut
import com.example.data.firebase.WalkerRepository
import com.example.data.model.UiState
import com.example.network.NetworkMonitor
import com.example.notifications.MessageNotificationHelper
import com.example.viewmodel.WalkerViewModel
import com.google.firebase.auth.FirebaseUser

private data class NavTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val NAV_TABS = listOf(
    NavTab(R.string.nav_portals, Icons.Rounded.Language, Icons.Outlined.Language, "nav_portals"),
    NavTab(R.string.nav_messages, Icons.Rounded.Mail, Icons.Outlined.MailOutline, "nav_messages"),
    NavTab(R.string.nav_vault, Icons.Rounded.Folder, Icons.Outlined.FolderCopy, "nav_vault"),
    NavTab(R.string.nav_sync, Icons.Rounded.CloudDone, Icons.Outlined.CloudQueue, "nav_sync"),
)

@Composable
fun WalkerAppShell(
    user: FirebaseUser,
    initialTab: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: WalkerViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repo = WalkerRepository(app)
                val networkMonitor = NetworkMonitor(app)
                WalkerViewModel(
                    repository = repo,
                    currentUserId = user.uid,
                    userDisplayName = user.displayName ?: "",
                    userEmail = user.email,
                    networkMonitor = networkMonitor,
                )
            }
        },
    )

    LaunchedEffect(user.uid) {
        viewModel.syncUserProfile(user)
        if (initialTab in NAV_TABS.indices) {
            viewModel.selectTab(initialTab)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.newMessageAlerts.collect { message ->
            MessageNotificationHelper.showMessageAlert(context, message)
        }
    }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val activePortal by viewModel.activePortal.collectAsStateWithLifecycle()
    val portalTargetUrl by viewModel.portalTargetUrl.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val bookmarksState by viewModel.bookmarksState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val vaultState by viewModel.vaultState.collectAsStateWithLifecycle()

    val unreadCount = remember(messagesState) {
        (messagesState as? UiState.Success)?.data?.items?.count { !it.readFlag } ?: 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        NAV_TABS.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(index) },
                                icon = {
                                    TabIconWithBadge(
                                        icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        label = stringResource(tab.labelRes),
                                        badgeCount = if (index == 1) unreadCount else 0,
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        NAV_TABS.forEachIndexed { index, tab ->
                            val selected = selectedTab == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(index) },
                                icon = {
                                    TabIconWithBadge(
                                        icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        label = stringResource(tab.labelRes),
                                        badgeCount = if (index == 1) unreadCount else 0,
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedTab) {
                        0 -> PortalsScreen(
                            activePortal = activePortal,
                            targetUrl = portalTargetUrl,
                            isOnline = isOnline,
                            bookmarksState = bookmarksState,
                            onSelectPortal = { portal -> viewModel.selectPortal(portal) },
                            onAddBookmark = { title, url, portal, note ->
                                viewModel.addBookmark(title, url, portal, note)
                            },
                            onTogglePin = { bm -> viewModel.toggleBookmarkPin(bm) },
                            onDeleteBookmark = { id -> viewModel.deleteBookmark(id) },
                            onOpenBookmark = { bm -> viewModel.openBookmarkInPortal(bm) },
                        )
                        1 -> MessagesScreen(
                            messagesState = messagesState,
                            isOnline = isOnline,
                            onSendMessage = { ch, body, prio, sender, alert ->
                                viewModel.sendMessage(ch, body, prio, sender, alert)
                            },
                            onToggleRead = { msg, read -> viewModel.markMessageRead(msg, read) },
                            onDeleteMessage = { id -> viewModel.deleteMessage(id) },
                        )
                        2 -> VaultScreen(
                            vaultState = vaultState,
                            isOnline = isOnline,
                            onAddVaultItem = { title, target, category, mime, size, sha, notes, preview, locked ->
                                viewModel.addVaultItem(
                                    title,
                                    target,
                                    category,
                                    mime,
                                    size,
                                    sha,
                                    notes,
                                    preview,
                                    locked,
                                )
                            },
                            onToggleLock = { item -> viewModel.toggleVaultLock(item) },
                            onDeleteItem = { id -> viewModel.deleteVaultItem(id) },
                        )
                        else -> SettingsScreen(
                            user = user,
                            profileState = profileState,
                            isOnline = isOnline,
                            onUpdatePreferences = { enabled, portal ->
                                viewModel.updatePreferences(enabled, portal)
                            },
                            onOpenPortal = { portal ->
                                viewModel.selectPortal(portal)
                                viewModel.selectTab(0)
                            },
                            onSignOut = {
                                signOut(credentialManager, scope)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    icon: ImageVector,
    label: String,
    badgeCount: Int,
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            },
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
