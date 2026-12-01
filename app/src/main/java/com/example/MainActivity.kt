package com.example

import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.remote.getNamedFirestore
import com.example.ui.screen.AuthScreen
import com.example.ui.screen.MainChatScreen
import com.example.ui.screen.SplashScreen
import com.example.ui.screen.attemptAutoSignIn
import com.example.ui.theme.ShiPuAiTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ChatViewModel

/**
 * Main Activity entry point for ShiPu AI.
 * Handles edge-to-edge layout, Theme dynamic switching, startup SplashScreen animation,
 * Credential Manager silent auto-login, and UID-scoped authenticated ChatViewModel routing.
 */
class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_03: MainActivity.onCreate BEGIN")
        enableEdgeToEdge()

        setContent {
            Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_04: Compose setContent BEGIN")
            val context = LocalContext.current
            val credentialManager = remember(context) { CredentialManager.create(context) }
            val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()

            var isSplashVisible by remember { mutableStateOf(true) }
            var activeDarkTheme by remember { mutableStateOf(true) }

            // Attempt one-tap silent Google auto-sign-in for returning users when unauthenticated
            LaunchedEffect(
                authUiState.isAuthenticated,
                authUiState.isLoading,
                authUiState.hasAttemptedSilentSignIn
            ) {
                if (!authUiState.isAuthenticated &&
                    !authUiState.isLoading &&
                    !authUiState.hasAttemptedSilentSignIn
                ) {
                    Log.d("ShiPuAi_Startup", "ShiPuAI_STARTUP_05: Attempting silent Google auto sign-in")
                    attemptAutoSignIn(context, authViewModel)
                }
            }

            ShiPuAiTheme(darkTheme = activeDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Crossfade(
                        targetState = isSplashVisible,
                        animationSpec = tween(durationMillis = 400),
                        label = "splash_transition"
                    ) { splashActive ->
                        if (splashActive) {
                            SplashScreen(
                                onSplashFinished = { isSplashVisible = false }
                            )
                        } else {
                            Crossfade(
                                targetState = authUiState.isAuthenticated && authUiState.userId != null,
                                animationSpec = tween(durationMillis = 400),
                                label = "auth_chat_transition"
                            ) { isAuthenticated ->
                                val uid = authUiState.userId
                                if (isAuthenticated && uid != null) {
                                    key(uid) {
                                        val app = context.applicationContext as Application
                                        val firestoreDb = remember(app) { getNamedFirestore(app) }
                                        val chatViewModel: ChatViewModel = viewModel(
                                            key = uid,
                                            factory = viewModelFactory {
                                                initializer {
                                                    ChatViewModel(
                                                        application = app,
                                                        initialUserId = uid,
                                                        firestoreDb = firestoreDb
                                                    )
                                                }
                                            }
                                        )
                                        val chatUiState by chatViewModel.uiState.collectAsStateWithLifecycle()

                                        LaunchedEffect(chatUiState.isDarkTheme) {
                                            activeDarkTheme = chatUiState.isDarkTheme
                                        }

                                        MainChatScreen(
                                            chatViewModel = chatViewModel,
                                            chatUiState = chatUiState,
                                            authUiState = authUiState,
                                            onLogout = {
                                                chatViewModel.clearSessionJobs()
                                                authViewModel.logout(credentialManager)
                                            },
                                            onDeleteAccount = {
                                                authViewModel.deleteAccount(
                                                    credentialManager = credentialManager,
                                                    onBeforeSignOut = { chatViewModel.clearSessionJobs() }
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    AuthScreen(
                                        authViewModel = authViewModel,
                                        uiState = authUiState
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
