package com.example.data.remote

import android.content.Context
import com.example.data.model.Conversation
import com.example.data.model.Message
import com.example.data.model.User
import com.example.data.model.UserMemory
import com.example.data.model.UserPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

data class FirestoreRestoredState(
    val user: User,
    val preferences: UserPreferences,
    val conversations: List<Conversation>,
    val messages: List<Message>,
    val memories: List<UserMemory>
)

class FirestoreCloudSync(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(getNamedFirestore(context))

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in user changed; refusing cross-user Firestore operation.")
        }
        return uid
    }

    private fun sanitizeId(rawId: String): String {
        val cleaned = rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return cleaned.take(128).ifBlank { "id_${System.currentTimeMillis()}" }
    }

    suspend fun syncUserProfile(firebaseUser: FirebaseUser): Result<User> {
        val uid = firebaseUser.uid
        val docPath = "users/$uid"
        return try {
            requireUserId(uid)
            val docRef = db.collection("users").document(uid)
            val existingSnap = docRef.get().awaitTask()

            val cleanEmail = (firebaseUser.email ?: "user@shipu.ai").trim().lowercase().take(254)
            val cleanName = (firebaseUser.displayName ?: cleanEmail.substringBefore("@"))
                .trim()
                .take(120)
                .ifBlank { "User" }
            val assignedRole = if (
                cleanEmail == "chitronbhattacharjee@gmail.com" &&
                firebaseUser.isEmailVerified
            ) {
                "SUPER_ADMIN"
            } else {
                "USER"
            }

            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "email" to cleanEmail,
                    "name" to cleanName,
                    "role" to assignedRole,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).awaitTask()
                Result.success(
                    User(
                        userId = uid,
                        email = cleanEmail,
                        passwordHash = "",
                        name = cleanName,
                        role = assignedRole
                    )
                )
            } else {
                val existingRole = existingSnap.getString("role") ?: assignedRole
                val updatePayload = mapOf(
                    "name" to cleanName,
                    "email" to cleanEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).awaitTask()
                val profile = existingSnap.toObject(
                    FirestoreUserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                Result.success(
                    (profile?.toUser() ?: User(userId = uid, email = cleanEmail, passwordHash = "", name = cleanName, role = existingRole))
                        .copy(name = cleanName, email = cleanEmail)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchUserCloudState(userId: String): Result<FirestoreRestoredState> {
        val basePath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val userDocRef = db.collection("users").document(uid)
            val userSnap = userDocRef.get().awaitTask()
            val firebaseUser = auth.currentUser
            val user = if (userSnap.exists()) {
                userSnap.toObject(
                    FirestoreUserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toUser() ?: User(
                    userId = uid,
                    email = firebaseUser?.email ?: "",
                    passwordHash = "",
                    name = firebaseUser?.displayName ?: "User"
                )
            } else {
                User(
                    userId = uid,
                    email = firebaseUser?.email ?: "",
                    passwordHash = "",
                    name = firebaseUser?.displayName ?: "User"
                )
            }

            val prefSnap = userDocRef.collection("preferences").document("default").get().awaitTask()
            val prefs = if (prefSnap.exists()) {
                prefSnap.toObject(
                    FirestoreUserPreferences::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toUserPreferences(uid) ?: UserPreferences(userId = uid, theme = "dark")
            } else {
                UserPreferences(userId = uid, theme = "dark")
            }

            val convSnaps = userDocRef.collection("conversations").get().awaitTask()
            val conversations = convSnaps.toObjects(
                FirestoreConversation::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).map { it.toConversation() }
                .sortedByDescending { it.updatedAt }

            val msgSnaps = userDocRef.collection("messages").get().awaitTask()
            val messages = msgSnaps.toObjects(
                FirestoreMessage::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).map { it.toMessage() }
                .sortedBy { it.createdAt }

            val memSnaps = userDocRef.collection("memories").get().awaitTask()
            val memories = memSnaps.toObjects(
                FirestoreUserMemory::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).map { it.toUserMemory() }
                .sortedByDescending { it.updatedAt }

            Result.success(
                FirestoreRestoredState(
                    user = user,
                    preferences = prefs,
                    conversations = conversations,
                    messages = messages,
                    memories = memories
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, basePath)
            Result.failure(e)
        }
    }

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/conversations"
        emitAll(
            db.collection("users").document(uid).collection("conversations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreConversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toConversation() }
                        .sortedByDescending { it.updatedAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String): Flow<List<Message>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toMessage() }
                        .sortedBy { it.createdAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertConversation(userId: String, conversation: Conversation): Result<Unit> {
        val convId = sanitizeId(conversation.conversationId)
        val docPath = "users/$userId/conversations/$convId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("conversations").document(convId)
            val cleanTitle = conversation.title.trim().take(200).ifBlank { "New Chat" }
            val existingSnap = docRef.get().awaitTask()

            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "pinned" to conversation.isPinned,
                    "archived" to conversation.isArchived,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).awaitTask()
            } else {
                val updatePayload = mapOf(
                    "title" to cleanTitle,
                    "pinned" to conversation.isPinned,
                    "archived" to conversation.isArchived,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).awaitTask()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val convId = sanitizeId(conversationId)
        val docPath = "users/$userId/conversations/$convId"
        return try {
            val uid = requireUserId(userId)
            val userDoc = db.collection("users").document(uid)

            val msgsQuery = userDoc.collection("messages")
                .whereEqualTo("conversationId", convId)
                .get()
                .awaitTask()

            val batch = db.batch()
            for (msgDoc in msgsQuery.documents) {
                batch.delete(msgDoc.reference)
            }
            batch.delete(userDoc.collection("conversations").document(convId))
            batch.commit().awaitTask()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertMessage(userId: String, message: Message): Result<Unit> {
        val msgId = sanitizeId(message.messageId)
        val convId = sanitizeId(message.conversationId)
        val docPath = "users/$userId/messages/$msgId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("messages").document(msgId)
            val cleanRole = when (message.role) {
                "user", "assistant", "system" -> message.role
                else -> "user"
            }
            val cleanContent = message.content.take(50000)
            val cleanTokenCount = message.tokenCount.coerceIn(0, 1_000_000)
            val existingSnap = docRef.get().awaitTask()

            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "conversationId" to convId,
                    "role" to cleanRole,
                    "content" to cleanContent,
                    "tokenCount" to cleanTokenCount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).awaitTask()
            } else {
                val updatePayload = mapOf(
                    "content" to cleanContent,
                    "tokenCount" to cleanTokenCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).awaitTask()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(userId: String, messageId: String): Result<Unit> {
        val msgId = sanitizeId(messageId)
        val docPath = "users/$userId/messages/$msgId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid)
                .collection("messages").document(msgId)
                .delete()
                .awaitTask()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertMemory(userId: String, memory: UserMemory): Result<Unit> {
        val memId = sanitizeId(memory.memoryId)
        val docPath = "users/$userId/memories/$memId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("memories").document(memId)
            val cleanFact = memory.fact.trim().take(1000)
            if (cleanFact.isEmpty()) return Result.success(Unit)
            val cleanCategory = memory.category.trim().take(50).ifBlank { "general" }
            val cleanSourceMsgId = memory.sourceMessageId?.takeIf { it.isNotBlank() }?.let(::sanitizeId)
            val existingSnap = docRef.get().awaitTask()

            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "fact" to cleanFact,
                    "category" to cleanCategory,
                    "sourceMessageId" to cleanSourceMsgId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).awaitTask()
            } else {
                val updatePayload = mapOf(
                    "fact" to cleanFact,
                    "category" to cleanCategory,
                    "sourceMessageId" to cleanSourceMsgId,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updatePayload).awaitTask()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val memId = sanitizeId(memoryId)
        val docPath = "users/$userId/memories/$memId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid)
                .collection("memories").document(memId)
                .delete()
                .awaitTask()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertPreferences(userId: String, prefs: UserPreferences): Result<Unit> {
        val docPath = "users/$userId/preferences/default"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("preferences").document("default")
            val cleanTheme = when (prefs.theme) {
                "light", "dark", "system" -> prefs.theme
                else -> "dark"
            }
            val cleanModel = prefs.defaultModel.trim().take(120).ifBlank { "openrouter/free" }
            val cleanTemp = prefs.temperature.toDouble().coerceIn(0.0, 2.0)
            val cleanMaxTokens = prefs.maxTokens.coerceIn(64, 32768)
            val cleanPrompt = prefs.customSystemPrompt.take(4000)
            val existingSnap = docRef.get().awaitTask()

            if (!existingSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "theme" to cleanTheme,
                    "defaultModel" to cleanModel,
                    "temperature" to cleanTemp,
                    "maxTokens" to cleanMaxTokens,
                    "customSystemPrompt" to cleanPrompt,
                    "autoMemoryEnabled" to prefs.autoMemoryEnabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).awaitTask()
            } else {
                val updatePayload = mapOf(
                    "theme" to cleanTheme,
                    "defaultModel" to cleanModel,
                    "temperature" to cleanTemp,
                    "maxTokens" to cleanMaxTokens,
                    "customSystemPrompt" to cleanPrompt,
                    "autoMemoryEnabled" to prefs.autoMemoryEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).awaitTask()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserCloudData(userId: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val userDoc = db.collection("users").document(uid)
            val subcollections = listOf("messages", "conversations", "memories", "preferences")
            for (sub in subcollections) {
                val docs = userDoc.collection(sub).get().awaitTask().documents
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().awaitTask()
                }
            }
            userDoc.delete().awaitTask()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
