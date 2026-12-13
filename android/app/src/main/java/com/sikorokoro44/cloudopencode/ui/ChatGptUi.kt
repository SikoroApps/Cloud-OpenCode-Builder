package com.sikorokoro44.cloudopencode.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sikorokoro44.cloudopencode.data.network.ConversationSummaryDto
import com.sikorokoro44.cloudopencode.data.network.WebSearchResponse
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val ChatDarkBackground = Color(0xFF0F0F0F)
val ChatDarkSurface = Color(0xFF171717)
val ChatDarkElevated = Color(0xFF212121)
val ChatUserBubble = Color(0xFF2F2F2F)
val ChatAccent = Color(0xFF3B82F6)
val ChatMuted = Color(0xFF9B9B9B)
val ChatLightBackground = Color(0xFFFFFFFF)
val ChatLightSurface = Color(0xFFF7F7F8)
val ChatLightElevated = Color(0xFFEDEDEF)
val ChatLightUserBubble = Color(0xFFE8F0FE)

private val TabChat = 0
private val TabAppBuilder = 1
private val TabCode = 2
private val TabGithub = 3
private val TabBuilds = 4
private val TabApk = 5
private val TabProjects = 6
private val TabTasks = 7
private val TabImages = 8
private val TabSettings = 9
private val TabHelp = 10
private val TabSearch = 11

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatGptMain(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showModelDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ConversationSummaryDto?>(null) }
    var deleteTarget by remember { mutableStateOf<ConversationSummaryDto?>(null) }

    fun navigate(tab: Int) {
        viewModel.setTab(tab)
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatSidebar(
                state = state,
                viewModel = viewModel,
                onNavigate = ::navigate,
                onRename = { renameTarget = it },
                onDelete = { deleteTarget = it },
                onClose = { scope.launch { drawerState.close() } },
            )
        },
        scrimColor = Color.Black.copy(alpha = 0.62f),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                ChatTopBar(
                    state = state,
                    viewModel = viewModel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onModelClick = { showModelDialog = true },
                    onRename = { renameTarget = it },
                    onDelete = { deleteTarget = it },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (state.selectedTab) {
                    TabChat -> ChatScreen(viewModel, state, onModelClick = { showModelDialog = true }, onRename = { renameTarget = it }, onDelete = { deleteTarget = it })
                    TabAppBuilder -> HomeScreen(viewModel, state)
                    TabCode -> FilesScreen(viewModel, state)
                    TabGithub -> GithubScreen(viewModel, state)
                    TabBuilds -> BuildsScreen(viewModel, state)
                    TabApk -> ApkDownloadsScreen(viewModel, state)
                    TabProjects -> ProjectsScreen(viewModel, state)
                    TabTasks -> TasksScreen(viewModel, state)
                    TabImages -> ImagesScreen(viewModel, state)
                    TabSettings -> SettingsChatGptScreen(viewModel, state, onModelClick = { showModelDialog = true })
                    TabHelp -> HelpScreen(viewModel, state)
                    TabSearch -> SearchScreen(viewModel, state, onOpenConversation = { navigate(TabChat) })
                    else -> ChatScreen(viewModel, state, onModelClick = { showModelDialog = true }, onRename = {}, onDelete = {})
                }
            }
        }
    }

    if (showModelDialog) {
        ModelSelectionDialog(state = state, viewModel = viewModel, onDismiss = { showModelDialog = false })
    }
    renameTarget?.let { target ->
        RenameConversationDialog(
            conversation = target,
            onDismiss = { renameTarget = null },
            onSave = { title -> viewModel.renameConversation(target.id, title); renameTarget = null },
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete conversation?") },
            text = { Text("“${target.title}” and its messages will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteConversation(target.id); deleteTarget = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ChatSidebar(
    state: CloudUiState,
    viewModel: CloudOpenCodeViewModel,
    onNavigate: (Int) -> Unit,
    onRename: (ConversationSummaryDto) -> Unit,
    onDelete: (ConversationSummaryDto) -> Unit,
    onClose: () -> Unit,
) {
    ModalDrawerSheet(modifier = Modifier.width(312.dp), drawerContainerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cloud OpenCode", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close menu") }
            }
            Text("ChatGPT-style AI + cloud app builder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { viewModel.newChat(); onNavigate(TabChat) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("New Chat")
            }
            OutlinedButton(onClick = { onNavigate(TabSearch) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Search conversations")
            }
            Spacer(Modifier.height(14.dp))
            Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (state.conversations.isEmpty()) {
                    item { Text("No conversations yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                }
                items(state.conversations.take(30), key = { it.id }) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        selected = conversation.id == state.chatSessionKey,
                        onClick = { viewModel.selectConversation(conversation.id); onNavigate(TabChat) },
                        onRename = { onRename(conversation) },
                        onExport = { viewModel.exportConversation(conversation.id) },
                        onDelete = { onDelete(conversation) },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SidebarItem(Icons.Default.Build, "App Builder", state.selectedTab == TabAppBuilder) { onNavigate(TabAppBuilder) }
            SidebarItem(Icons.Default.Code, "Code Workspace", state.selectedTab == TabCode) { onNavigate(TabCode) }
            SidebarItem(Icons.Default.Cloud, "GitHub", state.selectedTab == TabGithub) { onNavigate(TabGithub) }
            SidebarItem(Icons.Default.History, "Build History", state.selectedTab == TabBuilds) { onNavigate(TabBuilds) }
            SidebarItem(Icons.Default.Download, "APK Downloads", state.selectedTab == TabApk) { onNavigate(TabApk) }
            SidebarItem(Icons.Default.Folder, "Projects", state.selectedTab == TabProjects) { onNavigate(TabProjects) }
            SidebarItem(Icons.Default.List, "Cloud Tasks", state.selectedTab == TabTasks) { onNavigate(TabTasks) }
            SidebarItem(Icons.Default.Image, "Images", state.selectedTab == TabImages) { onNavigate(TabImages) }
            SidebarItem(Icons.Default.Settings, "Settings", state.selectedTab == TabSettings) { onNavigate(TabSettings) }
            SidebarItem(Icons.Default.Help, "Help & Support", state.selectedTab == TabHelp) { onNavigate(TabHelp) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(state.email ?: "Signed in", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { viewModel.logout() }) { Text("Log out") }
            }
        }
    }
}

@Composable
private fun SidebarItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        modifier = Modifier.padding(vertical = 1.dp),
    )
}

@Composable
private fun ConversationRow(
    conversation: ConversationSummaryDto,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (conversation.pinned) {
                    Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(13.dp), tint = ChatAccent)
                    Spacer(Modifier.width(4.dp))
                }
                Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Text("${conversation.messageCount} messages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "Conversation menu", modifier = Modifier.size(17.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Export") }, onClick = { menu = false; onExport() })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    state: CloudUiState,
    viewModel: CloudOpenCodeViewModel,
    onOpenDrawer: () -> Unit,
    onModelClick: () -> Unit,
    onRename: (ConversationSummaryDto) -> Unit,
    onDelete: (ConversationSummaryDto) -> Unit,
) {
    var overflow by remember { mutableStateOf(false) }
    val currentSummary = state.conversations.firstOrNull { it.id == state.chatSessionKey }
    val title = if (state.selectedTab == TabChat) {
        state.currentConversation?.title ?: currentSummary?.title ?: "New chat"
    } else tabTitle(state.selectedTab)
    TopAppBar(
        title = {
            Column {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (state.selectedTab == TabChat) {
                    Text(
                        if (state.streaming) "Generating…" else "Free models only · ${modelLabel(state.selectedModel)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Open menu") }
        },
        actions = {
            if (state.selectedTab == TabChat) {
                TextButton(onClick = onModelClick) {
                    Text(modelLabel(state.selectedModel), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
                }
                IconButton(onClick = { viewModel.newChat() }) { Icon(Icons.Default.Add, contentDescription = "New chat") }
                Box {
                    IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More actions") }
                    DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename conversation") },
                            enabled = currentSummary != null,
                            onClick = { overflow = false; currentSummary?.let(onRename) },
                        )
                        DropdownMenuItem(text = { Text("Export conversation") }, onClick = { overflow = false; viewModel.exportConversation() })
                        DropdownMenuItem(
                            text = { Text("Delete conversation") },
                            enabled = currentSummary != null,
                            onClick = { overflow = false; currentSummary?.let(onDelete) },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

private fun tabTitle(tab: Int): String = when (tab) {
    TabAppBuilder -> "App Builder"
    TabCode -> "Code Workspace"
    TabGithub -> "GitHub"
    TabBuilds -> "Build History"
    TabApk -> "APK Downloads"
    TabProjects -> "Projects"
    TabTasks -> "Cloud Tasks"
    TabImages -> "Images"
    TabSettings -> "Settings"
    TabHelp -> "Help & Support"
    TabSearch -> "Search"
    else -> "Cloud OpenCode"
}

private fun modelLabel(model: String?): String {
    if (model.isNullOrBlank()) return "Auto free"
    return model.substringAfterLast('/').replace(":free", "").take(24)
}

@Composable
private fun ChatScreen(
    viewModel: CloudOpenCodeViewModel,
    state: CloudUiState,
    onModelClick: () -> Unit,
    onRename: (ConversationSummaryDto) -> Unit,
    onDelete: (ConversationSummaryDto) -> Unit,
) {
    val listState = rememberLazyListState()
    var editing by remember { mutableStateOf<ChatMessageUi?>(null) }
    val itemCount = state.chatMessages.size + if (state.streaming) 1 else 0
    LaunchedEffect(state.chatMessages.size, state.streamingContent.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        MessageBanner(state, viewModel)
        if (state.chatMessages.isEmpty() && !state.streaming) {
            EmptyChatState(viewModel, state)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.chatMessages, key = { message -> if (message.id > 0) message.id else message.hashCode() }) { message ->
                    MessageBubble(
                        message = message,
                        state = state,
                        viewModel = viewModel,
                        isLastAssistant = message.id == state.chatMessages.lastOrNull { it.role == "assistant" }?.id,
                        onEdit = { editing = message },
                    )
                }
                if (state.streaming) {
                    item { StreamingBubble(state.streamingContent) }
                }
                if (state.appTask != null || state.appBuild != null || state.appApk != null || state.appBuildError != null) {
                    item { AppBuildStatusCard(state, viewModel) }
                }
            }
        }
        state.lastSearch?.let { search -> SearchSourcesCard(search) }
        Composer(viewModel, state, onModelClick)
    }
    editing?.let { message ->
        EditMessageDialog(
            message = message,
            onDismiss = { editing = null },
            onSave = { content -> viewModel.editMessage(message.id, content); editing = null },
        )
    }
}

@Composable
private fun EmptyChatState(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(58.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = ChatAccent, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("How can I help today?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Ask anything, attach a file or image, search the web, or describe an app and let the cloud builder create it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(22.dp))
        val suggestions = listOf(
            "Build a simple calculator",
            "Create a dark-themed todo app",
            "Explain this Kotlin error and fix it",
            "Design a landing page for my app",
        )
        suggestions.forEach { prompt ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                    viewModel.updateChatInput(prompt)
                    viewModel.sendChat()
                },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp), tint = ChatAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(prompt, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Only free models are used. Automatic fallback prevents paid charges.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.githubStatus?.connected != true) {
            Spacer(Modifier.height(10.dp))
            AssistChip(onClick = { viewModel.openGithubOAuth() }, label = { Text("Connect GitHub to enable app builds") })
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessageUi,
    state: CloudUiState,
    viewModel: CloudOpenCodeViewModel,
    isLastAssistant: Boolean,
    onEdit: () -> Unit,
) {
    if (message.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.widthIn(max = 330.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    SelectionContainer { Text(message.content, style = MaterialTheme.typography.bodyLarge) }
                    if (message.attachments.isNotEmpty()) {
                        Text(
                            message.attachments.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 5.dp),
                        )
                    }
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit message", modifier = Modifier.size(16.dp))
                        }
                        CopyButton(message.content, Modifier.size(30.dp))
                    }
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(30.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Cloud, contentDescription = null, tint = ChatAccent, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                SelectionContainer { MarkdownText(message.content) }
                if (message.attachments.isNotEmpty()) {
                    Text(
                        "Attachments: ${message.attachments.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    message.model?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                    }
                    CopyButton(message.content)
                    SpeakButton(message.content)
                    if (isLastAssistant && !state.streaming) {
                        IconButton(onClick = { viewModel.regenerateLast() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Regenerate response", modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(content: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(30.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = ChatAccent, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (content.isBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Thinking with free models…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                MarkdownText(content)
                Text("▍", color = ChatAccent, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun SearchSourcesCard(search: WebSearchResponse) {
    if (search.results.isEmpty()) return
    val uriHandler = LocalUriHandler.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("Sources · ${search.provider}", style = MaterialTheme.typography.labelLarge, color = ChatAccent)
            Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                search.results.forEachIndexed { index, result ->
                    Text(
                        "[${index + 1}] ${result.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri(result.url) } }.padding(vertical = 3.dp),
                    )
                    Text(
                        result.url.substringAfter("://").take(80),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CopyButton(text: String, modifier: Modifier = Modifier.size(32.dp)) {
    val clipboard = LocalClipboardManager.current
    IconButton(onClick = { clipboard.setText(AnnotatedString(text)) }, modifier = modifier) {
        Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun SpeakButton(text: String) {
    val context = LocalContext.current
    val tts = remember { TextToSpeech(context) { _ -> } }
    LaunchedEffect(tts) { runCatching { tts.language = Locale.getDefault() } }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }
    IconButton(onClick = { runCatching { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cloud-opencode") } }, modifier = Modifier.size(32.dp)) {
        Icon(Icons.Default.VolumeUp, contentDescription = "Read aloud", modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun Composer(viewModel: CloudOpenCodeViewModel, state: CloudUiState, onModelClick: () -> Unit) {
    var plusMenu by remember { mutableStateOf(false) }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::attachFile)
    }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::attachFile)
    }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (state.attachments.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.attachments.forEachIndexed { index, attachment ->
                    InputChip(
                        selected = false,
                        onClick = { },
                        label = { Text(attachment.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            IconButton(onClick = { viewModel.removeAttachment(index) }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove attachment", modifier = Modifier.size(13.dp))
                            }
                        },
                    )
                }
            }
        }
        if (state.buildMode) {
            AssistChip(
                onClick = { viewModel.setBuildMode(false) },
                label = { Text("Build mode: on") },
                leadingIcon = { Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
            Spacer(Modifier.height(6.dp))
        }
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        ) {
            Column {
                BasicTextField(
                    value = state.chatInput,
                    onValueChange = viewModel::updateChatInput,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 24.dp, max = 150.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(ChatAccent),
                    maxLines = 7,
                    decorationBox = { inner ->
                        Box {
                            if (state.chatInput.isEmpty()) {
                                Text("Message Cloud OpenCode…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        IconButton(onClick = { plusMenu = true }) {
                            Icon(Icons.Default.AttachFile, contentDescription = "Attach file or image")
                        }
                        DropdownMenu(expanded = plusMenu, onDismissRequest = { plusMenu = false }) {
                            DropdownMenuItem(text = { Text("Photo or image") }, onClick = { plusMenu = false; imageLauncher.launch("image/*") })
                            DropdownMenuItem(text = { Text("Text or code file") }, onClick = { plusMenu = false; fileLauncher.launch(arrayOf("*/*")) })
                        }
                    }
                    IconButton(onClick = { viewModel.updateWebSearch(!state.webSearch) }) {
                        Icon(Icons.Default.Search, contentDescription = "Web search", tint = if (state.webSearch) ChatAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.setBuildMode(!state.buildMode) }) {
                        Icon(Icons.Default.Build, contentDescription = "Build mode", tint = if (state.buildMode) ChatAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.weight(1f))
                    VoiceInputButton(onResult = { spoken -> viewModel.updateChatInput((state.chatInput + " " + spoken).trim()) })
                    if (state.streaming) {
                        IconButton(onClick = { viewModel.stopStreaming() }) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop generating", tint = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        IconButton(onClick = { viewModel.sendChat() }, enabled = state.chatInput.isNotBlank()) {
                            Icon(Icons.Default.Send, contentDescription = "Send", tint = if (state.chatInput.isNotBlank()) ChatAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Free models · ${if (state.webSearch) "web search on" else "web search off"} · ${if (state.buildMode) "build mode" else "chat"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onModelClick) { Text(modelLabel(state.selectedModel), style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun VoiceInputButton(onResult: (String) -> Unit) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "Speech recognition is not available on this device", Toast.LENGTH_SHORT).show()
            return
        }
        val engine = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) { listening = false }
            override fun onResults(results: Bundle?) {
                listening = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) onResult(text)
            }
            override fun onPartialResults(partialResults: Bundle?) { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        engine.startListening(intent)
        listening = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else Toast.makeText(context, "Microphone permission is required for voice input", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(Unit) {
        onDispose {
            recognizer?.destroy()
            recognizer = null
        }
    }
    IconButton(onClick = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }) {
        Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ModelSelectionDialog(state: CloudUiState, viewModel: CloudOpenCodeViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a free model") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Automatic fallback tries free models in order. Paid models are never used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ModelOption("Automatic (free fallback)", state.selectedModel == null) {
                    viewModel.setSelectedModel(null)
                    onDismiss()
                }
                state.models.forEach { model ->
                    ModelOption(model, state.selectedModel == model) {
                        viewModel.setSelectedModel(model)
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ModelOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (label.contains(":free")) {
            Text("FREE", style = MaterialTheme.typography.labelSmall, color = ChatAccent)
        }
    }
}

@Composable
private fun RenameConversationDialog(conversation: ConversationSummaryDto, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var title by remember(conversation.id) { mutableStateOf(conversation.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename conversation") },
        text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text("Title") }) },
        confirmButton = { TextButton(onClick = { onSave(title) }, enabled = title.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditMessageDialog(message: ChatMessageUi, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var content by remember(message.id, message.content) { mutableStateOf(message.content) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit and resend") },
        text = { OutlinedTextField(value = content, onValueChange = { content = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSave(content) }, enabled = content.isNotBlank()) { Text("Resend") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsChatGptScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState, onModelClick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        MessageBanner(state, viewModel)
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dark", "light", "system").forEach { mode ->
                FilterChip(
                    selected = state.themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    label = { Text(mode.replaceFirstChar { it.uppercase() }) },
                    leadingIcon = {
                        Icon(
                            if (mode == "light") Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                )
            }
        }
        Text("AI model", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(modelLabel(state.selectedModel), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onModelClick) { Text("Change") }
        }
        Text(
            "Only free models are available. Automatic fallback never switches to a paid model.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Custom instructions", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.customInstructions,
            onValueChange = viewModel::updateCustomInstructions,
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Tell the assistant how to respond") },
            placeholder = { Text("Example: Be concise. Prefer Kotlin and Jetpack Compose. Explain build errors step by step.") },
        )
        Button(onClick = { viewModel.saveCustomInstructions() }, modifier = Modifier.fillMaxWidth()) { Text("Save instructions") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Web search", style = MaterialTheme.typography.titleSmall)
                Text("Add citations from live search results", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = state.webSearch, onCheckedChange = viewModel::updateWebSearch)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Build mode", style = MaterialTheme.typography.titleSmall)
                Text("Treat the next message as an app build request", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = state.buildMode, onCheckedChange = viewModel::setBuildMode)
        }
        HorizontalDivider()
        Text("Account", style = MaterialTheme.typography.titleMedium)
        Text(state.email ?: "Signed in", style = MaterialTheme.typography.bodyMedium)
        Text("Backend: ${state.backendBaseUrl.ifBlank { "not configured" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.readiness?.let { readiness ->
            Text("Readiness", style = MaterialTheme.typography.titleSmall)
            Text("AI: ${readiness.readyForLiveAiEditing} · OAuth: ${readiness.readyForLiveOAuth} · builds: ${readiness.readyForLiveBuilds}", style = MaterialTheme.typography.bodySmall)
            if (readiness.blockers.isNotEmpty()) {
                Text("Blockers: ${readiness.blockers.joinToString(", ")}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.refreshAll() }) { Text("Refresh status") }
            OutlinedButton(onClick = { viewModel.logout() }) { Text("Log out") }
        }
        Text("Advanced diagnostics", style = MaterialTheme.typography.titleMedium)
        Text(
            "The original diagnostics screen is still available below for provider, task and model details.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.fillMaxWidth().height(520.dp)) { SettingsScreen(viewModel, state) }
    }
}

@Composable
private fun SearchScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState, onOpenConversation: () -> Unit) {
    LaunchedEffect(state.conversationSearch) {
        delay(250)
        viewModel.loadConversations(state.conversationSearch)
    }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Text("Search conversations", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = state.conversationSearch,
            onValueChange = viewModel::updateConversationSearch,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text("Search titles and messages") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.conversationSearch.isNotBlank()) {
                    IconButton(onClick = { viewModel.updateConversationSearch(""); viewModel.loadConversations("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
        )
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            if (state.conversations.isEmpty()) {
                item { EmptyText("No conversations match your search.") }
            }
            items(state.conversations, key = { it.id }) { conversation ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                        viewModel.selectConversation(conversation.id)
                        onOpenConversation()
                    },
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(conversation.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${conversation.messageCount} messages · ${Date(conversation.lastMessageAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectsScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Projects", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { viewModel.refreshProjects() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh projects") }
        }
        Text(
            "Projects are GitHub repositories created by the app builder or selected manually.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            if (state.projects.isEmpty()) {
                item { EmptyText("No projects yet. Build an app from chat or select a repository on the GitHub screen.") }
            }
            items(state.projects, key = { it.id }) { project ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(project.repoFullName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${if (project.kind == "web") "Website / web app" else "Android app"} · branch ${project.defaultBranch}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Button(onClick = { viewModel.selectRepository(project.repoFullName) }) { Text("Select") }
                            OutlinedButton(onClick = { runCatching { uriHandler.openUri(project.htmlUrl) } }) { Text("Open") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkDownloadsScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    val successful = state.builds.filter { it.status == "completed" && it.conclusion == "success" }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("APK Downloads", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { viewModel.refreshBuilds() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh builds") }
        }
        Text(
            "Android builds produce APKs. Web projects produce a ZIP of the HTML, CSS, JavaScript and tests. Download links are short-lived HTTPS links.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.appWebReady || state.appProjectKind == "web") {
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Web project files", style = MaterialTheme.typography.titleSmall)
                    Text("Download the ZIP and open index.html, or run python3 -m http.server.", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { viewModel.downloadProjectArchive() },
                        enabled = !state.projectArchiveLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text(if (state.projectArchiveLoading) "Preparing ZIP…" else "Download project ZIP") }
                }
            }
        }
        state.appApk?.let { apk ->
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Latest APK: ${apk.filename}", style = MaterialTheme.typography.titleSmall)
                    Text("${ApkDelivery.formatFileSize(apk.sizeInBytes)} · artifact ${apk.artifactId}", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256: ${apk.sha256}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { viewModel.openAppApk() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Download APK") }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (successful.isEmpty()) {
                item {
                    EmptyText(
                        if (state.appProjectKind == "web") "Web projects are downloaded as ZIP files; they do not produce an APK."
                        else "No successful APK builds yet. Start one from chat or the App Builder.",
                    )
                }
            }
            items(successful, key = { it.id }) { build ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Build ${build.id.take(12)}", style = MaterialTheme.typography.titleSmall)
                        Text("${build.progress}% · ${Date(build.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        build.runUrl?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = ChatAccent) }
                        Button(onClick = { viewModel.downloadApkForBuild(build.id) }, modifier = Modifier.padding(top = 6.dp)) { Text("Get APK") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Help & Support", style = MaterialTheme.typography.headlineSmall)
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("What this app does", style = MaterialTheme.typography.titleSmall)
                Text("Chat with free AI models, generate Android projects, commit them to GitHub, run cloud builds in GitHub Actions, and download the APK.")
                Text("Free-model policy", style = MaterialTheme.typography.titleSmall)
                Text("The app only uses free models. Automatic fallback is limited to the free chain, so it cannot silently switch to a paid model.")
                Text("GitHub connection", style = MaterialTheme.typography.titleSmall)
                Text("Open the GitHub screen and tap Connect GitHub. The backend stores an encrypted OAuth token. Disconnecting revokes it.")
                Text("Builds", style = MaterialTheme.typography.titleSmall)
                Text("Builds run in GitHub Actions, so your phone can be switched off. Progress is stored in the backend and shown in Build History.")
                Text("Troubleshooting", style = MaterialTheme.typography.titleSmall)
                Text("If the app returns to login, update to the latest signed APK. If GitHub is not connected, reconnect from the GitHub screen. If a build fails, open Build History and read the failed step.")
            }
        }
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Diagnostics", style = MaterialTheme.typography.titleSmall)
                Text("Backend: ${state.backendBaseUrl.ifBlank { "not configured" }}", style = MaterialTheme.typography.bodySmall)
                Text("GitHub: ${if (state.githubStatus?.connected == true) "connected" else "not connected"}", style = MaterialTheme.typography.bodySmall)
                Text("Model: ${modelLabel(state.selectedModel)}", style = MaterialTheme.typography.bodySmall)
                Text("Conversations: ${state.conversations.size}", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { viewModel.refreshAll() }) { Text("Refresh diagnostics") }
            }
        }
        Button(
            onClick = { runCatching { uriHandler.openUri("https://github.com/SikoroApps/Cloud-OpenCode-Builder") } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open project on GitHub") }
    }
}

internal sealed interface MdPart {
    data class Code(val language: String, val code: String) : MdPart
    data class Heading(val level: Int, val text: String) : MdPart
    data class Bullet(val text: String) : MdPart
    data class Quote(val text: String) : MdPart
    data class Paragraph(val text: String) : MdPart
}

internal fun parseMarkdown(content: String): List<MdPart> {
    val parts = mutableListOf<MdPart>()
    val paragraph = StringBuilder()
    val code = StringBuilder()
    var inCode = false
    var language = "code"

    fun flushParagraph() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) parts.add(MdPart.Paragraph(text))
        paragraph.clear()
    }

    for (line in content.lines()) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                parts.add(MdPart.Code(language.ifBlank { "code" }, code.toString().trimEnd()))
                code.clear()
                inCode = false
                language = "code"
            } else {
                flushParagraph()
                language = trimmed.removePrefix("```").trim()
                inCode = true
            }
            continue
        }
        if (inCode) {
            code.appendLine(line)
            continue
        }
        when {
            line.isBlank() -> flushParagraph()
            trimmed.startsWith("### ") -> {
                flushParagraph()
                parts.add(MdPart.Heading(3, trimmed.removePrefix("### ").trim()))
            }
            trimmed.startsWith("## ") -> {
                flushParagraph()
                parts.add(MdPart.Heading(2, trimmed.removePrefix("## ").trim()))
            }
            trimmed.startsWith("# ") -> {
                flushParagraph()
                parts.add(MdPart.Heading(1, trimmed.removePrefix("# ").trim()))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                parts.add(MdPart.Bullet(trimmed.substring(2).trim()))
            }
            trimmed.startsWith("> ") -> {
                flushParagraph()
                parts.add(MdPart.Quote(trimmed.removePrefix("> ").trim()))
            }
            else -> paragraph.appendLine(line)
        }
    }
    if (inCode && code.isNotEmpty()) parts.add(MdPart.Code(language.ifBlank { "code" }, code.toString().trimEnd()))
    flushParagraph()
    return parts
}

@Composable
private fun MarkdownText(content: String) {
    val parts = remember(content) { parseMarkdown(content) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEach { part ->
            when (part) {
                is MdPart.Code -> CodeBlock(part.language, part.code)
                is MdPart.Heading -> Text(
                    renderInline(part.text),
                    style = when (part.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                is MdPart.Bullet -> Row(verticalAlignment = Alignment.Top) {
                    Text("•", color = ChatAccent, modifier = Modifier.padding(end = 7.dp))
                    Text(renderInline(part.text), style = MaterialTheme.typography.bodyLarge)
                }
                is MdPart.Quote -> Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.width(3.dp).height(22.dp).background(ChatAccent, RoundedCornerShape(2.dp)))
                    Text(
                        renderInline(part.text),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(start = 9.dp),
                    )
                }
                is MdPart.Paragraph -> Text(renderInline(part.text), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

internal fun renderInline(text: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < text.length) {
        when {
            text.startsWith("**", index) -> {
                val end = text.indexOf("**", index + 2)
                if (end > index + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(index + 2, end)) }
                    index = end + 2
                } else {
                    append("**")
                    index += 2
                }
            }
            text.startsWith("`", index) -> {
                val end = text.indexOf('`', index + 1)
                if (end > index + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x332F2F2F))) {
                        append(text.substring(index + 1, end))
                    }
                    index = end + 1
                } else {
                    append('`')
                    index += 1
                }
            }
            text.startsWith("*", index) -> {
                val end = text.indexOf('*', index + 1)
                if (end > index + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(index + 1, end)) }
                    index = end + 1
                } else {
                    append('*')
                    index += 1
                }
            }
            text.startsWith("[", index) -> {
                val close = text.indexOf("](", index + 1)
                val end = if (close > 0) text.indexOf(')', close + 2) else -1
                if (close > 0 && end > close) {
                    val label = text.substring(index + 1, close)
                    val url = text.substring(close + 2, end)
                    withStyle(SpanStyle(color = ChatAccent, textDecoration = TextDecoration.Underline)) { append(label) }
                    append(" (")
                    withStyle(SpanStyle(color = ChatMuted, fontSize = 12.sp)) { append(url) }
                    append(")")
                    index = end + 1
                } else {
                    append('[')
                    index += 1
                }
            }
            else -> {
                append(text[index])
                index += 1
            }
        }
    }
}

private val codeTokenRegex = Regex(
    "(//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/)|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|\\b(fun|val|var|class|object|interface|data|if|else|when|for|while|return|import|package|suspend|private|public|override|true|false|null|const|let|async|await|function|export|default|new|this|try|catch|throw|switch|case|break|continue|type|def|from|as|in|is|not|and|or)\\b|\\b(\\d+(?:\\.\\d+)?)\\b",
)

@Composable
private fun CodeBlock(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0D1117))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF161B22)).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.ifBlank { "code" }, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B949E), modifier = Modifier.weight(1f))
            IconButton(onClick = { clipboard.setText(AnnotatedString(code)) }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy code", tint = Color(0xFF8B949E), modifier = Modifier.size(14.dp))
            }
        }
        Text(
            highlightCode(code),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = Color(0xFFD4D4D4),
            softWrap = false,
        )
    }
}

internal fun highlightCode(code: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (match in codeTokenRegex.findAll(code)) {
        append(code.substring(last, match.range.first))
        val token = match.value
        val color = when {
            match.groups[1] != null -> Color(0xFF6A9955)
            match.groups[2] != null -> Color(0xFFCE9178)
            match.groups[3] != null -> Color(0xFF569CD6)
            match.groups[4] != null -> Color(0xFFB5CEA8)
            else -> Color(0xFFD4D4D4)
        }
        withStyle(SpanStyle(color = color)) { append(token) }
        last = match.range.last + 1
    }
    append(code.substring(last))
}
