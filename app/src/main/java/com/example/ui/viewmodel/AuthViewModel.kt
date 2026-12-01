package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.SessionManager
import com.example.data.model.User
import com.example.data.remote.awaitTask
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AuthUiState(
    val isLoading: Boolean = false,
    val isAuthenticated: Boolean = false,
    val currentUser: User? = null,
    val userId: String? = null,
    val errorMessage: String? = null,
    val hasAttemptedSilentSignIn: Boolean = false
)

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionManager by lazy { SessionManager(application) }
    private val authRepository by lazy { AuthRepository(sessionManager, application) }
    private val firebaseAuth by lazy { Firebase.auth }

    private val _uiState = MutableStateFlow(AuthUiState(isLoading = true))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        checkExistingSession()
    }

    fun checkExistingSession() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_06: Firebase session restore BEGIN")
                val firebaseUser = runCatching { firebaseAuth.currentUser }.getOrNull()

                if (firebaseUser != null) {
                    val uid = firebaseUser.uid
                    val dbUser = authRepository.getCurrentUser(uid)
                    val initialUser = dbUser ?: User(
                        userId = uid,
                        email = firebaseUser.email ?: sessionManager.getActiveUserEmail() ?: "",
                        passwordHash = "",
                        name = firebaseUser.displayName ?: sessionManager.getActiveUserName() ?: "User",
                        role = sessionManager.getActiveUserRole()
                    )

                    authRepository.ensureLocalUser(initialUser, uid)
                    sessionManager.saveSession(
                        userId = uid,
                        token = uid,
                        name = initialUser.name,
                        email = initialUser.email,
                        role = initialUser.role
                    )

                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                isAuthenticated = true,
                                userId = uid,
                                currentUser = initialUser,
                                isLoading = false,
                                hasAttemptedSilentSignIn = true
                            )
                        }
                    }

                    // Sync profile and pull latest Cloud Firestore state in background
                    when (val synced = authRepository.signInWithFirebaseUser(firebaseUser)) {
                        is AuthResult.Success -> {
                            withContext(Dispatchers.Main) {
                                _uiState.update { it.copy(currentUser = synced.data) }
                            }
                        }
                        is AuthResult.Error -> {
                            Log.w("ShiPuAi_Startup", "Background cloud sync deferred: ${synced.message}")
                        }
                    }
                    Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_07: Session restore END (Authenticated)")
                } else {
                    if (sessionManager.isLoggedIn()) {
                        sessionManager.clearSession()
                    }
                    Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_07: Session restore END (Unauthenticated)")
                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                isAuthenticated = false,
                                userId = null,
                                currentUser = null,
                                isLoading = false
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.e("ShiPuAi_Startup", "ShiPuAI_STARTUP_07_ERROR: Error during session restore", e)
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            isAuthenticated = false,
                            userId = null,
                            currentUser = null,
                            isLoading = false
                        )
                    }
                }
            }
        }
    }

    fun signInWithGoogleIdToken(idToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = withContext(Dispatchers.IO) {
                    firebaseAuth.signInWithCredential(firebaseCredential).awaitTask()
                }
                val firebaseUser = authResult.user
                    ?: throw IllegalStateException("Google authentication succeeded without a Firebase user.")

                when (val result = authRepository.signInWithFirebaseUser(firebaseUser)) {
                    is AuthResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isAuthenticated = true,
                                currentUser = result.data,
                                userId = result.data.userId,
                                errorMessage = null,
                                hasAttemptedSilentSignIn = true
                            )
                        }
                    }
                    is AuthResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = result.message,
                                hasAttemptedSilentSignIn = true
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Google Sign-In failed", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Unable to complete Google Sign-In.",
                        hasAttemptedSilentSignIn = true
                    )
                }
            }
        }
    }

    fun logout(
        credentialManager: CredentialManager? = null,
        onBeforeSignOut: () -> Unit = {}
    ) {
        onBeforeSignOut()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            withContext(NonCancellable) {
                if (credentialManager != null) {
                    runCatching {
                        credentialManager.clearCredentialState(ClearCredentialStateRequest())
                    }.onFailure { err ->
                        Log.w("AuthViewModel", "Failed to clear credential state: ${err.message}")
                    }
                }
                authRepository.logout()
                runCatching { firebaseAuth.signOut() }
            }
            _uiState.value = AuthUiState(
                isAuthenticated = false,
                isLoading = false,
                hasAttemptedSilentSignIn = true
            )
        }
    }

    fun deleteAccount(
        credentialManager: CredentialManager? = null,
        onBeforeSignOut: () -> Unit = {}
    ) {
        val currentUserId = _uiState.value.userId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = withContext(NonCancellable) {
                val res = authRepository.deleteAccount(currentUserId)
                if (res is AuthResult.Success) {
                    withContext(Dispatchers.Main) { onBeforeSignOut() }
                    if (credentialManager != null) {
                        runCatching {
                            credentialManager.clearCredentialState(ClearCredentialStateRequest())
                        }
                    }
                    runCatching { firebaseAuth.signOut() }
                }
                res
            }
            when (result) {
                is AuthResult.Success -> {
                    _uiState.value = AuthUiState(
                        isAuthenticated = false,
                        isLoading = false,
                        hasAttemptedSilentSignIn = true
                    )
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun setLoading(loading: Boolean) {
        _uiState.update { it.copy(isLoading = loading) }
    }

    fun setError(message: String?) {
        _uiState.update { it.copy(isLoading = false, errorMessage = message) }
    }

    fun markSilentSignInAttempted() {
        _uiState.update { it.copy(hasAttemptedSilentSignIn = true) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
