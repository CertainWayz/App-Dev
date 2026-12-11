package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PortalType(val label: String, val url: String) {
    MAIN_SITE("walkerentnet.com", "https://www.walkerentnet.com"),
    BLOG_SITE("walkerentnet.blog", "https://www.walkerentnet.blog"),
}

enum class MessageChannel(val label: String) {
    MAIN_SITE("walkerentnet.com"),
    BLOG_SITE("walkerentnet.blog"),
    GENERAL("General"),
}

enum class MessagePriority(val label: String) {
    NORMAL("Normal"),
    URGENT("Urgent"),
}

enum class VaultSiteTarget(val label: String) {
    MAIN_SITE("walkerentnet.com"),
    BLOG_SITE("walkerentnet.blog"),
    SHARED("Shared"),
}

enum class VaultCategory(val label: String) {
    MEDIA("Media"),
    DOCUMENT("Document"),
    CONFIG("Config"),
    BACKUP("Backup"),
}

inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
    return enumValues<T>().firstOrNull { it.name == raw } ?: fallback
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val notificationsEnabled: Boolean = true,
    val preferredPortal: String = PortalType.MAIN_SITE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun portalEnum(): PortalType = enumOrDefault(preferredPortal, PortalType.MAIN_SITE)
}

@Keep
@IgnoreExtraProperties
data class PortalBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val url: String = "",
    val portalType: String = PortalType.MAIN_SITE.name,
    val note: String? = null,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun portalEnum(): PortalType = enumOrDefault(portalType, PortalType.MAIN_SITE)
}

@Keep
@IgnoreExtraProperties
data class SyncedMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val senderName: String = "",
    val channel: String = MessageChannel.GENERAL.name,
    val body: String = "",
    val readFlag: Boolean = false,
    val priority: String = MessagePriority.NORMAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun channelEnum(): MessageChannel = enumOrDefault(channel, MessageChannel.GENERAL)
    fun priorityEnum(): MessagePriority = enumOrDefault(priority, MessagePriority.NORMAL)
}

@Keep
@IgnoreExtraProperties
data class VaultItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val siteTarget: String = VaultSiteTarget.MAIN_SITE.name,
    val category: String = VaultCategory.DOCUMENT.name,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val checksumSha256: String = "",
    val notes: String = "",
    val inlinePreview: String? = null,
    val encryptedFlag: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun siteTargetEnum(): VaultSiteTarget = enumOrDefault(siteTarget, VaultSiteTarget.MAIN_SITE)
    fun categoryEnum(): VaultCategory = enumOrDefault(category, VaultCategory.DOCUMENT)
}

data class SyncedList<T>(
    val items: List<T> = emptyList(),
    val isFromCache: Boolean = false,
    val hasPendingWrites: Boolean = false,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
