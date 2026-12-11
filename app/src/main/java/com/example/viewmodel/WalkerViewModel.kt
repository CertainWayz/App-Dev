package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.WalkerRepository
import com.example.data.model.MessageChannel
import com.example.data.model.MessagePriority
import com.example.data.model.PortalBookmark
import com.example.data.model.PortalType
import com.example.data.model.SyncedList
import com.example.data.model.SyncedMessage
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VaultCategory
import com.example.data.model.VaultItem
import com.example.data.model.VaultSiteTarget
import com.example.network.NetworkMonitor
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WalkerViewModel(
    private val repository: WalkerRepository,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String?,
    networkMonitor: NetworkMonitor,
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = networkMonitor.isCurrentlyOnline(),
        )

    private val _activePortal = MutableStateFlow(PortalType.MAIN_SITE)
    val activePortal: StateFlow<PortalType> = _activePortal.asStateFlow()

    private val _portalTargetUrl = MutableStateFlow(PortalType.MAIN_SITE.url)
    val portalTargetUrl: StateFlow<String> = _portalTargetUrl.asStateFlow()

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private val _newMessageAlerts = MutableSharedFlow<SyncedMessage>(extraBufferCapacity = 8)
    val newMessageAlerts = _newMessageAlerts.asSharedFlow()

    private var hasHydratedMessages = false
    private val seenMessageIds = mutableSetOf<String>()

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .toUiState("Failed to load profile")
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val bookmarksState: StateFlow<UiState<SyncedList<PortalBookmark>>> =
        repository.observeBookmarks(currentUserId)
            .toUiState("Failed to load bookmarks")
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val messagesState: StateFlow<UiState<SyncedList<SyncedMessage>>> =
        repository.observeMessages(currentUserId)
            .onEach { synced ->
                if (!hasHydratedMessages) {
                    seenMessageIds.addAll(synced.items.map { it.id })
                    hasHydratedMessages = true
                } else {
                    val freshUnread = synced.items.filter { msg ->
                        msg.id.isNotBlank() && !msg.readFlag && seenMessageIds.add(msg.id)
                    }
                    val profile = (userProfileState.value as? UiState.Success)?.data
                    val alertsEnabled = profile?.notificationsEnabled ?: true
                    if (alertsEnabled) {
                        freshUnread.forEach { _newMessageAlerts.tryEmit(it) }
                    }
                }
            }
            .toUiState("Failed to sync messages")
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val vaultState: StateFlow<UiState<SyncedList<VaultItem>>> =
        repository.observeVaultItems(currentUserId)
            .toUiState("Failed to sync cloud vault")
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    fun syncUserProfile(user: FirebaseUser) {
        viewModelScope.launch {
            val result = repository.ensureUserProfile(user)
            result.onFailure { e ->
                Log.w(TAG, "Profile sync note: ${e.message}")
            }
        }
    }

    fun selectTab(index: Int) {
        _selectedTab.value = index
    }

    fun selectPortal(portalType: PortalType, customUrl: String? = null) {
        _activePortal.value = portalType
        _portalTargetUrl.value = customUrl ?: portalType.url
    }

    fun openBookmarkInPortal(bookmark: PortalBookmark) {
        _activePortal.value = bookmark.portalEnum()
        _portalTargetUrl.value = bookmark.url
        _selectedTab.value = 0
    }

    fun updatePreferences(notificationsEnabled: Boolean, preferredPortal: PortalType) {
        viewModelScope.launch {
            repository.updatePreferences(currentUserId, notificationsEnabled, preferredPortal)
                .onSuccess { _snackbarEvents.tryEmit("Sync preferences updated") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to update preferences") }
        }
    }

    fun addBookmark(title: String, url: String, portalType: PortalType, note: String?) {
        viewModelScope.launch {
            repository.addBookmark(currentUserId, title, url, portalType, note, pinned = true)
                .onSuccess { _snackbarEvents.tryEmit("Page saved & synced to cloud") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to save bookmark") }
        }
    }

    fun toggleBookmarkPin(bookmark: PortalBookmark) {
        viewModelScope.launch {
            repository.toggleBookmarkPin(currentUserId, bookmark.id, !bookmark.pinned)
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to update bookmark") }
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch {
            repository.deleteBookmark(currentUserId, bookmarkId)
                .onSuccess { _snackbarEvents.tryEmit("Bookmark removed") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to delete bookmark") }
        }
    }

    fun sendMessage(
        channel: MessageChannel,
        body: String,
        priority: MessagePriority,
        senderOverride: String? = null,
        markAsUnreadAlert: Boolean = false,
    ) {
        viewModelScope.launch {
            val sender = senderOverride ?: userDisplayName.ifBlank { userEmail ?: "Member" }
            repository.sendMessage(
                userId = currentUserId,
                senderName = sender,
                channel = channel,
                body = body,
                priority = priority,
                readFlag = !markAsUnreadAlert,
            )
                .onSuccess {
                    if (!markAsUnreadAlert) {
                        _snackbarEvents.tryEmit("Message synced")
                    }
                }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to send message") }
        }
    }

    fun markMessageRead(message: SyncedMessage, read: Boolean) {
        viewModelScope.launch {
            repository.markMessageRead(currentUserId, message.id, read)
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to update message") }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            repository.deleteMessage(currentUserId, messageId)
                .onSuccess { _snackbarEvents.tryEmit("Message deleted") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to delete message") }
        }
    }

    fun addVaultItem(
        title: String,
        siteTarget: VaultSiteTarget,
        category: VaultCategory,
        mimeType: String,
        sizeBytes: Long,
        checksumSha256: String,
        notes: String,
        inlinePreview: String?,
        encryptedFlag: Boolean,
    ) {
        viewModelScope.launch {
            repository.addVaultItem(
                userId = currentUserId,
                title = title,
                siteTarget = siteTarget,
                category = category,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                checksumSha256 = checksumSha256,
                notes = notes,
                inlinePreview = inlinePreview,
                encryptedFlag = encryptedFlag,
            )
                .onSuccess { _snackbarEvents.tryEmit("Vault asset synced") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to save vault item") }
        }
    }

    fun toggleVaultLock(item: VaultItem) {
        viewModelScope.launch {
            repository.toggleVaultLock(currentUserId, item.id, !item.encryptedFlag)
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to update lock status") }
        }
    }

    fun deleteVaultItem(itemId: String) {
        viewModelScope.launch {
            repository.deleteVaultItem(currentUserId, itemId)
                .onSuccess { _snackbarEvents.tryEmit("Vault item deleted") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to delete vault item") }
        }
    }

    private fun <T> Flow<T>.toUiState(fallbackMessage: String): Flow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackMessage, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackMessage))
            }

    private companion object {
        const val TAG = "WalkerVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
