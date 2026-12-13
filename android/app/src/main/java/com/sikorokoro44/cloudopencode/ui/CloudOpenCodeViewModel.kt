package com.sikorokoro44.cloudopencode.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sikorokoro44.cloudopencode.data.network.ApkChecksum
import com.sikorokoro44.cloudopencode.data.network.ApkDownloadLink
import com.sikorokoro44.cloudopencode.data.network.AutoApkDelivery
import com.sikorokoro44.cloudopencode.data.network.BuildArtifact
import com.sikorokoro44.cloudopencode.data.network.BuildLogSummary
import com.sikorokoro44.cloudopencode.data.network.ChatAttachmentDto
import com.sikorokoro44.cloudopencode.data.network.ChatMessageDto
import com.sikorokoro44.cloudopencode.data.network.ChatStreamEvent
import com.sikorokoro44.cloudopencode.data.network.ChatStreamHandle
import com.sikorokoro44.cloudopencode.data.network.CloudApiClient
import com.sikorokoro44.cloudopencode.data.network.CloudChatResponse
import com.sikorokoro44.cloudopencode.data.network.CloudImage
import com.sikorokoro44.cloudopencode.data.network.CloudTask
import com.sikorokoro44.cloudopencode.data.network.ConfigReadiness
import com.sikorokoro44.cloudopencode.data.network.ConversationDto
import com.sikorokoro44.cloudopencode.data.network.ConversationSummaryDto
import com.sikorokoro44.cloudopencode.data.network.GithubRepository
import com.sikorokoro44.cloudopencode.data.network.GithubStatus
import com.sikorokoro44.cloudopencode.data.network.ProjectBuild
import com.sikorokoro44.cloudopencode.data.network.ProjectCommit
import com.sikorokoro44.cloudopencode.data.network.ProjectFile
import com.sikorokoro44.cloudopencode.data.network.UserSettingsDto
import com.sikorokoro44.cloudopencode.data.network.WebSearchResponse
import com.sikorokoro44.cloudopencode.security.EncryptedTokenStore
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessageUi(
    val id: Long = 0,
    val role: String,
    val content: String,
    val model: String? = null,
    val attachments: List<String> = emptyList(),
    val createdAt: Long = 0,
    val pending: Boolean = false,
)

data class PendingAttachment(
    val name: String,
    val type: String,
    val content: String? = null,
    val imageId: String? = null,
    val analysis: String? = null,
)

data class CloudUiState(
    val token: String? = null,
    val email: String? = null,
    val loading: Boolean = false,
    val message: UiMessage? = null,
    val canRetry: Boolean = false,
    val sessionChecking: Boolean = false,
    val onboardingComplete: Boolean = false,
    val selectedTab: Int = 0,
    val themeMode: String = "dark",
    val backendBaseUrl: String = "",
    val models: List<String> = emptyList(),
    val readiness: ConfigReadiness? = null,
    val chatSessionKey: String = "default",
    val chatInput: String = "",
    val chatMessages: List<ChatMessageUi> = emptyList(),
    val chatModel: String? = null,
    val chatAttempts: List<String> = emptyList(),
    val conversations: List<ConversationSummaryDto> = emptyList(),
    val currentConversation: ConversationDto? = null,
    val conversationSearch: String = "",
    val selectedModel: String? = null,
    val customInstructions: String = "",
    val attachments: List<PendingAttachment> = emptyList(),
    val streaming: Boolean = false,
    val streamingContent: String = "",
    val streamingRequestId: String? = null,
    val buildMode: Boolean = false,
    val projects: List<com.sikorokoro44.cloudopencode.data.network.GithubProject> = emptyList(),
    val webSearch: Boolean = false,
    val lastSearch: WebSearchResponse? = null,
    val githubStatus: GithubStatus? = null,
    val repositories: List<GithubRepository> = emptyList(),
    val selectedProjectName: String? = null,
    val appPrompt: String = "",
    val appNameInput: String = "",
    val packageNameInput: String = "",
    val appTask: CloudTask? = null,
    val appBuild: ProjectBuild? = null,
    val appApk: AutoApkDelivery? = null,
    val appProjectKind: String = "android",
    val appWebReady: Boolean = false,
    val appBuildPolling: Boolean = false,
    val appBuildError: String? = null,
    val projectArchiveLoading: Boolean = false,
    val projectArchiveUrl: String? = null,
    val pullRequestLoading: Boolean = false,
    val pullRequestUrl: String? = null,
    val repoNameInput: String = "",
    val repoDescriptionInput: String = "",
    val files: List<ProjectFile> = emptyList(),
    val selectedFilePath: String? = null,
    val fileDraft: String = "",
    val aiInstruction: String = "",
    val commitMessage: String = "Update project files",
    val commits: List<ProjectCommit> = emptyList(),
    val builds: List<ProjectBuild> = emptyList(),
    val buildWorkflowPath: String = ".github/workflows/android-build.yml",
    val buildRef: String = "main",
    val buildLogs: String = "",
    val buildLogSummary: BuildLogSummary? = null,
    val buildArtifacts: List<BuildArtifact> = emptyList(),
    val selectedBuildId: String? = null,
    val selectedArtifactId: Long? = null,
    val apkArtifactIdInput: String = "",
    val apkDownloadUrl: String? = null,
    val apkDownloadExpiresAt: Long? = null,
    val apkChecksum: ApkChecksum? = null,
    val apkDeliveryLoading: Boolean = false,
    val apkDeliveryMessage: String? = null,
    val tasks: List<CloudTask> = emptyList(),
    val newTaskDescription: String = "",
    val images: List<CloudImage> = emptyList(),
    val imagePrompt: String = "",
)

class CloudOpenCodeViewModel(
    private val client: CloudApiClient,
    private val tokenStore: EncryptedTokenStore,
    private val settings: AppSettings,
    private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(CloudUiState())
    val state: StateFlow<CloudUiState> = _state.asStateFlow()

    private var lastFailedAction: (() -> Unit)? = null
    private var buildPollJob: Job? = null
    private var appPollJob: Job? = null
    private var streamHandle: ChatStreamHandle? = null
    private var settingsLoaded = false

    init {
        _state.update {
            it.copy(
                onboardingComplete = settings.onboardingComplete,
                selectedTab = settings.selectedTab.coerceIn(0, TAB_COUNT - 1),
                themeMode = settings.themeMode,
                chatSessionKey = settings.chatSessionKey(),
                webSearch = settings.webSearch,
                backendBaseUrl = client.baseUrl(),
            )
        }
        val stored = tokenStore.load()
        Log.i(TAG, "startup backend=${client.baseUrl()} storedSession=${!stored.isNullOrBlank()}")
        if (!stored.isNullOrBlank()) {
            _state.update { it.copy(token = stored, sessionChecking = true) }
            viewModelScope.launch(Dispatchers.IO) { verifyStoredSession(stored) }
        }
    }

    fun retrySessionCheck() {
        val token = tokenStore.load() ?: _state.value.token
        if (token.isNullOrBlank()) {
            clearSession()
            return
        }
        _state.update { it.copy(sessionChecking = true, message = null, canRetry = false) }
        viewModelScope.launch(Dispatchers.IO) { verifyStoredSession(token) }
    }

    private suspend fun verifyStoredSession(token: String) {
        client.me(token).onSuccess { user ->
            _state.update { it.copy(email = user.email, sessionChecking = false) }
            refreshAll(token)
        }.onFailure { error ->
            if (UserFacingErrors.isUnauthorized(error)) {
                Log.w(TAG, "stored session rejected with HTTP 401; clearing local token")
                tokenStore.clear()
                clearSession()
                _state.update {
                    it.copy(sessionChecking = false, message = UiMessage("Your session expired. Sign in again.", MessageSeverity.Error))
                }
            } else {
                _state.update {
                    it.copy(
                        sessionChecking = false,
                        canRetry = true,
                        message = UiMessage(UserFacingErrors.describe(error, "Could not verify your session"), MessageSeverity.Error),
                    )
                }
            }
        }
    }

    // ---- User messages and session -------------------------------------------------------

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun retryLastAction() {
        val action = lastFailedAction
        if (action == null) {
            _state.update { it.copy(message = UiMessage("Nothing to retry", MessageSeverity.Info)) }
            return
        }
        _state.update { it.copy(canRetry = false) }
        action()
    }

    fun completeOnboarding() {
        settings.onboardingComplete = true
        _state.update { it.copy(onboardingComplete = true) }
    }

    fun setTab(index: Int) {
        val selected = index.coerceIn(0, TAB_COUNT - 1)
        settings.selectedTab = selected
        _state.update { it.copy(selectedTab = selected) }
        when (selected) {
            TAB_GITHUB -> refreshGithub()
            TAB_BUILDS, TAB_APK -> {
                refreshBuilds()
                pollBuilds()
            }
            TAB_CHAT -> if (_state.value.chatMessages.isEmpty()) refreshChatHistory()
            TAB_PROJECTS -> refreshProjects()
            TAB_SEARCH -> loadConversations(_state.value.conversationSearch)
            else -> Unit
        }
    }

    fun setThemeMode(value: String) {
        val mode = if (value in setOf("light", "dark", "system")) value else "system"
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
        val token = _state.value.token
        if (token != null) viewModelScope.launch(Dispatchers.IO) { persistSettings(token) }
    }

    fun clearMessage() = dismissMessage()
    fun updateAppPrompt(value: String) = _state.update { it.copy(appPrompt = value) }
    fun updateAppName(value: String) = _state.update { it.copy(appNameInput = value) }
    fun updatePackageName(value: String) = _state.update { it.copy(packageNameInput = value) }
    fun updateRepoName(value: String) = _state.update { it.copy(repoNameInput = value) }
    fun updateRepoDescription(value: String) = _state.update { it.copy(repoDescriptionInput = value) }
    fun updateFileDraft(value: String) = _state.update { it.copy(fileDraft = value) }
    fun updateAiInstruction(value: String) = _state.update { it.copy(aiInstruction = value) }
    fun updateCommitMessage(value: String) = _state.update { it.copy(commitMessage = value) }
    fun updateBuildWorkflowPath(value: String) = _state.update { it.copy(buildWorkflowPath = value) }
    fun updateBuildRef(value: String) = _state.update { it.copy(buildRef = value) }
    fun updateTaskDescription(value: String) = _state.update { it.copy(newTaskDescription = value) }
    fun updateImagePrompt(value: String) = _state.update { it.copy(imagePrompt = value) }
    fun updateWebSearch(value: Boolean) {
        settings.webSearch = value
        _state.update { it.copy(webSearch = value) }
        val token = _state.value.token
        if (token != null) viewModelScope.launch(Dispatchers.IO) { persistSettings(token) }
    }

    private fun succeed(text: String) {
        lastFailedAction = null
        _state.update { it.copy(message = UiMessage(text, MessageSeverity.Success), canRetry = false) }
    }

    private fun inform(text: String) = _state.update { it.copy(message = UiMessage(text, MessageSeverity.Info)) }

    private fun report(
        fallback: String,
        error: Throwable? = null,
        retry: (() -> Unit)? = null,
        changeLoading: Boolean = true,
    ) {
        val text = UserFacingErrors.describe(error, fallback)
        if (UserFacingErrors.isUnauthorized(error)) {
            clearSession()
            _state.update { it.copy(message = UiMessage(text, MessageSeverity.Error)) }
            return
        }
        lastFailedAction = retry
        _state.update {
            it.copy(
                message = UiMessage(text, MessageSeverity.Error),
                canRetry = retry != null,
                loading = if (changeLoading) false else it.loading,
                apkDeliveryLoading = if (changeLoading) false else it.apkDeliveryLoading,
            )
        }
    }

    private fun clearSession() {
        tokenStore.clear()
        buildPollJob?.cancel()
        appPollJob?.cancel()
        streamHandle?.cancel()
        streamHandle = null
        lastFailedAction = null
        _state.update {
            it.copy(
                canRetry = false,
                sessionChecking = false,
                token = null,
                email = null,
                loading = false,
                chatMessages = emptyList(),
                conversations = emptyList(),
                currentConversation = null,
                streaming = false,
                streamingContent = "",
                streamingRequestId = null,
                attachments = emptyList(),
                projects = emptyList(),
                githubStatus = null,
                repositories = emptyList(),
                selectedProjectName = null,
                files = emptyList(),
                builds = emptyList(),
                apkDownloadUrl = null,
            )
        }
    }

    fun register(email: String, password: String) = authenticate(email, password, true)
    fun login(email: String, password: String) = authenticate(email, password, false)

    private fun authenticate(email: String, password: String, register: Boolean) {
        if (client.baseUrl().isBlank()) {
            _state.update {
                it.copy(message = UiMessage("This build has no backend URL. Install the signed release APK.", MessageSeverity.Error))
            }
            return
        }
        if (!email.contains("@") || password.length < 8) {
            _state.update { it.copy(message = UiMessage("Enter an email address and a password of at least 8 characters", MessageSeverity.Error)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true, message = null) }
            val result = if (register) client.register(email, password) else client.login(email, password)
            result.onSuccess { token ->
                val saveError = runCatching { tokenStore.save(token.token) }.exceptionOrNull()
                _state.update { it.copy(token = token.token, email = email, loading = false) }
                if (saveError != null) {
                    Log.e(TAG, "could not persist the session token", saveError)
                    _state.update {
                        it.copy(message = UiMessage("Signed in, but this device could not save the session. You may need to sign in again after closing the app.", MessageSeverity.Error))
                    }
                } else {
                    succeed("Authenticated")
                }
                refreshAll(token.token)
            }.onFailure { error ->
                report(if (register) "Registration failed" else "Sign in failed", error, retry = {
                    authenticate(email, password, register)
                })
            }
        }
    }

    fun logout() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val result = client.logout(token)
            tokenStore.clear()
            clearSession()
            val message = if (result.isSuccess) {
                UiMessage("Logged out", MessageSeverity.Success)
            } else {
                UiMessage("Signed out locally; backend logout failed", MessageSeverity.Error)
            }
            _state.update { it.copy(message = message) }
        }
    }

    fun refreshAll(requestedToken: String? = null) {
        val token = requestedToken ?: _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            val me = client.me(token)
            if (me.isFailure) {
                report("Could not verify your account", me.exceptionOrNull())
                _state.update { it.copy(loading = false) }
                return@launch
            }
            _state.update { it.copy(email = me.getOrNull()?.email ?: _state.value.email) }
            client.models().onSuccess { models -> _state.update { it.copy(models = models) } }
                .onFailure { error -> report("Model list unavailable", error, changeLoading = false) }
            client.configReadiness(token).onSuccess { readiness -> _state.update { it.copy(readiness = readiness) } }
                .onFailure { error -> report("Configuration status unavailable", error, changeLoading = false) }
            fetchSettings(token)
            fetchConversations(token, _state.value.conversationSearch)
            fetchProjects(token)
            fetchHistory(token, _state.value.chatSessionKey)
            val github = fetchGithub(token)
            if (github?.connected == true) {
                fetchFiles(token)
                fetchCommits(token)
                fetchBuilds(token)
                resumeAppBuild(token)
            } else {
                // Project endpoints return 409 github_not_connected; do not surface that as an
                // error when the account simply has not connected GitHub yet.
                _state.update {
                    it.copy(
                        files = emptyList(),
                        commits = emptyList(),
                        builds = emptyList(),
                        appBuildPolling = false,
                    )
                }
            }
            fetchTasks(token)
            fetchImages(token)
            _state.update { it.copy(loading = false) }
        }
    }

    // ---- Chat, conversations, settings and projects -------------------------------------

    private fun ChatMessageDto.toUi(): ChatMessageUi = ChatMessageUi(
        id = id,
        role = role,
        content = content,
        model = model,
        attachments = attachments.map { it.name },
        createdAt = createdAt,
    )

    private fun summaryToConversation(summary: ConversationSummaryDto): ConversationDto = ConversationDto(
        id = summary.id,
        title = summary.title,
        projectId = summary.projectId,
        model = summary.model,
        customInstructions = summary.customInstructions,
        pinned = summary.pinned,
        messageCount = summary.messageCount,
        createdAt = summary.createdAt,
        updatedAt = summary.updatedAt,
        lastMessageAt = summary.lastMessageAt,
        messages = emptyList(),
    )

    fun switchChatSession(value: String) {
        val key = value.trim().ifBlank { "default" }
        if (key == "default") {
            settings.saveChatSessionKey(key)
            _state.update { it.copy(chatSessionKey = key, chatMessages = emptyList(), currentConversation = null) }
            refreshChatHistory()
        } else {
            selectConversation(key)
        }
    }

    fun newChat() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val model = _state.value.selectedModel
            val instructions = _state.value.customInstructions.ifBlank { null }
            client.createConversation(token, model = model, customInstructions = instructions)
                .onSuccess { summary ->
                    settings.saveChatSessionKey(summary.id)
                    _state.update {
                        it.copy(
                            chatSessionKey = summary.id,
                            currentConversation = summaryToConversation(summary),
                            chatMessages = emptyList(),
                            chatInput = "",
                            attachments = emptyList(),
                            streaming = false,
                            streamingContent = "",
                            streamingRequestId = null,
                            chatModel = summary.model,
                        )
                    }
                    fetchConversations(token, _state.value.conversationSearch)
                    inform("New conversation started")
                }
                .onFailure {
                    val localId = "chat-${System.currentTimeMillis()}"
                    settings.saveChatSessionKey(localId)
                    _state.update {
                        it.copy(
                            chatSessionKey = localId,
                            currentConversation = null,
                            chatMessages = emptyList(),
                            chatInput = "",
                            attachments = emptyList(),
                            streaming = false,
                            streamingContent = "",
                        )
                    }
                    inform("New conversation started")
                }
        }
    }

    fun selectConversation(conversationId: String) {
        if (conversationId.isBlank()) return
        settings.saveChatSessionKey(conversationId)
        _state.update {
            it.copy(
                chatSessionKey = conversationId,
                chatMessages = emptyList(),
                currentConversation = null,
                streaming = false,
                streamingContent = "",
                streamingRequestId = null,
            )
        }
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.getConversation(token, conversationId).onSuccess { conversation ->
                _state.update {
                    it.copy(
                        currentConversation = conversation,
                        chatMessages = conversation.messages.map { message -> message.toUi() },
                        chatModel = conversation.model,
                        selectedModel = conversation.model ?: it.selectedModel,
                        customInstructions = conversation.customInstructions ?: it.customInstructions,
                    )
                }
            }.onFailure {
                fetchHistory(token, conversationId)
            }
        }
    }

    fun refreshChatHistory() {
        val token = _state.value.token ?: return
        val conversationId = _state.value.chatSessionKey
        viewModelScope.launch(Dispatchers.IO) { fetchHistory(token, conversationId) }
    }

    private suspend fun fetchHistory(token: String, sessionKey: String) {
        client.history(token, sessionKey).onSuccess { history ->
            _state.update {
                it.copy(chatMessages = history.map { message -> message.toUi() })
            }
        }.onFailure { error -> report("Chat history unavailable", error, changeLoading = false) }
    }

    fun updateConversationSearch(value: String) {
        _state.update { it.copy(conversationSearch = value) }
    }

    fun loadConversations(query: String = _state.value.conversationSearch) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchConversations(token, query) }
    }

    private suspend fun fetchConversations(token: String, query: String) {
        client.listConversations(token, query).onSuccess { conversations ->
            _state.update { it.copy(conversations = conversations) }
        }.onFailure { error -> report("Conversation list unavailable", error, changeLoading = false) }
    }

    fun renameConversation(conversationId: String, title: String) {
        val token = _state.value.token ?: return
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            client.updateConversation(token, conversationId, title = title.trim()).onSuccess { summary ->
                _state.update {
                    it.copy(
                        conversations = it.conversations.map { item -> if (item.id == summary.id) summary else item },
                        currentConversation = if (it.currentConversation?.id == summary.id) {
                            it.currentConversation.copy(title = summary.title)
                        } else it.currentConversation,
                    )
                }
                succeed("Conversation renamed")
            }.onFailure { error -> report("Rename failed", error) }
        }
    }

    fun deleteConversation(conversationId: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.deleteConversation(token, conversationId).onSuccess {
                val wasCurrent = _state.value.chatSessionKey == conversationId
                _state.update {
                    it.copy(conversations = it.conversations.filterNot { item -> item.id == conversationId })
                }
                if (wasCurrent) newChat()
                succeed("Conversation deleted")
            }.onFailure { error -> report("Delete failed", error) }
        }
    }

    fun exportConversation(conversationId: String = _state.value.chatSessionKey) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.exportConversation(token, conversationId).onSuccess { text ->
                withContext(Dispatchers.Main) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Cloud OpenCode conversation")
                        putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(Intent.createChooser(send, "Export conversation").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }.onFailure { error -> report("Export failed", error) }
        }
    }

    fun updateCustomInstructions(value: String) {
        _state.update { it.copy(customInstructions = value) }
    }

    fun saveCustomInstructions() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            persistSettings(token)
            succeed("Custom instructions saved")
        }
    }

    fun setSelectedModel(model: String?) {
        _state.update { it.copy(selectedModel = model) }
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { persistSettings(token) }
    }

    private suspend fun persistSettings(token: String) {
        val current = _state.value
        client.saveSettings(
            token = token,
            defaultModel = current.selectedModel,
            customInstructions = current.customInstructions.ifBlank { null },
            theme = current.themeMode,
            webSearch = current.webSearch,
        ).onFailure { error -> report("Settings could not be saved", error, changeLoading = false) }
    }

    private suspend fun fetchSettings(token: String) {
        client.getSettings(token).onSuccess { remote ->
            settingsLoaded = true
            if (remote.theme in setOf("light", "dark", "system")) settings.themeMode = remote.theme
            _state.update {
                it.copy(
                    selectedModel = remote.defaultModel,
                    customInstructions = remote.customInstructions.orEmpty(),
                    themeMode = if (remote.theme in setOf("light", "dark", "system")) remote.theme else it.themeMode,
                    webSearch = remote.webSearch,
                )
            }
        }.onFailure {
            // Settings are an enhancement; a missing row must not block chat.
        }
    }

    fun refreshProjects() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchProjects(token) }
    }

    private suspend fun fetchProjects(token: String) {
        client.listProjects(token).onSuccess { projects -> _state.update { it.copy(projects = projects) } }
            .onFailure { error -> report("Project list unavailable", error, changeLoading = false) }
    }

    fun setBuildMode(value: Boolean) {
        _state.update { it.copy(buildMode = value) }
    }

    fun setAppKind(value: String) {
        _state.update { it.copy(appProjectKind = if (value == "web") "web" else "android") }
    }

    fun updateChatInput(value: String) = _state.update { it.copy(chatInput = value) }

    fun sendChat() {
        val token = _state.value.token ?: return
        if (_state.value.streaming) return
        val content = _state.value.chatInput.trim()
        if (content.isBlank()) {
            _state.update { it.copy(message = UiMessage("Enter a message first", MessageSeverity.Error)) }
            return
        }
        val wantsBuild = _state.value.buildMode || ChatIntent.looksLikeBuildRequest(content)
        if (wantsBuild) {
            if (_state.value.githubStatus?.connected == true) {
                startAppBuildFromChat(token, content)
            } else {
                _state.update {
                    it.copy(
                        message = UiMessage("Connect GitHub first. The generated app is committed to your repository.", MessageSeverity.Error),
                        selectedTab = TAB_GITHUB,
                    )
                }
                refreshGithub()
            }
            return
        }
        val conversationId = _state.value.chatSessionKey.ifBlank { "chat-${System.currentTimeMillis()}" }
        val attachments = _state.value.attachments
        val model = _state.value.selectedModel
        val instructions = _state.value.customInstructions.ifBlank { null }
        val web = _state.value.webSearch
        val optimistic = ChatMessageUi(
            role = "user",
            content = content,
            attachments = attachments.map { it.name },
            createdAt = System.currentTimeMillis(),
            pending = true,
        )
        _state.update {
            it.copy(
                chatSessionKey = conversationId,
                chatInput = "",
                attachments = emptyList(),
                chatMessages = it.chatMessages + optimistic,
                streaming = true,
                streamingContent = "",
                streamingRequestId = null,
                lastSearch = null,
                message = null,
                chatAttempts = emptyList(),
            )
        }
        settings.saveChatSessionKey(conversationId)
        val dtoAttachments = attachments.map {
            ChatAttachmentDto(name = it.name, type = it.type, content = it.content, imageId = it.imageId, analysis = it.analysis)
        }
        client.streamChat(
            token = token,
            conversationId = conversationId,
            content = content,
            webSearch = web,
            model = model,
            customInstructions = instructions,
            attachments = dtoAttachments,
            projectId = _state.value.currentConversation?.projectId,
        ) { event -> handleStreamEvent(conversationId, event) }
            .onSuccess { handle -> streamHandle = handle }
            .onFailure { error ->
                _state.update {
                    it.copy(
                        streaming = false,
                        streamingContent = "",
                        chatInput = content,
                        attachments = attachments,
                        chatMessages = it.chatMessages.filterNot { message -> message.pending },
                    )
                }
                report("Chat failed", error, retry = { sendChat() })
            }
    }

    private fun handleStreamEvent(conversationId: String, event: ChatStreamEvent) {
        when (event.type) {
            "meta" -> {
                val current = _state.value
                if (current.chatSessionKey != conversationId) return
                val userMessage = event.userMessage
                val messages = if (userMessage != null) {
                    current.chatMessages.map { message ->
                        if (message.pending && message.role == "user") userMessage.toUi() else message
                    }
                } else current.chatMessages
                _state.update {
                    it.copy(
                        chatMessages = messages,
                        streamingRequestId = event.requestId,
                        lastSearch = event.webSearch ?: it.lastSearch,
                    )
                }
            }
            "delta" -> {
                val current = _state.value
                if (current.chatSessionKey != conversationId) return
                _state.update { it.copy(streamingContent = it.streamingContent + (event.content ?: "")) }
            }
            "done" -> {
                val current = _state.value
                if (current.chatSessionKey != conversationId) return
                val assistant = event.assistantMessage?.toUi()
                    ?: ChatMessageUi(role = "assistant", content = current.streamingContent, model = event.model)
                _state.update {
                    it.copy(
                        chatMessages = it.chatMessages + assistant,
                        streaming = false,
                        streamingContent = "",
                        streamingRequestId = null,
                        chatModel = event.model ?: assistant.model,
                        chatAttempts = emptyList(),
                    )
                }
                streamHandle = null
                val token = _state.value.token
                if (token != null) {
                    viewModelScope.launch(Dispatchers.IO) {
                        fetchConversations(token, _state.value.conversationSearch)
                        fetchHistory(token, conversationId)
                    }
                }
            }
            "error" -> {
                val current = _state.value
                if (current.chatSessionKey != conversationId) return
                val partial = current.streamingContent
                val messages = if (partial.isNotBlank()) {
                    current.chatMessages + ChatMessageUi(role = "assistant", content = partial, model = event.model)
                } else current.chatMessages
                _state.update {
                    it.copy(
                        chatMessages = messages,
                        streaming = false,
                        streamingContent = "",
                        streamingRequestId = null,
                        message = UiMessage(event.message ?: "Chat failed", MessageSeverity.Error),
                    )
                }
                streamHandle = null
            }
        }
    }

    fun stopStreaming() {
        val handle = streamHandle
        val requestId = handle?.requestId ?: _state.value.streamingRequestId
        handle?.cancel()
        streamHandle = null
        val token = _state.value.token
        val conversationId = _state.value.chatSessionKey
        val partial = _state.value.streamingContent
        if (partial.isNotBlank()) {
            _state.update {
                it.copy(
                    chatMessages = it.chatMessages + ChatMessageUi(role = "assistant", content = partial, model = it.chatModel),
                    streamingContent = "",
                )
            }
        }
        _state.update { it.copy(streaming = false, streamingRequestId = null) }
        if (token != null) {
            viewModelScope.launch(Dispatchers.IO) {
                if (!requestId.isNullOrBlank()) client.stopChat(token, requestId)
                delay(700)
                fetchHistory(token, conversationId)
                fetchConversations(token, _state.value.conversationSearch)
            }
        }
    }

    fun regenerateLast() {
        val token = _state.value.token ?: return
        val conversationId = _state.value.chatSessionKey
        if (_state.value.streaming) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true, streaming = true, streamingContent = "", message = null) }
            client.regenerate(
                token,
                conversationId,
                _state.value.selectedModel,
                _state.value.customInstructions.ifBlank { null },
                _state.value.webSearch,
            ).onSuccess { response ->
                val conversation = response.conversation
                _state.update {
                    it.copy(
                        currentConversation = conversation ?: it.currentConversation,
                        chatMessages = conversation?.messages?.map { message -> message.toUi() } ?: it.chatMessages,
                        chatModel = response.assistantMessage?.model ?: it.chatModel,
                        loading = false,
                        streaming = false,
                    )
                }
                fetchConversations(token, _state.value.conversationSearch)
            }.onFailure { error ->
                _state.update { it.copy(loading = false, streaming = false) }
                report("Regenerate failed", error)
            }
        }
    }

    fun editMessage(messageId: Long, content: String) {
        val token = _state.value.token ?: return
        val conversationId = _state.value.chatSessionKey
        if (content.isBlank() || _state.value.streaming) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true, streaming = true, streamingContent = "", message = null) }
            client.editMessage(
                token,
                conversationId,
                messageId,
                content,
                _state.value.selectedModel,
                _state.value.customInstructions.ifBlank { null },
            ).onSuccess { response ->
                val conversation = response.conversation
                _state.update {
                    it.copy(
                        currentConversation = conversation ?: it.currentConversation,
                        chatMessages = conversation?.messages?.map { message -> message.toUi() } ?: it.chatMessages,
                        chatModel = response.assistantMessage?.model ?: it.chatModel,
                        loading = false,
                        streaming = false,
                    )
                }
                fetchConversations(token, _state.value.conversationSearch)
            }.onFailure { error ->
                _state.update { it.copy(loading = false, streaming = false) }
                report("Edit and resend failed", error)
            }
        }
    }

    fun attachFile(uri: Uri) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = context.contentResolver
            val name = queryDisplayName(uri) ?: "attachment"
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            if (mime.startsWith("image/")) {
                val bytes = readBytes(uri, 5 * 1024 * 1024) ?: run {
                    _state.update { it.copy(message = UiMessage("Image is too large (maximum 5 MB)", MessageSeverity.Error)) }
                    return@launch
                }
                val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                client.uploadImage(token, name, mime, base64).onSuccess { image ->
                    client.analyzeImage(token, image.id, "Describe this image in detail so it can be used in an app-building conversation.").onSuccess { analysis ->
                        _state.update {
                            it.copy(
                                attachments = it.attachments + PendingAttachment(
                                    name = name,
                                    type = mime,
                                    imageId = image.id,
                                    analysis = analysis.content,
                                ),
                            )
                        }
                    }.onFailure {
                        _state.update {
                            it.copy(attachments = it.attachments + PendingAttachment(name = name, type = mime, imageId = image.id))
                        }
                    }
                }.onFailure { error -> report("Image upload failed", error) }
            } else {
                val text = readText(uri, 100_000) ?: run {
                    _state.update { it.copy(message = UiMessage("File is too large (maximum 100 KB of text)", MessageSeverity.Error)) }
                    return@launch
                }
                _state.update { it.copy(attachments = it.attachments + PendingAttachment(name = name, type = mime, content = text)) }
            }
        }
    }

    fun removeAttachment(index: Int) {
        _state.update {
            if (index in it.attachments.indices) it.copy(attachments = it.attachments.filterIndexed { i, _ -> i != index }) else it
        }
    }

    fun clearAttachments() = _state.update { it.copy(attachments = emptyList()) }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun readBytes(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return@use null
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }.getOrNull()

    private fun readText(uri: Uri, maxChars: Int): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val text = input.bufferedReader().use { it.readText() }
            if (text.length > maxChars) null else text
        }
    }.getOrNull()

    private fun startAppBuildFromChat(token: String, prompt: String) {
        val appName = ChatIntent.appNameFromPrompt(prompt)
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true, message = UiMessage("Starting the cloud app build…", MessageSeverity.Info)) }
            val conversation = client.createConversation(
                token,
                title = prompt.take(64),
                model = _state.value.selectedModel,
                customInstructions = _state.value.customInstructions.ifBlank { null },
            ).getOrNull()
            val conversationId = conversation?.id ?: "build-${System.currentTimeMillis()}"
            val userMessage = ChatMessageUi(role = "user", content = prompt, createdAt = System.currentTimeMillis())
            _state.update {
                it.copy(
                    chatSessionKey = conversationId,
                    currentConversation = conversation?.let(::summaryToConversation),
                    chatMessages = it.chatMessages + userMessage,
                    chatInput = "",
                    attachments = emptyList(),
                    loading = false,
                    streaming = false,
                )
            }
            settings.saveChatSessionKey(conversationId)
            val kind = _state.value.appProjectKind
            val repoFullName = _state.value.selectedProjectName
            client.createAppBuildJob(token, prompt, appName, "", repoFullName, kind).onSuccess { job ->
                client.updateConversation(token, conversationId, projectId = job.project.id)
                val isWeb = job.project.kind == "web"
                val assistant = ChatMessageUi(
                    role = "assistant",
                    content = if (isWeb) {
                        "I started the **${job.appName}** web project. The cloud worker will generate the HTML, CSS and JavaScript, commit it to `${job.project.repoFullName}`, and keep the ZIP ready to download. You can close the app; the task continues on the server."
                    } else {
                        "I started building **${job.appName}**. The cloud worker will generate the project, commit it to `${job.project.repoFullName}`, run the GitHub Actions build, and attach the APK here when it is ready. You can close the app; the build continues on the server."
                    },
                    model = "cloud-builder",
                )
                _state.update {
                    it.copy(
                        chatMessages = it.chatMessages + assistant,
                        appTask = job.task,
                        appBuild = null,
                        appApk = null,
                        appProjectKind = job.project.kind,
                        appWebReady = false,
                        appBuildPolling = true,
                        appBuildError = null,
                        projectArchiveUrl = null,
                        selectedProjectName = job.project.repoFullName,
                        message = UiMessage(
                            if (isWeb) "Web project queued. Progress will appear here and on the Build History screen." else "Build queued. Progress will appear here and on the Build History screen.",
                            MessageSeverity.Info,
                        ),
                    )
                }
                fetchConversations(token, _state.value.conversationSearch)
                fetchProjects(token)
                pollAppBuild(token, job.task.id)
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        chatMessages = it.chatMessages + ChatMessageUi(
                            role = "assistant",
                            content = "I could not start the build: ${UserFacingErrors.describe(error, "the backend rejected the request")}",
                            model = "cloud-builder",
                        ),
                        message = UiMessage("App build could not start", MessageSeverity.Error),
                    )
                }
            }
        }
    }

    // ---- GitHub --------------------------------------------------------------------------

    fun onAppResumed() {
        if (_state.value.token != null && !_state.value.sessionChecking) refreshGithub()
    }

    fun refreshGithub() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchGithub(token) }
    }

    private suspend fun fetchGithub(token: String): GithubStatus? {
        val result = client.githubStatus(token)
        result.onFailure { error -> report("GitHub status unavailable", error, changeLoading = false) }
        val status = result.getOrNull() ?: return null
        _state.update { it.copy(githubStatus = status) }
        if (!status.connected) {
            _state.update { it.copy(repositories = emptyList()) }
            return status
        }
        client.githubRepositories(token).onSuccess { repos -> _state.update { it.copy(repositories = repos) } }
            .onFailure { error -> report("Repository list unavailable", error, changeLoading = false) }
        client.selectedGithubProject(token).onSuccess { project ->
            _state.update { current ->
                if (project == null) {
                    current.copy(selectedProjectName = null)
                } else {
                    current.copy(
                        selectedProjectName = project.repoFullName,
                        appProjectKind = if (project.kind == "web") "web" else "android",
                    )
                }
            }
        }.onFailure { error -> report("Selected project unavailable", error, changeLoading = false) }
        return status
    }

    fun openGithubOAuth() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.githubOAuthStart(token).onSuccess { oauth ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(oauth.authorizationUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                val opened = runCatching { context.startActivity(intent) }.isSuccess
                _state.update {
                    it.copy(
                        message = UiMessage(
                            if (opened) "Complete GitHub authorization in the browser; the app will reconnect automatically."
                            else "No browser available to start GitHub authorization",
                            if (opened) MessageSeverity.Info else MessageSeverity.Error,
                        ),
                    )
                }
            }.onFailure { error ->
                report("Unable to start GitHub OAuth; check backend GitHub configuration", error)
            }
        }
    }

    fun handleGithubOAuthCallback(status: String?, error: String?) {
        val message = GithubOAuthResult.message(status, error)
        _state.update {
            it.copy(message = UiMessage(message, if (GithubOAuthResult.isConnected(status)) MessageSeverity.Success else MessageSeverity.Error))
        }
        setTab(TAB_GITHUB)
        if (GithubOAuthResult.isConnected(status)) refreshGithub()
    }

    fun createRepository() {
        val token = _state.value.token ?: return
        val current = _state.value
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.createGithubRepository(token, current.repoNameInput, current.repoDescriptionInput)
                .onSuccess { repo ->
                    succeed("Repository created: ${repo.fullName}")
                    fetchGithub(token)
                }.onFailure { error ->
                    report("Repository creation failed", error, retry = { createRepository() })
                }
            _state.update { it.copy(loading = false) }
        }
    }

    fun selectRepository(fullName: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.selectGithubProject(token, fullName).onSuccess { project ->
                _state.update { it.copy(appProjectKind = project.kind) }
                succeed("Selected ${project.repoFullName}")
                fetchFiles(token)
                fetchCommits(token)
                fetchBuilds(token)
            }.onFailure { error ->
                report("Project selection failed", error, retry = { selectRepository(fullName) })
            }
            _state.update { it.copy(loading = false) }
        }
    }

    fun disconnectGithub() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.githubDisconnect(token).onSuccess { result ->
                if (result.disconnected) {
                    succeed(if (result.revoked) "GitHub disconnected and token revoked" else "GitHub disconnected")
                } else {
                    _state.update { it.copy(message = UiMessage("GitHub disconnect was not confirmed", MessageSeverity.Error)) }
                }
                fetchGithub(token)
            }.onFailure { error -> report("GitHub disconnect failed", error) }
        }
    }

    // ---- Prompt-to-app builder -----------------------------------------------------------

    fun startAppBuild() {
        val token = _state.value.token ?: return
        val current = _state.value
        val prompt = current.appPrompt.trim()
        if (prompt.isBlank()) {
            _state.update { it.copy(message = UiMessage("Describe the app or website you want to build", MessageSeverity.Error)) }
            return
        }
        if (current.githubStatus?.connected != true) {
            _state.update {
                it.copy(
                    message = UiMessage("Connect GitHub first; the generated app is committed to your repository", MessageSeverity.Error),
                    selectedTab = TAB_GITHUB,
                )
            }
            refreshGithub()
            return
        }
        val appName = current.appNameInput.trim().ifBlank { "My App" }
        val packageName = current.packageNameInput.trim()
        val kind = current.appProjectKind
        val repoFullName = current.selectedProjectName
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true, message = null, appBuildError = null) }
            client.createAppBuildJob(token, prompt, appName, packageName, repoFullName, kind).onSuccess { job ->
                val isWeb = job.project.kind == "web"
                _state.update {
                    it.copy(
                        loading = false,
                        appTask = job.task,
                        appBuild = null,
                        appApk = null,
                        appProjectKind = job.project.kind,
                        appWebReady = false,
                        appBuildError = null,
                        appBuildPolling = true,
                        projectArchiveUrl = null,
                        selectedProjectName = job.project.repoFullName,
                        selectedBuildId = null,
                        selectedArtifactId = null,
                        apkDownloadUrl = null,
                        apkDownloadExpiresAt = null,
                        apkChecksum = null,
                        apkDeliveryMessage = null,
                        models = if (job.models.isNotEmpty()) job.models else it.models,
                        message = UiMessage(
                            if (isWeb) {
                                "Generating ${job.appName}. The cloud worker commits the web project and prepares a ZIP; you can close the app."
                            } else {
                                "Building ${job.appName}. Generation and the cloud build run on the server; you can close the app."
                            },
                            MessageSeverity.Info,
                        ),
                    )
                }
                fetchFiles(token)
                fetchBuilds(token)
                fetchGithub(token)
                pollAppBuild(token, job.task.id)
            }.onFailure { error ->
                _state.update { it.copy(loading = false) }
                report("Could not start the app build", error, retry = { startAppBuild() })
            }
        }
    }

    private fun pollAppBuild(token: String, taskId: String) {
        appPollJob?.cancel()
        appPollJob = viewModelScope.launch(Dispatchers.IO) {
            repeat(240) {
                val task = client.getTask(token, taskId).getOrElse { error ->
                    _state.update { it.copy(appBuildPolling = false, appBuildError = UserFacingErrors.describe(error, "Task status unavailable")) }
                    return@launch
                }
                _state.update { it.copy(appTask = task) }
                when (task.status) {
                    "failed", "cancelled" -> {
                        _state.update {
                            it.copy(
                                appBuildPolling = false,
                                appBuildError = task.lastError?.replace('_', ' ') ?: "The cloud task ${task.status}",
                            )
                        }
                        return@launch
                    }
                    "succeeded" -> {
                        val buildId = task.buildId ?: buildIdFromResult(task.result)
                        if (buildId == null) {
                            if (taskResultKind(task.result) == "web") {
                                _state.update {
                                    it.copy(
                                        appBuildPolling = false,
                                        appWebReady = true,
                                        appBuildError = null,
                                        message = UiMessage("Web project ready. Download the ZIP to inspect or publish it.", MessageSeverity.Success),
                                    )
                                }
                            } else {
                                _state.update { it.copy(appBuildPolling = false, appBuildError = "The task completed without a cloud build") }
                            }
                        } else {
                            watchAppBuild(token, buildId)
                        }
                        return@launch
                    }
                }
                delay(5_000)
            }
            _state.update {
                it.copy(appBuildPolling = false, appBuildError = "The build is still running; reopen this screen to continue monitoring")
            }
        }
    }

    private suspend fun watchAppBuild(token: String, buildId: String) {
        repeat(240) {
            val build = client.refreshBuild(token, buildId).getOrElse { error ->
                _state.update { it.copy(appBuildPolling = false, appBuildError = UserFacingErrors.describe(error, "Build status unavailable")) }
                return
            }
            _state.update {
                it.copy(
                    appBuild = build,
                    selectedBuildId = build.id,
                    appBuildPolling = build.status != "completed",
                    appBuildError = if (build.status == "completed" && build.conclusion != "success") {
                        build.error?.replace('_', ' ') ?: "The cloud build failed"
                    } else null,
                )
            }
            fetchBuilds(token)
            if (build.status == "completed") {
                if (build.conclusion == "success") loadAutoApk(token, buildId) else _state.update { it.copy(appBuildPolling = false) }
                return
            }
            delay(5_000)
        }
        _state.update { it.copy(appBuildPolling = false, appBuildError = "The cloud build is still running; refresh to continue monitoring") }
    }

    private fun loadAutoApk(token: String, buildId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            var lastError: Throwable? = null
            repeat(6) { attempt ->
                val result = client.autoApk(token, buildId)
                if (result.isSuccess) {
                    val apk = result.getOrThrow()
                    _state.update {
                        it.copy(
                            appApk = apk,
                            apkDownloadUrl = apk.downloadUrl,
                            apkDownloadExpiresAt = apk.expiresAt,
                            selectedArtifactId = apk.artifactId,
                            apkChecksum = ApkChecksum(
                                buildId = apk.buildId,
                                runId = apk.runId,
                                artifactId = apk.artifactId,
                                filename = apk.filename,
                                sizeInBytes = apk.sizeInBytes,
                                sha256 = apk.sha256,
                            ),
                            appBuildPolling = false,
                            appBuildError = null,
                            message = UiMessage("APK ready: ${apk.filename}", MessageSeverity.Success),
                        )
                    }
                    return@launch
                }
                lastError = result.exceptionOrNull()
                if (attempt < 5) delay(5_000)
            }
            _state.update {
                it.copy(
                    appBuildPolling = false,
                    appBuildError = UserFacingErrors.describe(lastError, "The build succeeded but the APK artifact is not ready yet"),
                )
            }
        }
    }

    private fun resumeAppBuild(token: String) {
        val latest = _state.value.tasks.firstOrNull { it.kind == "build_app" } ?: return
        _state.update { it.copy(appTask = latest) }
        when (latest.status) {
            "queued", "running" -> {
                _state.update { it.copy(appBuildPolling = true) }
                pollAppBuild(token, latest.id)
            }
            "succeeded" -> {
                val buildId = latest.buildId ?: buildIdFromResult(latest.result)
                if (buildId != null) {
                    _state.update { it.copy(appBuildPolling = true) }
                    appPollJob?.cancel()
                    appPollJob = viewModelScope.launch(Dispatchers.IO) { watchAppBuild(token, buildId) }
                } else if (taskResultKind(latest.result) == "web") {
                    _state.update { it.copy(appBuildPolling = false, appWebReady = true, appBuildError = null) }
                }
            }
            "failed", "cancelled" -> _state.update {
                it.copy(appBuildError = latest.lastError?.replace('_', ' ') ?: "The cloud task ${latest.status}", appBuildPolling = false)
            }
        }
    }

    private fun buildIdFromResult(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching { org.json.JSONObject(raw).optString("buildId").takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun taskResultKind(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            org.json.JSONObject(raw).optString("projectKind").takeIf { it.isNotBlank() }
                ?: if (org.json.JSONObject(raw).optBoolean("webProject")) "web" else null
        }.getOrNull()
    }

    fun openAppApk() {
        val apk = _state.value.appApk ?: run {
            _state.update { it.copy(appBuildError = "The APK is not ready yet") }
            return
        }
        if (!client.isSecureUrl(apk.downloadUrl)) {
            _state.update { it.copy(appBuildError = "Refusing to open a non-HTTPS APK link") }
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(apk.downloadUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        }.onFailure {
            _state.update { it.copy(appBuildError = "No browser available to download the APK") }
        }
    }

    fun downloadApkForBuild(buildId: String) {
        val build = _state.value.builds.firstOrNull { it.id == buildId }
        _state.update {
            it.copy(
                selectedBuildId = buildId,
                appBuild = build,
                appApk = null,
                appBuildError = null,
                apkDownloadUrl = null,
                apkChecksum = null,
            )
        }
        if (build == null) {
            _state.update { it.copy(appBuildError = "Build not found") }
            return
        }
        if (build.status != "completed" || build.conclusion != "success") {
            _state.update { it.copy(appBuildError = "APK is available only after a successful build") }
            return
        }
        val token = _state.value.token ?: return
        loadAutoApk(token, buildId)
    }

    // ---- Files and commits ---------------------------------------------------------------

    fun refreshFiles() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchFiles(token) }
    }

    private suspend fun fetchFiles(token: String) {
        client.projectFiles(token).onSuccess { files -> _state.update { it.copy(files = files) } }
            .onFailure { error -> report("Project files unavailable", error, changeLoading = false) }
    }

    fun selectFile(path: String) {
        val file = _state.value.files.firstOrNull { it.path == path } ?: return
        _state.update { it.copy(selectedFilePath = path, fileDraft = file.content) }
    }

    fun saveSelectedFile() {
        val token = _state.value.token ?: return
        val path = _state.value.selectedFilePath
        if (path == null) {
            _state.update { it.copy(message = UiMessage("Select a file before saving", MessageSeverity.Error)) }
            return
        }
        val draft = _state.value.fileDraft
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.saveProjectFile(token, path, draft).onSuccess { file ->
                succeed("Saved ${file.path}")
                fetchFiles(token)
            }.onFailure { error -> report("File save failed", error, retry = { saveSelectedFile() }) }
            _state.update { it.copy(loading = false) }
        }
    }

    fun aiEditFiles() {
        val token = _state.value.token ?: return
        val instruction = _state.value.aiInstruction.trim()
        if (instruction.isBlank()) {
            _state.update { it.copy(message = UiMessage("Enter an AI instruction first", MessageSeverity.Error)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.aiEditFiles(token, instruction).onSuccess { result ->
                succeed("AI edited ${result.applied.size} file(s) with ${result.model}")
                fetchFiles(token)
            }.onFailure { error -> report("AI file edit failed", error, retry = { aiEditFiles() }) }
            _state.update { it.copy(loading = false) }
        }
    }

    fun commitProject() {
        val token = _state.value.token ?: return
        val message = _state.value.commitMessage
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.commitProject(token, message).onSuccess { result ->
                succeed("Commit ${result.commitId}: ${result.status}")
                fetchFiles(token)
                fetchCommits(token)
            }.onFailure { error -> report("Commit failed", error, retry = { commitProject() }) }
            _state.update { it.copy(loading = false) }
        }
    }

    fun downloadProjectArchive() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(projectArchiveLoading = true, projectArchiveUrl = null, appBuildError = null) }
            client.projectArchiveLink(token).onSuccess { link ->
                if (!client.isSecureUrl(link.url)) {
                    _state.update { it.copy(projectArchiveLoading = false, appBuildError = "Refusing to open a non-HTTPS project archive link") }
                    return@onSuccess
                }
                _state.update {
                    it.copy(
                        projectArchiveLoading = false,
                        projectArchiveUrl = link.url,
                        message = UiMessage("Project ZIP ready: ${link.filename}", MessageSeverity.Success),
                    )
                }
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                }.onFailure {
                    _state.update { it.copy(appBuildError = "No browser available to download the project ZIP") }
                }
            }.onFailure { error ->
                _state.update { it.copy(projectArchiveLoading = false) }
                report("Project ZIP failed", error, retry = { downloadProjectArchive() })
            }
        }
    }

    fun createProjectPullRequest() {
        val token = _state.value.token ?: return
        val title = _state.value.commitMessage.ifBlank { "Cloud OpenCode changes" }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(pullRequestLoading = true, pullRequestUrl = null) }
            client.createProjectPullRequest(
                token,
                title,
                "Changes generated by Cloud OpenCode Builder from the Android app.",
            ).onSuccess { result ->
                _state.update {
                    it.copy(
                        pullRequestLoading = false,
                        pullRequestUrl = result.pullRequest.url,
                        message = UiMessage("Pull request #${result.pullRequest.number} created on ${result.branch}", MessageSeverity.Success),
                    )
                }
                fetchFiles(token)
                fetchCommits(token)
            }.onFailure { error ->
                _state.update { it.copy(pullRequestLoading = false) }
                report("Pull request failed", error, retry = { createProjectPullRequest() })
            }
        }
    }

    fun refreshCommits() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchCommits(token) }
    }

    private suspend fun fetchCommits(token: String) {
        client.projectCommits(token).onSuccess { commits -> _state.update { it.copy(commits = commits) } }
            .onFailure { error -> report("Commit history unavailable", error, changeLoading = false) }
    }

    fun createBuildWorkflow() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.createBuildWorkflow(token).onSuccess {
                succeed("Build workflow saved")
                fetchFiles(token)
            }.onFailure { error -> report("Build workflow creation failed", error) }
        }
    }

    // ---- Builds and APK delivery ---------------------------------------------------------

    fun startBuild() {
        startBuildWith(_state.value.buildWorkflowPath, _state.value.buildRef)
    }

    private fun startBuildWith(workflowPath: String, ref: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.startBuild(token, workflowPath, ref).onSuccess { build ->
                _state.update {
                    it.copy(
                        selectedBuildId = build.id,
                        buildArtifacts = emptyList(),
                        selectedArtifactId = null,
                        apkArtifactIdInput = "",
                        apkDownloadUrl = null,
                        apkDownloadExpiresAt = null,
                        apkChecksum = null,
                        apkDeliveryMessage = "Build started; APK delivery becomes available when it succeeds",
                    )
                }
                succeed("Build started: ${build.id}")
                fetchBuilds(token)
                pollBuilds()
            }.onFailure { error ->
                report("Build start failed", error, retry = {
                    startBuildWith(workflowPath, ref)
                })
            }
            _state.update { it.copy(loading = false) }
        }
    }

    fun retryBuild(buildId: String) {
        val build = _state.value.builds.firstOrNull { it.id == buildId } ?: return
        startBuildWith(build.workflowPath, build.ref)
    }

    fun refreshBuilds() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchBuilds(token) }
    }

    private suspend fun fetchBuilds(token: String): List<ProjectBuild> {
        val result = client.builds(token)
        result.onSuccess { builds -> _state.update { it.copy(builds = builds) } }
            .onFailure { error -> report("Build list unavailable", error, changeLoading = false) }
        return result.getOrDefault(emptyList())
    }

    fun pollBuilds() {
        val token = _state.value.token ?: return
        buildPollJob?.cancel()
        buildPollJob = viewModelScope.launch(Dispatchers.IO) {
            repeat(60) { attempt ->
                val builds = fetchBuilds(token)
                if (builds.none { it.status == "queued" || it.status == "in_progress" }) {
                    if (attempt > 0) inform("Build polling finished")
                    return@launch
                }
                delay(5_000)
            }
            inform("Build is still running; refresh the build list to continue monitoring")
        }
    }

    fun refreshBuild(buildId: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.refreshBuild(token, buildId).onSuccess { build ->
                succeed("Build ${build.id}: ${build.status} ${build.conclusion ?: ""}")
                fetchBuilds(token)
            }.onFailure { error -> report("Build refresh failed", error, retry = { refreshBuild(buildId) }) }
        }
    }

    fun loadBuildLogs(buildId: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.buildLogs(token, buildId).onSuccess { logs ->
                val text = buildString {
                    if (logs.failedSteps.isNotEmpty()) {
                        append("Failed steps:\n")
                        append(logs.failedSteps.joinToString("\n") { "${it.job} / ${it.step}" })
                        append("\n\n")
                    }
                    append(
                        logs.jobs.joinToString("\n") { job ->
                            job.name + ": " + job.status + " " + (job.conclusion ?: "") +
                                job.steps.joinToString("", "\n  ", "") { step -> "\n  - ${step.name}: ${step.status} ${step.conclusion ?: ""}" }
                        },
                    )
                }
                _state.update { it.copy(buildLogs = text, buildLogSummary = logs) }
                succeed("Loaded logs for $buildId")
            }.onFailure { error -> report("Build logs unavailable", error, retry = { loadBuildLogs(buildId) }) }
        }
    }

    fun updateApkArtifactId(value: String) = _state.update { it.copy(apkArtifactIdInput = value) }

    fun selectBuildForDelivery(buildId: String) {
        val build = _state.value.builds.firstOrNull { it.id == buildId }
        _state.update {
            it.copy(
                selectedBuildId = buildId,
                buildArtifacts = emptyList(),
                selectedArtifactId = null,
                apkArtifactIdInput = "",
                apkDownloadUrl = null,
                apkDownloadExpiresAt = null,
                apkChecksum = null,
                apkDeliveryMessage = ApkDelivery.deliveryStatusMessage(build),
            )
        }
        if (ApkDelivery.buildReady(build)) refreshBuildArtifacts(buildId)
    }

    fun refreshBuildArtifacts(requestedBuildId: String? = null) {
        val buildId = requestedBuildId ?: _state.value.selectedBuildId ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Select a successful build first") }
            return
        }
        val build = _state.value.builds.firstOrNull { it.id == buildId }
        if (build != null && !ApkDelivery.buildReady(build)) {
            _state.update { it.copy(apkDeliveryMessage = ApkDelivery.deliveryStatusMessage(build)) }
            return
        }
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(apkDeliveryLoading = true, apkDeliveryMessage = null) }
            client.buildArtifacts(token, buildId).onSuccess { artifacts ->
                val preferred = ApkDelivery.preferredArtifact(artifacts)
                _state.update {
                    it.copy(
                        buildArtifacts = artifacts,
                        selectedArtifactId = preferred?.id,
                        apkArtifactIdInput = preferred?.id?.toString() ?: "",
                        apkDeliveryLoading = false,
                        apkDeliveryMessage = when {
                            artifacts.isEmpty() -> "No artifacts available for this build"
                            artifacts.all { artifact -> artifact.expired } -> "All artifacts expired; start a new build"
                            else -> "Loaded ${artifacts.size} artifact(s); selected ${preferred?.name ?: "none"}"
                        },
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        apkDeliveryLoading = false,
                        apkDeliveryMessage = UserFacingErrors.describe(error, "Unable to load build artifacts"),
                    )
                }
            }
        }
    }

    fun selectArtifact(artifactId: Long) {
        val artifact = _state.value.buildArtifacts.firstOrNull { it.id == artifactId }
        if (artifact?.expired == true) {
            _state.update { it.copy(apkDeliveryMessage = "That artifact expired; choose a current one") }
            return
        }
        _state.update { it.copy(selectedArtifactId = artifactId, apkArtifactIdInput = artifactId.toString()) }
    }

    private fun selectedNonExpiredArtifact(): BuildArtifact? {
        val artifactId = _state.value.apkArtifactIdInput.toLongOrNull() ?: _state.value.selectedArtifactId ?: return null
        val artifact = _state.value.buildArtifacts.firstOrNull { it.id == artifactId }
        return if (artifact == null || artifact.expired) null else artifact
    }

    fun createApkDownloadLink() {
        val token = _state.value.token ?: return
        val buildId = _state.value.selectedBuildId ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Select a build first") }
            return
        }
        val build = _state.value.builds.firstOrNull { it.id == buildId }
        if (!ApkDelivery.buildReady(build)) {
            _state.update { it.copy(apkDeliveryMessage = ApkDelivery.deliveryStatusMessage(build)) }
            return
        }
        val artifact = selectedNonExpiredArtifact() ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Choose a current, non-expired artifact") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(apkDeliveryLoading = true, apkDeliveryMessage = null) }
            client.apkDownloadLink(token, buildId, artifact.id).onSuccess { link: ApkDownloadLink ->
                _state.update {
                    it.copy(
                        apkDownloadUrl = link.url,
                        apkDownloadExpiresAt = link.expiresAt,
                        apkDeliveryLoading = false,
                        apkDeliveryMessage = "Download link created for ${artifact.name}",
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        apkDeliveryLoading = false,
                        apkDeliveryMessage = UserFacingErrors.describe(error, "Download link unavailable for this build/artifact"),
                    )
                }
            }
        }
    }

    fun loadApkChecksum() {
        val token = _state.value.token ?: return
        val buildId = _state.value.selectedBuildId ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Select a build first") }
            return
        }
        val build = _state.value.builds.firstOrNull { it.id == buildId }
        if (!ApkDelivery.buildReady(build)) {
            _state.update { it.copy(apkDeliveryMessage = ApkDelivery.deliveryStatusMessage(build)) }
            return
        }
        val artifact = selectedNonExpiredArtifact() ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Choose a current, non-expired artifact") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(apkDeliveryLoading = true, apkDeliveryMessage = null) }
            client.apkChecksum(token, buildId, artifact.id).onSuccess { checksum ->
                _state.update {
                    it.copy(apkChecksum = checksum, apkDeliveryLoading = false, apkDeliveryMessage = "APK checksum loaded")
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(apkDeliveryLoading = false, apkDeliveryMessage = UserFacingErrors.describe(error, "APK checksum unavailable"))
                }
            }
        }
    }

    fun openApkDownload() {
        val url = _state.value.apkDownloadUrl ?: run {
            _state.update { it.copy(apkDeliveryMessage = "Create a download link first") }
            return
        }
        if (!client.isSecureUrl(url)) {
            _state.update { it.copy(apkDeliveryMessage = "Refusing to open a URL that is not an allowed HTTPS download link") }
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        }.onFailure {
            _state.update { it.copy(apkDeliveryMessage = "No browser available to open the APK download link") }
        }
    }

    // ---- Tasks and images ----------------------------------------------------------------

    fun refreshTasks() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchTasks(token) }
    }

    private suspend fun fetchTasks(token: String) {
        client.listTasks(token).onSuccess { tasks -> _state.update { it.copy(tasks = tasks) } }
            .onFailure { error -> report("Task list unavailable", error, changeLoading = false) }
    }

    fun createTask() {
        val token = _state.value.token ?: return
        val description = _state.value.newTaskDescription.trim()
        if (description.isBlank()) {
            _state.update { it.copy(message = UiMessage("Enter a task description first", MessageSeverity.Error)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            client.createTask(token, description).onSuccess { task ->
                succeed("Task created: ${task.id}")
                fetchTasks(token)
            }.onFailure { error -> report("Task creation failed", error) }
        }
    }

    fun updateTask(taskId: String, status: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.updateTask(token, taskId, status).onSuccess {
                succeed("Task $taskId set to $status")
                fetchTasks(token)
            }.onFailure { error -> report("Task update failed", error) }
        }
    }

    fun cancelTask(taskId: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.cancelTask(token, taskId).onSuccess {
                succeed("Task $taskId cancelled")
                fetchTasks(token)
            }.onFailure { error -> report("Task cancellation failed", error) }
        }
    }

    fun retryTask(taskId: String) {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) {
            client.retryTask(token, taskId).onSuccess {
                succeed("Task $taskId requeued")
                fetchTasks(token)
            }.onFailure { error -> report("Task retry failed", error) }
        }
    }

    fun generateImage() {
        val token = _state.value.token ?: return
        val prompt = _state.value.imagePrompt.trim()
        if (prompt.isBlank()) {
            _state.update { it.copy(message = UiMessage("Enter an image prompt first", MessageSeverity.Error)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loading = true) }
            client.generateImage(token, prompt, 512).onSuccess { image ->
                succeed("Generated image ${image.id}")
                fetchImages(token)
            }.onFailure { error -> report("Image generation failed", error) }
            _state.update { it.copy(loading = false) }
        }
    }

    fun refreshImages() {
        val token = _state.value.token ?: return
        viewModelScope.launch(Dispatchers.IO) { fetchImages(token) }
    }

    private suspend fun fetchImages(token: String) {
        client.listImages(token).onSuccess { images -> _state.update { it.copy(images = images) } }
            .onFailure { error -> report("Image list unavailable", error, changeLoading = false) }
    }

    fun openImage(imageId: String) {
        val image = _state.value.images.firstOrNull { it.id == imageId } ?: return
        if (!client.isSecureUrl(image.contentUrl)) {
            _state.update { it.copy(message = UiMessage("Image URL is not an allowed HTTPS URL", MessageSeverity.Error)) }
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(image.contentUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        }.onFailure {
            _state.update { it.copy(message = UiMessage("No browser available to open the image", MessageSeverity.Error)) }
        }
    }

    override fun onCleared() {
        buildPollJob?.cancel()
        appPollJob?.cancel()
        streamHandle?.cancel()
        streamHandle = null
        super.onCleared()
    }

    private companion object {
        const val TAG = "CloudOpenCode"
        const val TAB_COUNT = 12
        const val TAB_CHAT = 0
        const val TAB_APP = 1
        const val TAB_CODE = 2
        const val TAB_GITHUB = 3
        const val TAB_BUILDS = 4
        const val TAB_APK = 5
        const val TAB_PROJECTS = 6
        const val TAB_TASKS = 7
        const val TAB_IMAGES = 8
        const val TAB_SETTINGS = 9
        const val TAB_HELP = 10
        const val TAB_SEARCH = 11
    }
}
