package com.example.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatSearchResult
import com.example.data.model.Conversation
import com.example.data.model.SearchMatchType
import com.example.ui.theme.BrandAccentDark
import com.example.ui.theme.BrandAccentLight
import com.example.ui.theme.CmykCyanInk
import com.example.ui.theme.CmykMagentaInk
import com.example.ui.theme.CmykYellowInk
import com.shipu.ai.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SidebarDrawerContent(
    conversations: List<Conversation>,
    activeConversationId: String?,
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    searchResults: List<ChatSearchResult> = emptyList(),
    onSelectSearchResult: (ChatSearchResult) -> Unit = {},
    onSelectConversation: (String) -> Unit,
    onNewChat: () -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDeleteConversation: (String) -> Unit,
    userName: String?,
    userEmail: String?,
    memoryCount: Int,
    onOpenMemories: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogout: () -> Unit,
    onOpenAdmin: (() -> Unit)? = null,
    isDarkTheme: Boolean = true
) {
    var conversationToRename by remember { mutableStateOf<Conversation?>(null) }
    var renameInput by remember { mutableStateOf("") }

    val filtered = conversations
    val pinnedList = filtered.filter { it.isPinned }
    val regularList = filtered.filter { !it.isPinned }

    // Morphy organic ambient motion for the glass sidebar
    val infiniteTransition = rememberInfiniteTransition(label = "sidebar_morph")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sidebar_phase"
    )
    val logoCornerA by infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sidebar_logo_corner_a"
    )
    val logoCornerB by infiniteTransition.animateFloat(
        initialValue = 16f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sidebar_logo_corner_b"
    )

    val drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
    val baseSurfaceColor = MaterialTheme.colorScheme.surface

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(308.dp)
            .clip(drawerShape)
            .background(
                if (isDarkTheme) baseSurfaceColor.copy(alpha = 0.96f)
                else baseSurfaceColor.copy(alpha = 0.97f)
            )
    ) {
        // Subtle morphing CMYK ink glow in Dark Mode / whisper soft tonal depth in Light Mode
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (isDarkTheme) {
                val cyanCenter = Offset(
                    x = w * (0.25f + 0.12f * cos(phase)),
                    y = h * (0.14f + 0.05f * sin(phase))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CmykCyanInk.copy(alpha = 0.22f),
                            CmykCyanInk.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = cyanCenter,
                        radius = w * 0.95f
                    ),
                    radius = w * 0.95f,
                    center = cyanCenter
                )

                val magentaCenter = Offset(
                    x = w * (0.85f + 0.08f * sin(phase * 0.8f)),
                    y = h * (0.52f + 0.06f * cos(phase * 0.8f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CmykMagentaInk.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = magentaCenter,
                        radius = w * 0.85f
                    ),
                    radius = w * 0.85f,
                    center = magentaCenter
                )

                val yellowCenter = Offset(
                    x = w * (0.20f + 0.08f * sin(phase + 1.2f)),
                    y = h * (0.88f + 0.04f * cos(phase))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CmykYellowInk.copy(alpha = 0.11f),
                            Color.Transparent
                        ),
                        center = yellowCenter,
                        radius = w * 0.75f
                    ),
                    radius = w * 0.75f,
                    center = yellowCenter
                )
            } else {
                // Keep Light Mode clean & true to its light palette with whisper-soft glass sheen
                val softTopGlow = Offset(x = w * 0.3f, y = h * 0.12f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BrandAccentDark.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = softTopGlow,
                        radius = w * 0.85f
                    ),
                    radius = w * 0.85f,
                    center = softTopGlow
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Header & Morphy New Chat Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val logoMorphShape = RoundedCornerShape(
                        topStart = logoCornerA.dp,
                        topEnd = logoCornerB.dp,
                        bottomEnd = logoCornerA.dp,
                        bottomStart = logoCornerB.dp
                    )
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(logoMorphShape)
                            .background(
                                if (isDarkTheme) {
                                    Brush.linearGradient(
                                        colors = listOf(
                                            CmykCyanInk.copy(alpha = 0.24f),
                                            CmykMagentaInk.copy(alpha = 0.14f)
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        )
                                    )
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher),
                            contentDescription = "ShiPu AI Logo",
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "ShiPu AI",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Morphy Glass "+ New" Button
                val newChatInteraction = remember { MutableInteractionSource() }
                val newPressed by newChatInteraction.collectIsPressedAsState()
                val newScale by animateFloatAsState(
                    targetValue = if (newPressed) 0.95f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "new_chat_scale"
                )
                val newButtonShape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 11.dp,
                    bottomEnd = 18.dp,
                    bottomStart = 11.dp
                )
                Box(
                    modifier = Modifier
                        .scale(newScale)
                        .clip(newButtonShape)
                        .background(
                            brush = if (isDarkTheme) {
                                Brush.linearGradient(colors = listOf(CmykCyanInk, BrandAccentDark))
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                    )
                                )
                            }
                        )
                        .clickable(
                            interactionSource = newChatInteraction,
                            indication = ripple(color = Color.White),
                            role = Role.Button,
                            onClick = onNewChat
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("new_chat_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "New Chat",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "New",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Borderless Frosted-Glass Search Input
            val searchFill = if (isDarkTheme) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)
            val searchSheen = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.7f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(searchFill)
                    .drawBehind {
                        val r = 18.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(searchSheen, Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.45f
                            ),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 0.7.dp.toPx())
                        )
                    }
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChanged,
                    placeholder = {
                        Text(
                            text = "Search chats & memories...",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_conversations_input"),
                    shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = if (isDarkTheme) BrandAccentLight else MaterialTheme.colorScheme.primary
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Conversation Lists or Conversational Search Results
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (searchQuery.isNotBlank() && searchResults.isNotEmpty()) {
                    item {
                        Text(
                            text = "SEARCH RESULTS (${searchResults.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isDarkTheme) BrandAccentLight else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                        )
                    }
                    items(searchResults, key = { "sr_${it.matchType}_${it.conversationId}_${it.matchedMessageId ?: it.snippetText.hashCode()}" }) { result ->
                        SearchResultDrawerItem(
                            result = result,
                            query = searchQuery,
                            isDarkTheme = isDarkTheme,
                            onSelect = { onSelectSearchResult(result) }
                        )
                    }
                } else {
                    if (pinnedList.isNotEmpty()) {
                        item {
                            Text(
                                text = "PINNED",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                            )
                        }
                        items(pinnedList, key = { "pinned_${it.conversationId}" }) { conv ->
                            ConversationDrawerItem(
                                conversation = conv,
                                isActive = conv.conversationId == activeConversationId,
                                isDarkTheme = isDarkTheme,
                                onSelect = { onSelectConversation(conv.conversationId) },
                                onRenameClick = {
                                    conversationToRename = conv
                                    renameInput = conv.title
                                },
                                onPinToggle = { onTogglePin(conv.conversationId, conv.isPinned) },
                                onDeleteClick = { onDeleteConversation(conv.conversationId) }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                    }

                    item {
                        Text(
                            text = "RECENT CHATS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                        )
                    }

                    if (regularList.isEmpty() && pinnedList.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (isDarkTheme) Color.White.copy(alpha = 0.035f)
                                        else Color.Black.copy(alpha = 0.03f)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matching results found" else "No conversations yet",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(regularList, key = { conv -> conv.conversationId }) { conv ->
                            ConversationDrawerItem(
                                conversation = conv,
                                isActive = conv.conversationId == activeConversationId,
                                isDarkTheme = isDarkTheme,
                                onSelect = { onSelectConversation(conv.conversationId) },
                                onRenameClick = {
                                    conversationToRename = conv
                                    renameInput = conv.title
                                },
                                onPinToggle = { onTogglePin(conv.conversationId, conv.isPinned) },
                                onDeleteClick = { onDeleteConversation(conv.conversationId) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Glass Profile & Action Dock (Borderless & Morphy)
            val dockFill = if (isDarkTheme) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)
            val dockSheen = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.75f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(dockFill)
                    .drawBehind {
                        val r = 24.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(dockSheen, Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.45f
                            ),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 0.7.dp.toPx())
                        )
                    }
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val avatarShape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 10.dp,
                        bottomEnd = 14.dp,
                        bottomStart = 10.dp
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(avatarShape)
                            .background(
                                brush = if (isDarkTheme) {
                                    Brush.linearGradient(
                                        colors = listOf(
                                            CmykCyanInk.copy(alpha = 0.35f),
                                            CmykMagentaInk.copy(alpha = 0.28f)
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                        )
                                    )
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (userName?.take(1) ?: "U").uppercase(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userName ?: "User",
                            style = MaterialTheme.typography.titleSmall,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = userEmail ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Morphy Glass Memories Pill (Star SVG icon removed)
                    val memInteraction = remember { MutableInteractionSource() }
                    val memPressed by memInteraction.collectIsPressedAsState()
                    val memScale by animateFloatAsState(
                        targetValue = if (memPressed) 0.97f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "memories_scale"
                    )
                    val memShape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 10.dp,
                        bottomEnd = 16.dp,
                        bottomStart = 10.dp
                    )
                    val pillGlass = if (isDarkTheme) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .scale(memScale)
                            .clip(memShape)
                            .background(pillGlass)
                            .clickable(
                                interactionSource = memInteraction,
                                indication = ripple(),
                                role = Role.Button,
                                onClick = onOpenMemories
                            )
                            .padding(horizontal = 14.dp)
                            .testTag("open_memories_button"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Memories ($memoryCount)",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Morphy Glass Settings Button
                    val settingsShape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 10.dp,
                        bottomEnd = 14.dp,
                        bottomStart = 10.dp
                    )
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(settingsShape)
                            .background(pillGlass)
                            .testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Morphy Glass Logout Button
                    IconButton(
                        onClick = onLogout,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(settingsShape)
                            .background(pillGlass)
                            .testTag("logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = "Logout",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (userEmail?.trim()?.lowercase() == "chitronbhattacharjee@gmail.com" && onOpenAdmin != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isDarkTheme) CmykMagentaInk.copy(alpha = 0.28f)
                                else MaterialTheme.colorScheme.errorContainer
                            )
                            .clickable(role = Role.Button, onClick = onOpenAdmin)
                            .padding(vertical = 10.dp, horizontal = 14.dp)
                            .testTag("admin_console_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = null,
                                tint = if (isDarkTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Super Admin Console",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDarkTheme) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Dialog
    if (conversationToRename != null) {
        AlertDialog(
            onDismissRequest = { conversationToRename = null },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Rename Chat", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Title", fontSize = 13.sp) },
                    modifier = Modifier.testTag("rename_chat_input"),
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = conversationToRename
                        if (target != null && renameInput.isNotBlank()) {
                            onRenameConversation(target.conversationId, renameInput)
                        }
                        conversationToRename = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_rename_button")
                ) {
                    Text("Save", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { conversationToRename = null }) {
                    Text("Cancel", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun ConversationDrawerItem(
    conversation: Conversation,
    isActive: Boolean,
    isDarkTheme: Boolean,
    onSelect: () -> Unit,
    onRenameClick: () -> Unit,
    onPinToggle: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    // Morphy corner radii animate smoothly when an item becomes active
    val cornerA by animateDpAsState(
        targetValue = if (isActive) 20.dp else 14.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "conv_corner_a"
    )
    val cornerB by animateDpAsState(
        targetValue = if (isActive) 10.dp else 14.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "conv_corner_b"
    )

    val itemShape = RoundedCornerShape(
        topStart = cornerA,
        topEnd = cornerB,
        bottomEnd = cornerA,
        bottomStart = cornerB
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            isActive && isDarkTheme -> CmykCyanInk.copy(alpha = 0.24f)
            isActive && !isDarkTheme -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            !isActive && isDarkTheme -> Color.White.copy(alpha = 0.045f)
            else -> Color.Black.copy(alpha = 0.032f)
        },
        animationSpec = tween(220),
        label = "conv_bg"
    )

    val sheenColor = if (isDarkTheme) {
        if (isActive) BrandAccentLight.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f)
    } else {
        if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.65f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
            .background(bgColor)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(sheenColor, Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.5f
                    ),
                    cornerRadius = CornerRadius(cornerA.toPx(), cornerA.toPx()),
                    style = Stroke(width = 0.6.dp.toPx())
                )
            }
            .clickable(
                indication = ripple(),
                interactionSource = remember { MutableInteractionSource() },
                onClick = onSelect
            )
            .testTag("conversation_item_${conversation.conversationId}")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isDarkTheme) BrandAccentLight else MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Text(
                text = conversation.title,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuExpanded = false
                            onRenameClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (conversation.isPinned) "Unpin" else "Pin", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuExpanded = false
                            onPinToggle()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuExpanded = false
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultDrawerItem(
    result: ChatSearchResult,
    query: String,
    isDarkTheme: Boolean,
    onSelect: () -> Unit
) {
    val itemShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 12.dp,
        bottomEnd = 18.dp,
        bottomStart = 12.dp
    )
    val bgColor = if (isDarkTheme) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.035f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
            .background(bgColor)
            .clickable(onClick = onSelect)
            .padding(12.dp)
            .testTag("search_result_item_${result.conversationId}")
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val badgeText = when (result.matchType) {
                    SearchMatchType.TITLE -> "Chat"
                    SearchMatchType.MESSAGE_USER -> "You"
                    SearchMatchType.MESSAGE_ASSISTANT -> "ShiPu AI"
                    SearchMatchType.MEMORY -> "Memory"
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isDarkTheme) CmykCyanInk.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDarkTheme) BrandAccentLight else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = result.conversationTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            val annotatedSnippet = buildAnnotatedString {
                val text = result.snippetText
                val idx = text.indexOf(query, ignoreCase = true)
                if (idx != -1 && query.isNotBlank()) {
                    append(text.substring(0, idx))
                    pushStyle(
                        SpanStyle(
                            background = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            fontWeight = FontWeight.Bold,
                            color = if (isDarkTheme) BrandAccentLight else MaterialTheme.colorScheme.primary
                        )
                    )
                    append(text.substring(idx, idx + query.length))
                    pop()
                    append(text.substring(idx + query.length))
                } else {
                    append(text)
                }
            }

            Text(
                text = annotatedSnippet,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp
            )
        }
    }
}
