package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.MessageChannel
import com.example.data.model.MessagePriority
import com.example.data.model.PortalBookmark
import com.example.data.model.PortalType
import com.example.data.model.SyncedList
import com.example.data.model.SyncedMessage
import com.example.data.model.UserProfile
import com.example.data.model.VaultCategory
import com.example.data.model.VaultItem
import com.example.data.model.VaultSiteTarget
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class WalkerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(context.applicationContext)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // --- USER PROFILE ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val cached = runCatching { docRef.get(com.google.firebase.firestore.Source.CACHE).await() }.getOrNull()
            val existing = if (cached != null && cached.exists()) cached else docRef.get().await()
            val safeName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "WalkerEntNet Member").take(100)
            val safeEmail = user.email?.take(200)

            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "notificationsEnabled" to true,
                    "preferredPortal" to PortalType.MAIN_SITE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val currentName = existing.getString("displayName")
                val currentEmail = existing.getString("email")
                if (currentName != safeName || currentEmail != safeEmail) {
                    val updateMap = mutableMapOf<String, Any?>(
                        "displayName" to safeName,
                        "email" to safeEmail,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null } as Map<String, Any>
                    docRef.update(updateMap).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        userId: String,
        notificationsEnabled: Boolean,
        preferredPortal: PortalType,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            db.collection("users").document(uid).update(
                mapOf(
                    "notificationsEnabled" to notificationsEnabled,
                    "preferredPortal" to preferredPortal.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- PORTAL BOOKMARKS ---

    fun observeBookmarks(userId: String): Flow<SyncedList<PortalBookmark>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/bookmarks"
        emitAll(
            db.collection("users").document(uid).collection("bookmarks")
                .limit(MAX_SYNCED_DOCS)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val list = snapshot.toObjects(
                        PortalBookmark::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<PortalBookmark> { it.pinned }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                    )
                    SyncedList(
                        items = list,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun addBookmark(
        userId: String,
        title: String,
        url: String,
        portalType: PortalType,
        note: String?,
        pinned: Boolean = true,
    ): Result<Unit> {
        var docPath = "users/$userId/bookmarks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val cleanTitle = title.trim().take(140)
            val cleanUrl = url.trim().take(500)
            require(cleanTitle.isNotEmpty()) { "Bookmark title cannot be empty" }
            require(cleanUrl.isNotEmpty()) { "Bookmark URL cannot be empty" }

            val docRef = db.collection("users").document(uid).collection("bookmarks").document()
            docPath = docRef.path
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "url" to cleanUrl,
                "portalType" to portalType.name,
                "note" to cleanNote,
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleBookmarkPin(
        userId: String,
        bookmarkId: String,
        pinned: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/bookmarks/$bookmarkId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(bookmarkId.isNotBlank()) { "Bookmark ID required" }
            db.collection("users").document(uid)
                .collection("bookmarks").document(bookmarkId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBookmark(userId: String, bookmarkId: String): Result<Unit> {
        val docPath = "users/$userId/bookmarks/$bookmarkId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(bookmarkId.isNotBlank()) { "Bookmark ID required" }
            db.collection("users").document(uid)
                .collection("bookmarks").document(bookmarkId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- SYNCED MESSAGES ---

    fun observeMessages(userId: String): Flow<SyncedList<SyncedMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .limit(MAX_SYNCED_DOCS)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val list = snapshot.toObjects(
                        SyncedMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    SyncedList(
                        items = list,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        userId: String,
        senderName: String,
        channel: MessageChannel,
        body: String,
        priority: MessagePriority,
        readFlag: Boolean = false,
    ): Result<Unit> {
        var docPath = "users/$userId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val cleanSender = senderName.trim().ifEmpty { "WalkerEntNet" }.take(100)
            val cleanBody = body.trim().take(2000)
            require(cleanBody.isNotEmpty()) { "Message body cannot be empty" }

            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "senderName" to cleanSender,
                "channel" to channel.name,
                "body" to cleanBody,
                "readFlag" to readFlag,
                "priority" to priority.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markMessageRead(
        userId: String,
        messageId: String,
        readFlag: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(messageId.isNotBlank()) { "Message ID required" }
            db.collection("users").document(uid)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "readFlag" to readFlag,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(userId: String, messageId: String): Result<Unit> {
        val docPath = "users/$userId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(messageId.isNotBlank()) { "Message ID required" }
            db.collection("users").document(uid)
                .collection("messages").document(messageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- SECURE CLOUD VAULT ---

    fun observeVaultItems(userId: String): Flow<SyncedList<VaultItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/vaultItems"
        emitAll(
            db.collection("users").document(uid).collection("vaultItems")
                .limit(MAX_SYNCED_DOCS)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val list = snapshot.toObjects(
                        VaultItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    SyncedList(
                        items = list,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun addVaultItem(
        userId: String,
        title: String,
        siteTarget: VaultSiteTarget,
        category: VaultCategory,
        mimeType: String,
        sizeBytes: Long,
        checksumSha256: String,
        notes: String,
        inlinePreview: String?,
        encryptedFlag: Boolean,
    ): Result<Unit> {
        var docPath = "users/$userId/vaultItems"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Vault item title cannot be empty" }
            val cleanMime = mimeType.trim().ifEmpty { "application/octet-stream" }.take(120)
            val cleanSize = sizeBytes.coerceIn(0L, 1_073_741_824L)
            val cleanSha = checksumSha256.trim().take(128)
            val cleanNotes = notes.trim().take(1000)
            val cleanPreview = inlinePreview?.takeIf { it.isNotEmpty() }?.take(8192)

            val docRef = db.collection("users").document(uid).collection("vaultItems").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "siteTarget" to siteTarget.name,
                "category" to category.name,
                "mimeType" to cleanMime,
                "sizeBytes" to cleanSize,
                "checksumSha256" to cleanSha,
                "notes" to cleanNotes,
                "inlinePreview" to cleanPreview,
                "encryptedFlag" to encryptedFlag,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleVaultLock(
        userId: String,
        itemId: String,
        encryptedFlag: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/vaultItems/$itemId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(itemId.isNotBlank()) { "Vault item ID required" }
            db.collection("users").document(uid)
                .collection("vaultItems").document(itemId)
                .update(
                    mapOf(
                        "encryptedFlag" to encryptedFlag,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVaultItem(userId: String, itemId: String): Result<Unit> {
        val docPath = "users/$userId/vaultItems/$itemId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(itemId.isNotBlank()) { "Vault item ID required" }
            db.collection("users").document(uid)
                .collection("vaultItems").document(itemId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    companion object {
        private const val MAX_SYNCED_DOCS = 50L

        @Volatile
        private var configuredDb: FirebaseFirestore? = null

        fun createConfiguredFirestore(appContext: Context): FirebaseFirestore {
            return configuredDb ?: synchronized(this) {
                configuredDb ?: run {
                    val databaseId = appContext.getString(R.string.firestore_database_id)
                    val instance = FirebaseFirestore.getInstance(databaseId)
                    runCatching {
                        instance.firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(persistentCacheSettings {})
                        }
                    }
                    configuredDb = instance
                    instance
                }
            }
        }
    }
}
