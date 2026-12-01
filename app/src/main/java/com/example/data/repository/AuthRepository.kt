package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.local.SessionManager
import com.example.data.local.db.AppDatabase
import com.example.data.local.db.SessionEntity
import com.example.data.local.db.UserEntity
import com.example.data.local.db.UserPreferencesEntity
import com.example.data.model.User
import com.example.data.model.UserPreferences
import com.example.data.remote.CloudSyncService
import com.example.data.remote.FirestoreCloudSync
import com.example.data.sync.CloudSyncEngine
import com.example.util.PasswordHasher
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID

sealed class AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>()
    data class Error(val message: String) : AuthResult<Nothing>()
}

class AuthRepository(
    private val sessionManager: SessionManager,
    context: Context? = null
) {
    private val appContext: Context? = context?.applicationContext
    private val db: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    private val cloudService: CloudSyncService = CloudSyncService.getInstance()
    private val syncEngine: CloudSyncEngine by lazy { CloudSyncEngine.getInstance(appContext) }
    private val firestoreSync: FirestoreCloudSync? by lazy {
        appContext?.let { ctx ->
            runCatching { FirestoreCloudSync(ctx) }.getOrNull()
        }
    }

    suspend fun signInWithFirebaseUser(firebaseUser: FirebaseUser): AuthResult<User> = withContext(Dispatchers.IO) {
        try {
            val uid = firebaseUser.uid
            val cleanEmail = (firebaseUser.email ?: "user@shipu.ai").trim().lowercase()
            val cleanName = (firebaseUser.displayName ?: cleanEmail.substringBefore("@"))
                .trim()
                .ifBlank { "User" }

            // Sync or create profile in Cloud Firestore (gracefully falls back to local cache if offline)
            val syncedUser = firestoreSync?.syncUserProfile(firebaseUser)?.getOrNull()
                ?: db.userDao().getUserById(uid)?.toUser()?.copy(
                    email = cleanEmail,
                    name = cleanName
                )
                ?: User(
                    userId = uid,
                    email = cleanEmail,
                    passwordHash = "",
                    name = cleanName,
                    role = if (cleanEmail == "chitronbhattacharjee@gmail.com" && firebaseUser.isEmailVerified) "SUPER_ADMIN" else "USER"
                )

            // Cache user & preferences locally in Room for instant offline access
            db.userDao().insertUser(UserEntity.fromUser(syncedUser))
            if (db.userPreferencesDao().getPreferencesForUser(uid) == null) {
                db.userPreferencesDao().insertOrUpdatePreferences(
                    UserPreferencesEntity.fromUserPreferences(UserPreferences(userId = uid))
                )
            }
            db.sessionDao().insertSession(SessionEntity(token = uid, userId = uid))
            sessionManager.saveSession(uid, uid, syncedUser.name, syncedUser.email, syncedUser.role)

            // Restore conversations, messages, memories, and preferences from Cloud Firestore
            syncEngine.restoreUserDataFromFirestore(uid)

            Log.d("AuthRepository", "Authenticated & cloud-synced user $uid via Firebase/Google")
            AuthResult.Success(syncedUser)
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error during Google/Firebase sign-in", e)
            AuthResult.Error(e.localizedMessage ?: "Failed to sign in with Google")
        }
    }

    suspend fun signUp(email: String, password: String, name: String): AuthResult<User> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim().lowercase()
            val cleanName = name.trim()

            if (cleanEmail.isBlank() || password.isBlank() || cleanName.isBlank()) {
                return@withContext AuthResult.Error("All fields are required")
            }

            if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
                return@withContext AuthResult.Error("Please enter a valid email address")
            }

            if (password.length < 6) {
                return@withContext AuthResult.Error("Password must be at least 6 characters")
            }

            val cloudResp = cloudService.signUp(cleanEmail, password, cleanName)
            if (!cloudResp.success || cloudResp.user == null || cloudResp.sessionToken == null) {
                return@withContext AuthResult.Error(cloudResp.message ?: "Account with this email already exists")
            }

            val newUser = cloudResp.user
            val sessionToken = cloudResp.sessionToken

            db.userDao().insertUser(UserEntity.fromUser(newUser))
            val defaultPrefs = UserPreferences(userId = newUser.userId)
            db.userPreferencesDao().insertOrUpdatePreferences(UserPreferencesEntity.fromUserPreferences(defaultPrefs))
            db.sessionDao().insertSession(SessionEntity(token = sessionToken, userId = newUser.userId))
            sessionManager.saveSession(newUser.userId, sessionToken, cleanName, cleanEmail, newUser.role)
            syncEngine.restoreUserData(newUser.userId, sessionToken)

            AuthResult.Success(newUser)
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error during sign up", e)
            AuthResult.Error(e.localizedMessage ?: "Failed to create account")
        }
    }

    suspend fun login(email: String, password: String): AuthResult<User> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim().lowercase()
            if (cleanEmail.isBlank() || password.isBlank()) {
                return@withContext AuthResult.Error("Email and password are required")
            }

            val cloudResp = cloudService.login(cleanEmail, password)
            if (cloudResp.success && cloudResp.user != null && cloudResp.sessionToken != null) {
                val cloudUser = cloudResp.user
                val sessionToken = cloudResp.sessionToken

                sessionManager.saveSession(cloudUser.userId, sessionToken, cloudUser.name, cloudUser.email, cloudUser.role)
                db.sessionDao().insertSession(SessionEntity(token = sessionToken, userId = cloudUser.userId))
                syncEngine.restoreUserData(cloudUser.userId, sessionToken)

                return@withContext AuthResult.Success(cloudUser)
            }

            val userEntity = db.userDao().getUserByEmail(cleanEmail)
            if (userEntity != null) {
                val user = userEntity.toUser()
                val isValid = PasswordHasher.verifyPassword(password, user.passwordHash, cleanEmail)
                if (isValid) {
                    val sessionToken = UUID.randomUUID().toString()
                    db.sessionDao().insertSession(SessionEntity(token = sessionToken, userId = user.userId))
                    sessionManager.saveSession(user.userId, sessionToken, user.name, user.email, user.role)
                    return@withContext AuthResult.Success(user)
                }
            }

            AuthResult.Error(cloudResp.message ?: "Invalid email or password")
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error during login", e)
            AuthResult.Error(e.localizedMessage ?: "Failed to log in")
        }
    }

    suspend fun logout(): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        try {
            val token = sessionManager.getActiveToken()
            if (token != null) {
                runCatching { cloudService.logout(token) }
                runCatching { db.sessionDao().deleteSession(token) }
            }
            sessionManager.clearSession()
            true
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error during logout", e)
            sessionManager.clearSession()
            true
        }
    }

    suspend fun getCurrentUser(userId: String): User? = withContext(Dispatchers.IO) {
        try {
            val userEntity = db.userDao().getUserById(userId)
            userEntity?.toUser()
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error getting user $userId", e)
            null
        }
    }

    suspend fun ensureLocalUser(user: User, token: String?) = withContext(Dispatchers.IO) {
        try {
            if (db.userDao().getUserById(user.userId) == null) {
                db.userDao().insertUser(UserEntity.fromUser(user))
            }
            if (db.userPreferencesDao().getPreferencesForUser(user.userId) == null) {
                db.userPreferencesDao().insertOrUpdatePreferences(
                    UserPreferencesEntity.fromUserPreferences(UserPreferences(userId = user.userId))
                )
            }
            if (!token.isNullOrBlank() && db.sessionDao().getSessionForUser(user.userId) == null) {
                db.sessionDao().insertSession(SessionEntity(token = token, userId = user.userId))
            }
        } catch (e: Throwable) {
            Log.w("AuthRepository", "Unable to seed local user cache: ${e.message}")
        }
    }

    suspend fun deleteAccount(userId: String): AuthResult<Boolean> = withContext(NonCancellable + Dispatchers.IO) {
        try {
            val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            if (currentUid == userId) {
                firestoreSync?.deleteAllUserCloudData(userId)
            } else {
                val token = sessionManager.getActiveToken()
                if (token != null) {
                    runCatching { cloudService.deleteAccount(userId, token) }
                }
            }

            db.userDao().deleteUser(userId)
            db.conversationDao().deleteUserConversations(userId)
            db.messageDao().deleteUserMessages(userId)
            db.userMemoryDao().clearUserMemories(userId)
            db.userPreferencesDao().deleteUserPreferences(userId)
            db.sessionDao().deleteUserSessions(userId)
            db.syncOperationDao().clearUserOperations(userId)
            db.syncMetadataDao().clearMetadata(userId)

            sessionManager.clearSession()
            Log.d("AuthRepository", "Deleted account and all associated cloud & local data for $userId")
            AuthResult.Success(true)
        } catch (e: Throwable) {
            Log.e("AuthRepository", "Error deleting account $userId", e)
            AuthResult.Error(e.localizedMessage ?: "Failed to delete account")
        }
    }
}
