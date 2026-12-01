package com.example.ui.screen

import android.content.Context
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.OfflineBolt
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.ui.component.BorderlessGlassSurface
import com.example.ui.component.MorphyCmykBackdrop
import com.example.ui.theme.BrandAccentDark
import com.example.ui.theme.BrandAccentLight
import com.example.ui.theme.CmykCyanInk
import com.example.ui.theme.CmykMagentaInk
import com.example.ui.theme.CmykYellowInk
import com.example.ui.viewmodel.AuthUiState
import com.example.ui.viewmodel.AuthViewModel
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.shipu.ai.R
import kotlinx.coroutines.launch

/**
 * Silent returning-user Google Sign-In using Credential Manager (`GetGoogleIdOption`).
 * Runs once per unauthenticated launch; if no authorized account is cached, fails silently.
 */
suspend fun attemptAutoSignIn(
    context: Context,
    authViewModel: AuthViewModel
) {
    authViewModel.markSilentSignInAttempted()
    val serverClientId = runCatching { context.getString(R.string.default_web_client_id) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: return

    val credentialManager = CredentialManager.create(context)
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(serverClientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    try {
        val result = credentialManager.getCredential(context = context, request = request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            authViewModel.signInWithGoogleIdToken(googleIdTokenCredential.idToken)
        }
    } catch (_: NoCredentialException) {
        // Expected on first launch before the user signs in explicitly.
    } catch (_: GetCredentialCancellationException) {
        // User dismissed auto-select prompt; wait for explicit Sign-In tap.
    } catch (e: GetCredentialException) {
        Log.d("AuthScreen", "Silent Google auto sign-in skipped: ${e.message}")
    } catch (e: Throwable) {
        Log.d("AuthScreen", "Silent Google auto sign-in error: ${e.message}")
    }
}

/**
 * Interactive Google Sign-In using Credential Manager (`GetSignInWithGoogleOption`).
 */
suspend fun launchInteractiveGoogleSignIn(
    context: Context,
    authViewModel: AuthViewModel
) {
    val serverClientId = runCatching { context.getString(R.string.default_web_client_id) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    if (serverClientId == null) {
        authViewModel.setError("Google Sign-In is temporarily unavailable.")
        return
    }

    authViewModel.clearError()
    authViewModel.setLoading(true)

    val credentialManager = CredentialManager.create(context)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    try {
        val result = credentialManager.getCredential(context = context, request = request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            authViewModel.signInWithGoogleIdToken(googleIdTokenCredential.idToken)
        } else {
            authViewModel.setError("Unexpected sign-in credential received.")
        }
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
        authViewModel.setLoading(false)
    } catch (e: GetCredentialException) {
        Log.e("Auth", "Google Sign-In failed: ${e.message}", e)
        authViewModel.setError("Google Sign-In could not be completed. Please try again.")
    } catch (e: Throwable) {
        Log.e("Auth", "Unexpected error during Google Sign-In: ${e.message}", e)
        authViewModel.setError("Unable to sign in right now. Please try again.")
    }
}

/**
 * Premium, borderless, frosted-glass & morphy Authentication Screen for ShiPu AI.
 * Uses Google Sign-In via Credential Manager so chats, memories, and settings sync
 * seamlessly across devices via Cloud Firestore.
 */
@Composable
fun AuthScreen(
    authViewModel: AuthViewModel,
    uiState: AuthUiState
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val entranceAlpha = remember { Animatable(0f) }
    val entranceScale = remember { Animatable(0.95f) }

    LaunchedEffect(Unit) {
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
            )
        }
        launch {
            entranceScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "logo_morph")
    val morphCornerA by infiniteTransition.animateFloat(
        initialValue = 18f,
        targetValue = 30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "corner_a"
    )
    val morphCornerB by infiniteTransition.animateFloat(
        initialValue = 30f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "corner_b"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("auth_container")
    ) {
        MorphyCmykBackdrop()

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 440.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(entranceAlpha.value)
                        .scale(entranceScale.value)
                ) {
                    val morphShape = RoundedCornerShape(
                        topStart = morphCornerA.dp,
                        topEnd = morphCornerB.dp,
                        bottomEnd = morphCornerA.dp,
                        bottomStart = morphCornerB.dp
                    )
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(morphShape)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        CmykCyanInk.copy(alpha = 0.24f),
                                        CmykMagentaInk.copy(alpha = 0.16f),
                                        Color.White.copy(alpha = 0.06f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher),
                            contentDescription = "ShiPu AI Logo",
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "ShiPu AI",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Your cloud-synced workspace",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Sign in with Google to access your chats, personal memories, and preferences on any phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(26.dp))

                BorderlessGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(entranceAlpha.value),
                    cornerRadiusDp = 28f
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (uiState.errorMessage != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CmykMagentaInk.copy(alpha = 0.22f))
                            ) {
                                Text(
                                    text = uiState.errorMessage,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        CloudSyncHighlightRow(
                            icon = Icons.Outlined.CloudSync,
                            tint = CmykCyanInk,
                            title = "Real-Time Cloud Sync",
                            subtitle = "Pick up conversations seamlessly on any device"
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CloudSyncHighlightRow(
                            icon = Icons.Outlined.Psychology,
                            tint = CmykMagentaInk,
                            title = "Persistent Personal Memory",
                            subtitle = "Your AI context and settings stay safely backed up"
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CloudSyncHighlightRow(
                            icon = Icons.Outlined.OfflineBolt,
                            tint = CmykYellowInk,
                            title = "Instant Offline Access",
                            subtitle = "Read cached threads anytime, even without network"
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        val buttonInteraction = remember { MutableInteractionSource() }
                        val isPressed by buttonInteraction.collectIsPressedAsState()
                        val buttonScale by animateFloatAsState(
                            targetValue = if (isPressed) 0.98f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "cta_scale"
                        )
                        val ctaShape = RoundedCornerShape(18.dp)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .scale(buttonScale)
                                .clip(ctaShape)
                                .background(
                                    brush = Brush.linearGradient(
                                        colors = if (uiState.isLoading) {
                                            listOf(
                                                CmykCyanInk.copy(alpha = 0.45f),
                                                BrandAccentDark.copy(alpha = 0.45f)
                                            )
                                        } else {
                                            listOf(
                                                CmykCyanInk,
                                                BrandAccentDark
                                            )
                                        }
                                    )
                                )
                                .clickable(
                                    interactionSource = buttonInteraction,
                                    indication = ripple(color = Color.White),
                                    enabled = !uiState.isLoading,
                                    role = Role.Button,
                                    onClick = {
                                        coroutineScope.launch {
                                            launchInteractiveGoogleSignIn(context, authViewModel)
                                        }
                                    }
                                )
                                .testTag("google_sign_in_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (uiState.isLoading) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Signing in with Google...",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "G",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Continue with Google",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "One-tap Google sign-in creates or restores your account automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandAccentLight.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudSyncHighlightRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
            )
        }
    }
}
