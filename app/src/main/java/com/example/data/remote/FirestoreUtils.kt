package com.example.data.remote

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.data.model.Conversation
import com.example.data.model.Message
import com.example.data.model.User
import com.example.data.model.UserMemory
import com.example.data.model.UserPreferences
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.shipu.ai.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun getNamedFirestore(context: Context): FirebaseFirestore {
    val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
    return FirebaseFirestore.getInstance(databaseId)
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result ->
        if (continuation.isActive) {
            continuation.resume(result)
        }
    }
    addOnFailureListener { exception ->
        if (continuation.isActive) {
            continuation.resumeWithException(exception)
        }
    }
    addOnCanceledListener {
        if (continuation.isActive) {
            continuation.cancel()
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfile(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val email: String = "",
    val name: String = "",
    val role: String = "USER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toUser(): User = User(
        userId = userId.ifBlank { docId },
        email = email,
        passwordHash = "",
        name = name.ifBlank { "User" },
        role = role.ifBlank { "USER" },
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserPreferences(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val theme: String = "dark",
    val defaultModel: String = "openrouter/free",
    val temperature: Double = 0.7,
    val maxTokens: Long = 2048L,
    val customSystemPrompt: String = "",
    val autoMemoryEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toUserPreferences(fallbackUserId: String): UserPreferences = UserPreferences(
        userId = userId.ifBlank { fallbackUserId },
        theme = theme.ifBlank { "dark" },
        defaultModel = defaultModel.ifBlank { "openrouter/free" },
        temperature = temperature.toFloat(),
        maxTokens = maxTokens.toInt().coerceIn(64, 32768),
        customSystemPrompt = customSystemPrompt,
        autoMemoryEnabled = autoMemoryEnabled,
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreConversation(
    @DocumentId val conversationId: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toConversation(): Conversation = Conversation(
        conversationId = conversationId,
        userId = userId,
        title = title.ifBlank { "New Chat" },
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
        isPinned = pinned,
        isArchived = archived
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreMessage(
    @DocumentId val messageId: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val tokenCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toMessage(): Message = Message(
        messageId = messageId,
        conversationId = conversationId,
        userId = userId,
        role = role.ifBlank { "user" },
        content = content,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        tokenCount = tokenCount.toInt().coerceAtLeast(0)
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserMemory(
    @DocumentId val memoryId: String = "",
    val userId: String = "",
    val fact: String = "",
    val category: String = "general",
    val sourceMessageId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toUserMemory(): UserMemory = UserMemory(
        memoryId = memoryId,
        userId = userId,
        fact = fact,
        category = category.ifBlank { "general" },
        sourceMessageId = sourceMessageId,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}
