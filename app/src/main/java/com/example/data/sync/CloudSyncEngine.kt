package com.example.data.sync

import android.content.Context
import android.util.Log
import com.example.data.local.SessionManager
import com.example.data.local.db.*
import com.example.data.model.Conversation
import com.example.data.model.Message
import com.example.data.model.UserMemory
import com.example.data.model.UserPreferences
import com.example.data.remote.CloudSyncService
import com.example.data.remote.FirestoreCloudSync
import com.example.data.remote.model.PushSyncRequest
import com.example.data.remote.model.SyncOperationPayload
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed class SyncStatus {
    object Idle : SyncStatus()
    object Syncing : SyncStatus()
    data class Restoring(val progressMessage: String) : SyncStatus()
    data class Synced(val timestamp: Long = System.currentTimeMillis()) : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

/**
 * CloudSyncEngine coordinates real-time and background bidirectional synchronization
 * between the local Room database cache and Cloud Firestore.
 */
class CloudSyncEngine(
    context: Context? = null,
    private val cloudService: CloudSyncService = CloudSyncService.getInstance()
) {
    private val appContext: Context? = context?.applicationContext
    private val db: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    private val sessionManager: SessionManager? = appContext?.let { SessionManager(it) }
    private val firestoreSync: FirestoreCloudSync? by lazy {
        appContext?.let { ctx ->
            runCatching { FirestoreCloudSync(ctx) }.getOrNull()
        }
    }
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    companion object {
        private const val TAG = "CloudSyncEngine"

        @Volatile
        private var INSTANCE: CloudSyncEngine? = null

        fun getInstance(context: Context? = null): CloudSyncEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CloudSyncEngine(context).also { INSTANCE = it }
            }
        }
    }

    private fun currentFirebaseUid(): String? =
        runCatching { Firebase.auth.currentUser?.uid }.getOrNull()

    suspend fun restoreUserDataFromFirestore(userId: String): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            try {
                val fs = firestoreSync ?: return@withContext false
                if (currentFirebaseUid() != userId) return@withContext false

                _syncStatus.value = SyncStatus.Restoring("Restoring your data from Cloud...")

                // Push any unsynced local outbox operations before pulling remote state
                pushPendingOperationsToFirestore(userId, fs)

                val stateResult = fs.fetchUserCloudState(userId)
                val cloudState = stateResult.getOrElse { err ->
                    _syncStatus.value = SyncStatus.Error(err.localizedMessage ?: "Cloud restore failed")
                    return@withContext false
                }

                db.userDao().insertUser(UserEntity.fromUser(cloudState.user))
                db.userPreferencesDao().insertOrUpdatePreferences(
                    UserPreferencesEntity.fromUserPreferences(cloudState.preferences)
                )
                for (conv in cloudState.conversations) {
                    db.conversationDao().insertConversation(ConversationEntity.fromConversation(conv))
                }
                for (msg in cloudState.messages) {
                    db.messageDao().insertMessage(MessageEntity.fromMessage(msg))
                }
                for (mem in cloudState.memories) {
                    db.userMemoryDao().insertMemory(UserMemoryEntity.fromUserMemory(mem))
                }

                val globalState = cloudService.getGlobalCloudState()
                db.systemPromptDao().savePrompt(globalState.systemPrompt)
                for (knowledge in globalState.knowledgeList) {
                    db.knowledgeDao().insertOrUpdate(knowledge)
                }

                val existingMeta = db.syncMetadataDao().getMetadata(userId)
                db.syncMetadataDao().insertOrUpdate(
                    SyncMetadataEntity(
                        userId = userId,
                        lastSyncedAt = System.currentTimeMillis(),
                        dataRevision = (existingMeta?.dataRevision ?: 0L) + 1L,
                        conversationsRevision = cloudState.conversations.size.toLong(),
                        messagesRevision = cloudState.messages.size.toLong(),
                        memoriesRevision = cloudState.memories.size.toLong(),
                        preferencesRevision = 1L,
                        globalConfigRevision = globalState.globalConfigRevision,
                        isInitialRestoreCompleted = true
                    )
                )

                _syncStatus.value = SyncStatus.Synced()
                true
            } catch (e: Throwable) {
                Log.e(TAG, "Error restoring Firestore cloud state for user $userId", e)
                _syncStatus.value = SyncStatus.Error("Sync paused offline")
                false
            }
        }
    }

    suspend fun restoreUserData(userId: String, sessionToken: String): Boolean = withContext(Dispatchers.IO) {
        if (currentFirebaseUid() == userId && firestoreSync != null) {
            return@withContext restoreUserDataFromFirestore(userId)
        }

        syncMutex.withLock {
            try {
                _syncStatus.value = SyncStatus.Restoring("Restoring your data from Cloud...")
                val cloudState = cloudService.pullUserCloudState(userId, sessionToken)

                db.userDao().insertUser(UserEntity.fromUser(cloudState.user))
                db.userPreferencesDao().insertOrUpdatePreferences(
                    UserPreferencesEntity.fromUserPreferences(cloudState.preferences)
                )
                for (conv in cloudState.conversations) {
                    db.conversationDao().insertConversation(ConversationEntity.fromConversation(conv))
                }
                for (msg in cloudState.messages) {
                    db.messageDao().insertMessage(MessageEntity.fromMessage(msg))
                }
                for (mem in cloudState.memories) {
                    db.userMemoryDao().insertMemory(UserMemoryEntity.fromUserMemory(mem))
                }

                val globalState = cloudService.getGlobalCloudState()
                db.systemPromptDao().savePrompt(globalState.systemPrompt)
                for (knowledge in globalState.knowledgeList) {
                    db.knowledgeDao().insertOrUpdate(knowledge)
                }

                val metadata = SyncMetadataEntity(
                    userId = userId,
                    lastSyncedAt = System.currentTimeMillis(),
                    dataRevision = cloudState.manifest.dataRevision,
                    conversationsRevision = cloudState.manifest.conversationsRevision,
                    messagesRevision = cloudState.manifest.messagesRevision,
                    memoriesRevision = cloudState.manifest.memoriesRevision,
                    preferencesRevision = cloudState.manifest.preferencesRevision,
                    globalConfigRevision = globalState.globalConfigRevision,
                    isInitialRestoreCompleted = true
                )
                db.syncMetadataDao().insertOrUpdate(metadata)

                _syncStatus.value = SyncStatus.Synced()
                true
            } catch (e: Throwable) {
                Log.e(TAG, "Error restoring cloud state for user $userId", e)
                _syncStatus.value = SyncStatus.Error("Failed to restore cloud state: ${e.localizedMessage}")
                false
            }
        }
    }

    suspend fun enqueueOperation(
        userId: String,
        entityType: String,
        entityId: String,
        operationType: String,
        payloadJson: String
    ) = withContext(Dispatchers.IO) {
        try {
            val op = SyncOperationEntity(
                userId = userId,
                entityType = entityType,
                entityId = entityId,
                operationType = operationType,
                payloadJson = payloadJson,
                createdAt = System.currentTimeMillis(),
                status = "PENDING"
            )
            db.syncOperationDao().insertOperation(op)
            triggerBackgroundSync(userId)
        } catch (e: Throwable) {
            Log.e(TAG, "Error enqueuing sync operation", e)
        }
    }

    fun triggerBackgroundSync(userId: String) {
        val token = sessionManager?.getActiveToken() ?: currentFirebaseUid() ?: return
        syncScope.launch {
            syncUserData(userId, token)
        }
    }

    private suspend fun pushPendingOperationsToFirestore(
        userId: String,
        fs: FirestoreCloudSync
    ): Boolean {
        val pendingOps = db.syncOperationDao().getPendingOperations(userId)
        if (pendingOps.isEmpty()) return true

        var allSucceeded = true
        val completedIds = mutableListOf<String>()

        for (op in pendingOps) {
            val result = try {
                when (op.entityType) {
                    "CONVERSATION" -> {
                        if (op.operationType == "DELETE") {
                            fs.deleteConversation(userId, op.entityId)
                        } else {
                            val json = JSONObject(op.payloadJson)
                            val conv = Conversation(
                                conversationId = op.entityId,
                                userId = userId,
                                title = json.optString("title", "New Chat"),
                                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = json.optLong("updatedAt", System.currentTimeMillis()),
                                isPinned = json.optBoolean("isPinned", false),
                                isArchived = json.optBoolean("isArchived", false)
                            )
                            fs.upsertConversation(userId, conv)
                        }
                    }

                    "MESSAGE" -> {
                        if (op.operationType == "DELETE") {
                            fs.deleteMessage(userId, op.entityId)
                        } else {
                            val json = JSONObject(op.payloadJson)
                            val convId = json.optString("conversationId")
                            if (convId.isBlank()) {
                                Result.success(Unit)
                            } else {
                                val msg = Message(
                                    messageId = op.entityId,
                                    conversationId = convId,
                                    userId = userId,
                                    role = json.optString("role", "user"),
                                    content = json.optString("content", ""),
                                    createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                                    tokenCount = json.optInt("tokenCount", 0)
                                )
                                fs.upsertMessage(userId, msg)
                            }
                        }
                    }

                    "MEMORY" -> {
                        if (op.operationType == "DELETE") {
                            fs.deleteMemory(userId, op.entityId)
                        } else {
                            val json = JSONObject(op.payloadJson)
                            val mem = UserMemory(
                                memoryId = op.entityId,
                                userId = userId,
                                fact = json.optString("fact", ""),
                                category = json.optString("category", "general"),
                                sourceMessageId = if (json.isNull("sourceMessageId")) null else json.optString("sourceMessageId"),
                                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
                            )
                            fs.upsertMemory(userId, mem)
                        }
                    }

                    "PREFERENCES" -> {
                        val json = JSONObject(op.payloadJson)
                        val prefs = UserPreferences(
                            userId = userId,
                            theme = json.optString("theme", "dark"),
                            defaultModel = json.optString("defaultModel", "openrouter/free"),
                            temperature = json.optDouble("temperature", 0.7).toFloat(),
                            maxTokens = json.optInt("maxTokens", 2048),
                            customSystemPrompt = json.optString("customSystemPrompt", ""),
                            autoMemoryEnabled = json.optBoolean("autoMemoryEnabled", true),
                            updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
                        )
                        fs.upsertPreferences(userId, prefs)
                    }

                    else -> Result.success(Unit)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }

            if (result.isSuccess) {
                completedIds.add(op.operationId)
            } else {
                allSucceeded = false
            }
        }

        if (completedIds.isNotEmpty()) {
            db.syncOperationDao().deleteOperations(completedIds)
        }
        return allSucceeded
    }

    suspend fun syncUserData(userId: String, sessionToken: String): Boolean = withContext(Dispatchers.IO) {
        if (currentFirebaseUid() == userId && firestoreSync != null) {
            if (syncMutex.isLocked) return@withContext true
            return@withContext syncMutex.withLock {
                try {
                    _syncStatus.value = SyncStatus.Syncing
                    val fs = firestoreSync!!
                    val pushedAll = pushPendingOperationsToFirestore(userId, fs)
                    val localMeta = db.syncMetadataDao().getMetadata(userId)

                    // Only pull/overwrite local DB if all pending local writes were flushed cleanly
                    if (pushedAll) {
                        val cloudState = fs.fetchUserCloudState(userId).getOrNull()
                        if (cloudState != null) {
                            for (conv in cloudState.conversations) {
                                db.conversationDao().insertConversation(ConversationEntity.fromConversation(conv))
                            }
                            for (msg in cloudState.messages) {
                                db.messageDao().insertMessage(MessageEntity.fromMessage(msg))
                            }
                            for (mem in cloudState.memories) {
                                db.userMemoryDao().insertMemory(UserMemoryEntity.fromUserMemory(mem))
                            }
                            if (localMeta == null || !localMeta.isInitialRestoreCompleted) {
                                db.userPreferencesDao().insertOrUpdatePreferences(
                                    UserPreferencesEntity.fromUserPreferences(cloudState.preferences)
                                )
                            }
                            db.syncMetadataDao().insertOrUpdate(
                                SyncMetadataEntity(
                                    userId = userId,
                                    lastSyncedAt = System.currentTimeMillis(),
                                    dataRevision = (localMeta?.dataRevision ?: 0L) + 1L,
                                    conversationsRevision = cloudState.conversations.size.toLong(),
                                    messagesRevision = cloudState.messages.size.toLong(),
                                    memoriesRevision = cloudState.memories.size.toLong(),
                                    preferencesRevision = 1L,
                                    globalConfigRevision = localMeta?.globalConfigRevision ?: 1L,
                                    isInitialRestoreCompleted = true
                                )
                            )
                        }
                    }

                    _syncStatus.value = SyncStatus.Synced()
                    pushedAll
                } catch (e: Throwable) {
                    Log.w(TAG, "Firestore sync paused (offline/retry later): ${e.message}")
                    _syncStatus.value = SyncStatus.Synced()
                    false
                }
            }
        }

        if (syncMutex.isLocked) {
            return@withContext true
        }

        syncMutex.withLock {
            try {
                _syncStatus.value = SyncStatus.Syncing

                val pendingOps = db.syncOperationDao().getPendingOperations(userId)
                if (pendingOps.isNotEmpty()) {
                    val payloads = pendingOps.map {
                        SyncOperationPayload(
                            operationId = it.operationId,
                            userId = it.userId,
                            entityType = it.entityType,
                            entityId = it.entityId,
                            operationType = it.operationType,
                            payloadJson = it.payloadJson,
                            createdAt = it.createdAt,
                            revision = it.revision
                        )
                    }

                    val pushResponse = cloudService.pushSyncOperations(
                        PushSyncRequest(
                            userId = userId,
                            sessionToken = sessionToken,
                            operations = payloads
                        )
                    )

                    if (pushResponse.success) {
                        val completedIds = pendingOps.map { it.operationId }
                        db.syncOperationDao().deleteOperations(completedIds)
                    }
                }

                val cloudManifest = try {
                    cloudService.getCloudManifest(userId, sessionToken)
                } catch (_: SecurityException) {
                    _syncStatus.value = SyncStatus.Synced()
                    return@withContext true
                }
                val localMetadata = db.syncMetadataDao().getMetadata(userId)

                if (localMetadata == null || !localMetadata.isInitialRestoreCompleted || cloudManifest.dataRevision > localMetadata.dataRevision) {
                    val cloudState = cloudService.pullUserCloudState(userId, sessionToken)
                    for (conv in cloudState.conversations) {
                        db.conversationDao().insertConversation(ConversationEntity.fromConversation(conv))
                    }
                    for (msg in cloudState.messages) {
                        db.messageDao().insertMessage(MessageEntity.fromMessage(msg))
                    }
                    for (mem in cloudState.memories) {
                        db.userMemoryDao().insertMemory(UserMemoryEntity.fromUserMemory(mem))
                    }
                    db.userPreferencesDao().insertOrUpdatePreferences(
                        UserPreferencesEntity.fromUserPreferences(cloudState.preferences)
                    )
                }

                val globalState = cloudService.getGlobalCloudState()
                val currentLocalGlobalRev = localMetadata?.globalConfigRevision ?: 0L
                if (globalState.globalConfigRevision > currentLocalGlobalRev) {
                    db.systemPromptDao().savePrompt(globalState.systemPrompt)
                    for (knowledge in globalState.knowledgeList) {
                        db.knowledgeDao().insertOrUpdate(knowledge)
                    }
                }

                val updatedMetadata = SyncMetadataEntity(
                    userId = userId,
                    lastSyncedAt = System.currentTimeMillis(),
                    dataRevision = cloudManifest.dataRevision,
                    conversationsRevision = cloudManifest.conversationsRevision,
                    messagesRevision = cloudManifest.messagesRevision,
                    memoriesRevision = cloudManifest.memoriesRevision,
                    preferencesRevision = cloudManifest.preferencesRevision,
                    globalConfigRevision = globalState.globalConfigRevision,
                    isInitialRestoreCompleted = true
                )
                db.syncMetadataDao().insertOrUpdate(updatedMetadata)

                _syncStatus.value = SyncStatus.Synced()
                true
            } catch (e: Throwable) {
                Log.e(TAG, "Sync failed for user $userId", e)
                _syncStatus.value = SyncStatus.Error("Sync error: ${e.localizedMessage}")
                false
            }
        }
    }
}

