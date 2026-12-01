package com.example.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.component.ChatInputBar
import com.example.ui.component.ChatMessageList
import com.example.ui.component.EmptyChatView
import com.example.ui.component.MemoryManagerDialog
import com.example.ui.component.MorphyCmykBackdrop
import com.example.ui.component.SidebarDrawerContent
import com.example.ui.viewmodel.AuthUiState
import com.example.ui.viewmodel.ChatUiState
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.launch

/**
 * Main Chat Screen for ShiPu AI.
 * Displays clean conversation UI with real streaming responses, drawer navigation,
 * and seamless full-screen settings page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainChatScreen(
    chatViewModel: ChatViewModel,
    chatUiState: ChatUiState,
    authUiState: AuthUiState,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val inputPrompt = chatUiState.savedDraftPrompt
    var showMemoryModal by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var showAdminScreen by remember { mutableStateOf(false) }

    val activeConv = chatUiState.conversations.firstOrNull { it.conversationId == chatUiState.activeConversationId }

    // Back handler for in-app navigation (admin, settings, memory modal, drawer)
    BackHandler(enabled = drawerState.isOpen || showSettingsScreen || showMemoryModal || showAdminScreen) {
        if (showAdminScreen) {
            showAdminScreen = false
        } else if (showSettingsScreen) {
            showSettingsScreen = false
        } else if (showMemoryModal) {
            showMemoryModal = false
        } else if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
    }

    var autoFollow by remember { mutableStateOf(true) }

    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalCount = layoutInfo.totalItemsCount
            if (totalCount == 0) return@derivedStateOf true

            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
            if (lastVisibleItem == null) return@derivedStateOf true

            val isLastItemVisible = lastVisibleItem.index >= totalCount - 1
            val viewportEndOffset = layoutInfo.viewportEndOffset
            val bottomOffset = lastVisibleItem.offset + lastVisibleItem.size

            isLastItemVisible && (bottomOffset <= viewportEndOffset + 150)
        }
    }

    // Reset auto-follow when user sends a new message or streaming starts
    LaunchedEffect(chatUiState.isStreaming) {
        if (chatUiState.isStreaming) {
            autoFollow = true
        }
    }

    // When user performs a manual scroll/drag gesture during streaming or viewing, check if they scrolled away from bottom
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { isScrolling ->
                if (isScrolling) {
                    if (!isNearBottom) {
                        autoFollow = false
                    }
                }
            }
    }

    // When user returns to bottom, re-enable autoFollow
    LaunchedEffect(isNearBottom) {
        if (isNearBottom) {
            autoFollow = true
        }
    }

    // Auto scroll list to bottom when streaming chunks or messages update, using lightweight scrollToItem if autoFollow is true
    LaunchedEffect(chatUiState.streamingChunk, chatUiState.messages.size) {
        if (chatUiState.isStreaming && autoFollow) {
            val totalCount = chatUiState.messages.size + 1
            if (totalCount > 0) {
                listState.scrollToItem(totalCount - 1)
            }
        }
    }

    // When active conversation changes, reset autoFollow and scroll to bottom
    LaunchedEffect(chatUiState.activeConversationId) {
        autoFollow = true
        val totalCount = chatUiState.messages.size + if (chatUiState.isStreaming) 1 else 0
        if (totalCount > 0) {
            listState.scrollToItem(totalCount - 1)
        }
    }

    // When a search result message is targeted, scroll directly to that message item
    LaunchedEffect(chatUiState.highlightedMessageId, chatUiState.messages) {
        val targetId = chatUiState.highlightedMessageId
        if (targetId != null) {
            val idx = chatUiState.messages.indexOfFirst { it.messageId == targetId }
            if (idx >= 0) {
                autoFollow = false
                listState.animateScrollToItem(idx)
            }
        }
    }

    // Preserve scroll position when keyboard appears/disappears
    @OptIn(ExperimentalLayoutApi::class)
    val isImeVisible = WindowInsets.isImeVisible
    var wasImeVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isImeVisible) {
        if (isImeVisible && !wasImeVisible) {
            // When keyboard opens, if user was already at the latest message or following stream, keep it visible above composer
            if (isNearBottom || autoFollow) {
                val totalCount = chatUiState.messages.size + if (chatUiState.isStreaming) 1 else 0
                if (totalCount > 0) {
                    listState.scrollToItem(totalCount - 1)
                }
            }
        }
        wasImeVisible = isImeVisible
    }

    if (showAdminScreen) {
        AdminDashboardScreen(
            adminViewModel = remember {
                com.example.ui.viewmodel.AdminViewModel(
                    userId = authUiState.currentUser?.userId ?: "",
                    userEmail = authUiState.currentUser?.email ?: ""
                )
            },
            onBack = { showAdminScreen = false }
        )
    } else if (showSettingsScreen) {
        SettingsScreen(
            chatViewModel = chatViewModel,
            chatUiState = chatUiState,
            authUiState = authUiState,
            onBack = { showSettingsScreen = false },
            onLogout = onLogout,
            onDeleteAccount = onDeleteAccount
        )
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = Color.Transparent,
                    drawerTonalElevation = 0.dp
                ) {
                    SidebarDrawerContent(
                        conversations = chatUiState.conversations,
                        activeConversationId = chatUiState.activeConversationId,
                        searchQuery = chatUiState.searchQuery,
                        onSearchQueryChanged = { chatViewModel.setSearchQuery(it) },
                        searchResults = chatUiState.searchResults,
                        onSelectSearchResult = { result ->
                            chatViewModel.selectSearchResult(result)
                            scope.launch { drawerState.close() }
                        },
                        onSelectConversation = { convId ->
                            chatViewModel.selectConversation(convId)
                            scope.launch { drawerState.close() }
                        },
                        onNewChat = {
                            chatViewModel.createNewChat()
                            scope.launch { drawerState.close() }
                        },
                        onRenameConversation = { id, title ->
                            chatViewModel.renameConversation(id, title)
                        },
                        onTogglePin = { id, current ->
                            chatViewModel.togglePinConversation(id, current)
                        },
                        onDeleteConversation = { id ->
                            chatViewModel.deleteConversation(id)
                        },
                        userName = authUiState.currentUser?.name,
                        userEmail = authUiState.currentUser?.email,
                        memoryCount = chatUiState.userMemories.size,
                        onOpenMemories = {
                            showMemoryModal = true
                            scope.launch { drawerState.close() }
                        },
                        onOpenSettings = {
                            showSettingsScreen = true
                            scope.launch { drawerState.close() }
                        },
                        onLogout = {
                            onLogout()
                            scope.launch { drawerState.close() }
                        },
                        onOpenAdmin = {
                            showAdminScreen = true
                            scope.launch { drawerState.close() }
                        },
                        isDarkTheme = chatUiState.isDarkTheme
                    )
                }
            }
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.statusBars,
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                val convTitle = activeConv?.title
                                if (convTitle.isNullOrBlank() || convTitle == "ShiPu AI") {
                                    // Single ShiPu AI Branding Pill with Logo + Text
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (chatUiState.isDarkTheme) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface,
                                        border = if (chatUiState.isDarkTheme) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Image(
                                                painter = painterResource(id = com.shipu.ai.R.mipmap.ic_launcher),
                                                contentDescription = "ShiPu AI Logo",
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "ShiPu AI",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Image(
                                            painter = painterResource(id = com.shipu.ai.R.mipmap.ic_launcher),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = convTitle,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            },
                            navigationIcon = {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("open_drawer_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Menu,
                                        contentDescription = "Open sidebar",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            actions = {
                                // New Chat Action
                                IconButton(
                                    onClick = { chatViewModel.createNewChat() },
                                    modifier = Modifier.testTag("top_new_chat_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "New Chat",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                // Theme Toggle Action
                                IconButton(
                                    onClick = { chatViewModel.toggleTheme() },
                                    modifier = Modifier.testTag("top_theme_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (chatUiState.isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                        contentDescription = "Toggle Theme",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            windowInsets = TopAppBarDefaults.windowInsets
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                },
                bottomBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.navigationBars.union(WindowInsets.ime)
                            )
                    ) {
                        ChatInputBar(
                            inputPrompt = inputPrompt,
                            onInputChanged = { chatViewModel.updateDraftPrompt(it) },
                            onSendText = { text, isSteer ->
                                chatViewModel.sendMessage(text = text, isSteer = isSteer)
                            },
                            isStreaming = chatUiState.isStreaming,
                            onStop = { chatViewModel.stopGeneration() },
                            queuedPrompts = chatUiState.queuedPrompts,
                            onPrioritizeSteer = { chatViewModel.prioritizeSteerPrompt(it) },
                            onRemoveQueued = { chatViewModel.removeQueuedPrompt(it) }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    if (chatUiState.isDarkTheme) {
                        MorphyCmykBackdrop()
                    }
                    Column(modifier = Modifier.fillMaxSize()) {

                        // Error Banner
                        AnimatedVisibility(visible = chatUiState.errorMessage != null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = chatUiState.errorMessage ?: "",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (chatUiState.lastFailedPrompt != null && !chatUiState.isStreaming && chatUiState.generationState.isRetryable) {
                                        TextButton(
                                            onClick = { chatViewModel.retryLastFailed() },
                                            modifier = Modifier.testTag("retry_failed_generation_button")
                                        ) {
                                            Text(
                                                text = "Retry",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    IconButton(
                                        onClick = { chatViewModel.clearError() },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Dismiss error",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Loading State
                        if (chatUiState.isLoadingMessages) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp
                                )
                            }
                        } else if (chatUiState.messages.isEmpty() && !chatUiState.isStreaming) {
                            // Empty State
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyChatView(
                                    onPromptSelected = { selectedPrompt ->
                                        chatViewModel.updateDraftPrompt(selectedPrompt)
                                    }
                                )
                            }
                        } else {
                            // Messages List container with Jump to Bottom button overlay
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                ChatMessageList(
                                    messages = chatUiState.messages,
                                    isDarkTheme = chatUiState.isDarkTheme,
                                    isStreaming = chatUiState.isStreaming,
                                    streamingChunk = chatUiState.streamingChunk,
                                    highlightedMessageId = chatUiState.highlightedMessageId,
                                    searchHighlightKeyword = chatUiState.searchHighlightKeyword,
                                    listState = listState,
                                    onRegenerate = { chatViewModel.regenerateLastResponse() },
                                    modifier = Modifier.fillMaxSize()
                                )

                                if (!autoFollow && (!isNearBottom || chatUiState.isStreaming)) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 16.dp)
                                    ) {
                                        Surface(
                                            onClick = {
                                                autoFollow = true
                                                scope.launch {
                                                    val totalCount = chatUiState.messages.size + if (chatUiState.isStreaming) 1 else 0
                                                    if (totalCount > 0) {
                                                        listState.animateScrollToItem(totalCount - 1)
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            shadowElevation = 6.dp,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                            modifier = Modifier.testTag("jump_to_bottom_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ArrowDownward,
                                                    contentDescription = "Jump to latest",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Jump to latest", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Memories Dialog
        if (showMemoryModal) {
            MemoryManagerDialog(
                memories = chatUiState.userMemories,
                onDismiss = { showMemoryModal = false },
                onAddMemory = { fact, category -> chatViewModel.addMemory(fact, category) },
                onUpdateMemory = { id, fact, category -> chatViewModel.updateMemory(id, fact, category) },
                onDeleteMemory = { id -> chatViewModel.deleteMemory(id) },
                onClearAll = { chatViewModel.clearAllMemories() }
            )
        }
    }
}
