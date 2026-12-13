package com.sikorokoro44.cloudopencode.data.network

import com.sikorokoro44.cloudopencode.BuildConfig
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

interface CloudApiClient {
    fun baseUrl(): String
    fun allowedHosts(): Set<String>
    fun isSecureUrl(url: String): Boolean
    fun health(): Result<Unit>
    fun models(): Result<List<String>>
    fun configReadiness(token: String): Result<ConfigReadiness>
    fun me(token: String): Result<CloudUser>
    fun register(email: String, password: String): Result<CloudToken>
    fun login(email: String, password: String): Result<CloudToken>
    fun logout(token: String): Result<Unit>
    fun history(token: String, sessionKey: String): Result<List<ChatMessageDto>>
    fun sendChat(token: String, sessionKey: String, content: String, webSearch: Boolean = false): Result<CloudChatResponse>
    fun listConversations(token: String, query: String = ""): Result<List<ConversationSummaryDto>>
    fun createConversation(token: String, title: String? = null, projectId: String? = null, model: String? = null, customInstructions: String? = null): Result<ConversationSummaryDto>
    fun getConversation(token: String, conversationId: String): Result<ConversationDto>
    fun updateConversation(token: String, conversationId: String, title: String? = null, model: String? = null, customInstructions: String? = null, projectId: String? = null, pinned: Boolean? = null): Result<ConversationSummaryDto>
    fun deleteConversation(token: String, conversationId: String): Result<Unit>
    fun exportConversation(token: String, conversationId: String, format: String = "markdown"): Result<String>
    fun getSettings(token: String): Result<UserSettingsDto>
    fun saveSettings(token: String, defaultModel: String? = null, customInstructions: String? = null, theme: String? = null, webSearch: Boolean = false): Result<UserSettingsDto>
    fun streamChat(
        token: String,
        conversationId: String?,
        content: String,
        webSearch: Boolean,
        model: String?,
        customInstructions: String?,
        attachments: List<ChatAttachmentDto>,
        projectId: String?,
        onEvent: (ChatStreamEvent) -> Unit,
    ): Result<ChatStreamHandle>
    fun stopChat(token: String, requestId: String): Result<Boolean>
    fun regenerate(token: String, conversationId: String, model: String?, customInstructions: String?, webSearch: Boolean): Result<CloudChatResponse>
    fun editMessage(token: String, conversationId: String, messageId: Long, content: String, model: String?, customInstructions: String?): Result<CloudChatResponse>
    fun listProjects(token: String): Result<List<GithubProject>>
    fun githubOAuthStart(token: String): Result<GithubOAuthStart>
    fun createAppBuildJob(token: String, prompt: String, appName: String, packageName: String, repoFullName: String? = null, kind: String = "android"): Result<AppBuildJob>
    fun getTask(token: String, taskId: String): Result<CloudTask>
    fun githubStatus(token: String): Result<GithubStatus>
    fun githubDisconnect(token: String): Result<GithubDisconnectResult>
    fun githubRepositories(token: String): Result<List<GithubRepository>>
    fun createGithubRepository(token: String, name: String, description: String): Result<GithubRepository>
    fun selectGithubProject(token: String, repoFullName: String): Result<GithubProject>
    fun selectedGithubProject(token: String): Result<GithubProject?>
    fun projectFiles(token: String): Result<List<ProjectFile>>
    fun projectFile(token: String, path: String): Result<ProjectFile>
    fun saveProjectFile(token: String, path: String, content: String): Result<ProjectFile>
    fun aiEditFiles(token: String, instruction: String): Result<AiFilePlanResult>
    fun commitProject(token: String, message: String): Result<ProjectCommitResult>
    fun projectArchiveLink(token: String): Result<ProjectArchiveLink>
    fun createProjectPullRequest(token: String, title: String, body: String): Result<ProjectPullRequestResult>
    fun projectCommits(token: String): Result<List<ProjectCommit>>
    fun createBuildWorkflow(token: String): Result<ProjectFile>
    fun startBuild(token: String, workflowPath: String, ref: String): Result<ProjectBuild>
    fun builds(token: String): Result<List<ProjectBuild>>
    fun build(token: String, buildId: String): Result<ProjectBuild>
    fun refreshBuild(token: String, buildId: String): Result<ProjectBuild>
    fun buildLogs(token: String, buildId: String): Result<BuildLogSummary>
    fun buildArtifacts(token: String, buildId: String): Result<List<BuildArtifact>>
    fun apkDownloadLink(token: String, buildId: String, artifactId: Long): Result<ApkDownloadLink>
    fun autoApk(token: String, buildId: String): Result<AutoApkDelivery>
    fun apkChecksum(token: String, buildId: String, artifactId: Long): Result<ApkChecksum>
    fun addLauncherIcon(token: String): Result<List<String>>
    fun signedReleaseWorkflow(token: String): Result<ReleaseTemplate>
    fun uploadImage(token: String, filename: String, mimeType: String, dataBase64: String, projectId: String? = null): Result<CloudImage>
    fun listImages(token: String, projectId: String? = null): Result<List<CloudImage>>
    fun analyzeImage(token: String, imageId: String, prompt: String): Result<ImageAnalysisResult>
    fun generateImage(token: String, prompt: String, size: Int = 1024, projectId: String? = null): Result<CloudImage>
    fun webSearch(token: String, query: String, limit: Int = 5): Result<WebSearchResponse>
    fun createTask(token: String, description: String, projectId: String? = null): Result<CloudTask>
    fun listTasks(token: String, projectId: String? = null): Result<List<CloudTask>>
    fun updateTask(token: String, taskId: String, status: String): Result<CloudTask>
    fun cancelTask(token: String, taskId: String): Result<CloudTask>
    fun retryTask(token: String, taskId: String): Result<CloudTask>
}

class CloudApiClientImpl(
    private val configuredBaseUrl: String = BuildConfig.CLOUD_BASE_URL,
    private val configuredAllowedHosts: Set<String> = emptySet(),
) : CloudApiClient {
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build()

    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    override fun baseUrl(): String = configuredBaseUrl

    override fun health(): Result<Unit> = runCatching {
        request("GET", "/health", null, null)
        Unit
    }

    override fun models(): Result<List<String>> = runCatching {
        val response = request("GET", "/api/models", null, null)
        stringArray(response.optJSONArray("models"))
    }

    override fun configReadiness(token: String): Result<ConfigReadiness> = runCatching {
        val response = request("GET", "/api/config/readiness", token, null).optJSONObject("readiness")
            ?: throw CloudApiError.Network("readiness response missing")
        val github = response.optJSONObject("githubOAuth") ?: throw CloudApiError.Network("readiness github section missing")
        val cloud = response.optJSONObject("cloudBackend") ?: throw CloudApiError.Network("readiness cloud section missing")
        ConfigReadiness(
            githubOAuth = GithubReadiness(
                configured = github.optBoolean("configured"),
                clientIdSet = github.optBoolean("clientIdSet"),
                clientSecretSet = github.optBoolean("clientSecretSet"),
                redirectUriHttps = github.optBoolean("redirectUriHttps"),
                encryptionKeyValid = github.optBoolean("encryptionKeyValid"),
                appCallbackSet = github.optBoolean("appCallbackSet"),
                scopes = github.optString("scopes"),
            ),
            cloudBackend = CloudReadiness(
                baseUrlSet = cloud.optBoolean("baseUrlSet"),
                baseUrlHttps = cloud.optBoolean("baseUrlHttps"),
                openRouterKeySet = cloud.optBoolean("openRouterKeySet"),
                openCodeKeySet = cloud.optBoolean("openCodeKeySet"),
            ),
            requiredActionsSecrets = stringArray(response.optJSONArray("requiredActionsSecrets")),
            manualChecks = stringArray(response.optJSONArray("manualChecks")),
            blockers = stringArray(response.optJSONArray("blockers")),
            readyForLiveOAuth = response.optBoolean("readyForLiveOAuth"),
            readyForLiveAiEditing = response.optBoolean("readyForLiveAiEditing"),
            readyForLiveBuilds = response.optBoolean("readyForLiveBuilds"),
        )
    }

    override fun me(token: String): Result<CloudUser> = runCatching {
        val user = request("GET", "/api/auth/me", token, null).optJSONObject("user")
            ?: throw CloudApiError.Network("account response missing")
        CloudUser(id = user.optString("id"), email = user.optString("email"))
    }

    override fun allowedHosts(): Set<String> = configuredAllowedHosts

    override fun isSecureUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
        return configuredAllowedHosts.isEmpty() || configuredAllowedHosts.contains(host)
    }

    override fun register(email: String, password: String): Result<CloudToken> = runCatching {
        val body = JSONObject().put("email", email).put("password", password)
        val response = request("POST", "/api/auth/register", null, body)
        val token = response.optString("token")
        if (token.isBlank()) throw CloudApiError.Network("Registration response did not contain a session token")
        CloudToken(token)
    }

    override fun login(email: String, password: String): Result<CloudToken> = runCatching {
        val body = JSONObject().put("email", email).put("password", password)
        val response = request("POST", "/api/auth/login", null, body)
        val token = response.optString("token")
        if (token.isBlank()) throw CloudApiError.Network("Login response did not contain a session token")
        CloudToken(token)
    }

    override fun logout(token: String): Result<Unit> {
        return runCatching {
            request("POST", "/api/auth/logout", token, null)
            Unit
        }
    }

    override fun history(token: String, sessionKey: String): Result<List<ChatMessageDto>> {
        return runCatching {
            val response = request("GET", "/api/chat/history?sessionKey=${java.net.URLEncoder.encode(sessionKey, "UTF-8")}", token, null)
            val array = response.optJSONArray("history") ?: throw CloudApiError.Network("history failed")
            val messages = ArrayList<ChatMessageDto>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                messages.add(
                    ChatMessageDto(
                        id = item.optLong("id"),
                        userId = item.optString("userId"),
                        sessionKey = item.optString("sessionKey"),
                        role = item.optString("role"),
                        content = item.optString("content"),
                        model = if (item.isNull("model")) null else item.optString("model"),
                        createdAt = item.optLong("createdAt"),
                        updatedAt = item.optLong("updatedAt"),
                    ),
                )
            }
            messages
        }
    }

    override fun listConversations(token: String, query: String): Result<List<ConversationSummaryDto>> = runCatching {
        val suffix = if (query.isBlank()) "" else "?q=${java.net.URLEncoder.encode(query, "UTF-8")}"
        val response = request("GET", "/api/conversations$suffix", token, null)
        val array = response.optJSONArray("conversations") ?: throw CloudApiError.Network("conversation list failed")
        val conversations = ArrayList<ConversationSummaryDto>()
        for (index in 0 until array.length()) {
            array.optJSONObject(index)?.let { conversations.add(conversationSummaryFromJson(it)) }
        }
        conversations
    }

    override fun createConversation(
        token: String,
        title: String?,
        projectId: String?,
        model: String?,
        customInstructions: String?,
    ): Result<ConversationSummaryDto> = runCatching {
        val body = JSONObject()
        if (title != null) body.put("title", title)
        if (projectId != null) body.put("projectId", projectId)
        if (model != null) body.put("model", model)
        if (customInstructions != null) body.put("customInstructions", customInstructions)
        val response = request("POST", "/api/conversations", token, body)
        response.optJSONObject("conversation")?.let(::conversationSummaryFromJson)
            ?: throw CloudApiError.Network("conversation creation failed")
    }

    override fun getConversation(token: String, conversationId: String): Result<ConversationDto> = runCatching {
        val encoded = java.net.URLEncoder.encode(conversationId, "UTF-8")
        val response = request("GET", "/api/conversations/$encoded", token, null)
        response.optJSONObject("conversation")?.let(::conversationFromJson)
            ?: throw CloudApiError.Network("conversation lookup failed")
    }

    override fun updateConversation(
        token: String,
        conversationId: String,
        title: String?,
        model: String?,
        customInstructions: String?,
        projectId: String?,
        pinned: Boolean?,
    ): Result<ConversationSummaryDto> = runCatching {
        val encoded = java.net.URLEncoder.encode(conversationId, "UTF-8")
        val body = JSONObject()
        if (title != null) body.put("title", title)
        if (model != null) body.put("model", model)
        if (customInstructions != null) body.put("customInstructions", customInstructions)
        if (projectId != null) body.put("projectId", projectId)
        if (pinned != null) body.put("pinned", pinned)
        val response = request("PATCH", "/api/conversations/$encoded", token, body)
        response.optJSONObject("conversation")?.let(::conversationSummaryFromJson)
            ?: throw CloudApiError.Network("conversation update failed")
    }

    override fun deleteConversation(token: String, conversationId: String): Result<Unit> = runCatching {
        val encoded = java.net.URLEncoder.encode(conversationId, "UTF-8")
        request("DELETE", "/api/conversations/$encoded", token, null)
        Unit
    }

    override fun exportConversation(token: String, conversationId: String, format: String): Result<String> = runCatching {
        val encoded = java.net.URLEncoder.encode(conversationId, "UTF-8")
        requestText("GET", "/api/conversations/$encoded/export?format=${java.net.URLEncoder.encode(format, "UTF-8")}", token)
    }

    override fun getSettings(token: String): Result<UserSettingsDto> = runCatching {
        val response = request("GET", "/api/settings", token, null)
        response.optJSONObject("settings")?.let(::settingsFromJson)
            ?: throw CloudApiError.Network("settings response missing")
    }

    override fun saveSettings(
        token: String,
        defaultModel: String?,
        customInstructions: String?,
        theme: String?,
        webSearch: Boolean,
    ): Result<UserSettingsDto> = runCatching {
        val body = JSONObject().put("webSearch", webSearch)
        if (defaultModel != null) body.put("defaultModel", defaultModel)
        if (customInstructions != null) body.put("customInstructions", customInstructions)
        if (theme != null) body.put("theme", theme)
        val response = request("PUT", "/api/settings", token, body)
        response.optJSONObject("settings")?.let(::settingsFromJson)
            ?: throw CloudApiError.Network("settings save failed")
    }

    override fun streamChat(
        token: String,
        conversationId: String?,
        content: String,
        webSearch: Boolean,
        model: String?,
        customInstructions: String?,
        attachments: List<ChatAttachmentDto>,
        projectId: String?,
        onEvent: (ChatStreamEvent) -> Unit,
    ): Result<ChatStreamHandle> = runCatching {
        if (!isSecureUrl(configuredBaseUrl)) throw CloudApiError.Network("backend URL must be an allowed HTTPS URL")
        val body = JSONObject()
            .put("content", content)
            .put("webSearch", webSearch)
        if (!conversationId.isNullOrBlank()) body.put("conversationId", conversationId)
        if (!model.isNullOrBlank()) body.put("model", model)
        if (!customInstructions.isNullOrBlank()) body.put("customInstructions", customInstructions)
        if (!projectId.isNullOrBlank()) body.put("projectId", projectId)
        if (attachments.isNotEmpty()) {
            val array = org.json.JSONArray()
            for (attachment in attachments) {
                array.put(JSONObject().apply {
                    put("name", attachment.name)
                    attachment.type?.let { put("type", it) }
                    attachment.content?.let { put("content", it) }
                    attachment.imageId?.let { put("imageId", it) }
                    attachment.analysis?.let { put("analysis", it) }
                })
            }
            body.put("attachments", array)
        }
        val request = Request.Builder()
            .url(configuredBaseUrl.trimEnd('/') + "/api/chat/stream")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "text/event-stream")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val call = streamClient.newCall(request)
        val handle = ChatStreamHandle(call)
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                if (!handle.cancelled) {
                    onEvent(ChatStreamEvent("error", message = "The connection to the backend was interrupted. Check your network and retry."))
                }
            }

            override fun onResponse(call: okhttp3.Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        val text = it.body?.string().orEmpty()
                        val error = runCatching { JSONObject(text).optString("error") }.getOrNull().orEmpty()
                        onEvent(ChatStreamEvent("error", error = error.ifBlank { "chat_failed" }, message = "The backend rejected the chat request."))
                        return
                    }
                    parseEventStream(it, handle, onEvent)
                }
            }
        })
        handle
    }

    override fun stopChat(token: String, requestId: String): Result<Boolean> = runCatching {
        val response = request("POST", "/api/chat/stop", token, JSONObject().put("requestId", requestId))
        response.optBoolean("stopped")
    }

    override fun regenerate(
        token: String,
        conversationId: String,
        model: String?,
        customInstructions: String?,
        webSearch: Boolean,
    ): Result<CloudChatResponse> = runCatching {
        val body = JSONObject().put("conversationId", conversationId).put("webSearch", webSearch)
        if (!model.isNullOrBlank()) body.put("model", model)
        if (!customInstructions.isNullOrBlank()) body.put("customInstructions", customInstructions)
        val response = request("POST", "/api/chat/regenerate", token, body)
        chatResponseFromJson(response)
    }

    override fun editMessage(
        token: String,
        conversationId: String,
        messageId: Long,
        content: String,
        model: String?,
        customInstructions: String?,
    ): Result<CloudChatResponse> = runCatching {
        val body = JSONObject().put("conversationId", conversationId).put("content", content)
        if (!model.isNullOrBlank()) body.put("model", model)
        if (!customInstructions.isNullOrBlank()) body.put("customInstructions", customInstructions)
        val response = request("POST", "/api/chat/messages/$messageId/edit", token, body)
        chatResponseFromJson(response)
    }

    override fun listProjects(token: String): Result<List<GithubProject>> = runCatching {
        val response = request("GET", "/api/projects", token, null)
        val array = response.optJSONArray("projects") ?: throw CloudApiError.Network("project list failed")
        val projects = ArrayList<GithubProject>()
        for (index in 0 until array.length()) {
            array.optJSONObject(index)?.let { projects.add(projectFromJson(it)) }
        }
        projects
    }

    override fun sendChat(token: String, sessionKey: String, content: String, webSearch: Boolean): Result<CloudChatResponse> {
        val body = JSONObject().put("sessionKey", sessionKey).put("content", content).put("webSearch", webSearch)
        return runCatching { request("POST", "/api/chat", token, body) }.map { raw ->
            val response = raw
            val userMessage = response.optJSONObject("userMessage")?.let(::messageFromJson)
                ?: throw CloudApiError.Network("chat failed")
            val assistantMessage = response.optJSONObject("assistantMessage")?.let(::messageFromJson)
                ?: throw CloudApiError.Network("chat failed")
            val aiObject = response.optJSONObject("ai")
            val ai = aiObject?.let {
                AiResultDto(
                    model = it.optString("model"),
                    content = it.optString("content"),
                    finishReason = it.optString("finishReason"),
                    attempts = ArrayList<AiAttemptDto>(),
                )
            }
            val webSearchObject = response.optJSONObject("webSearch")
            val webSearch = webSearchObject?.let { ws ->
                WebSearchResponse(
                    query = ws.optString("query"),
                    provider = ws.optString("provider"),
                    results = (ws.optJSONArray("results") ?: org.json.JSONArray()).let { array ->
                        val list = java.util.ArrayList<WebSearchResult>()
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            list.add(WebSearchResult(item.optString("title"), item.optString("url"), item.optString("snippet")))
                        }
                        list
                    },
                )
            }
            CloudChatResponse(userMessage, assistantMessage, ai, webSearch)
        }
    }

    override fun githubOAuthStart(token: String): Result<GithubOAuthStart> = runCatching {
        val response = request("GET", "/api/github/oauth/start", token, null)
        val url = response.optString("authorizationUrl")
        if (!url.startsWith("https://")) throw CloudApiError.Network("invalid OAuth URL")
        GithubOAuthStart(url, response.optInt("expiresIn"))
    }

    override fun githubStatus(token: String): Result<GithubStatus> = runCatching {
        val response = request("GET", "/api/github/status", token, null)
        GithubStatus(
            configured = response.optBoolean("configured"),
            connected = response.optBoolean("connected"),
            reconnectRequired = response.optBoolean("reconnectRequired"),
            login = if (response.isNull("login")) null else response.optString("login"),
            scopes = if (response.isNull("scopes")) null else response.optString("scopes"),
            connectedAt = if (response.isNull("connectedAt")) null else response.optLong("connectedAt"),
        )
    }

    override fun createAppBuildJob(token: String, prompt: String, appName: String, packageName: String, repoFullName: String?, kind: String): Result<AppBuildJob> = runCatching {
        val body = JSONObject()
            .put("prompt", prompt)
            .put("appName", appName)
            .put("packageName", packageName)
            .put("kind", if (kind == "web") "web" else "android")
        if (!repoFullName.isNullOrBlank()) body.put("repoFullName", repoFullName)
        val response = request("POST", "/api/app-builder/jobs", token, body)
        val projectJson = response.optJSONObject("project")
            ?: throw CloudApiError.Network("app build response missing project")
        val taskJson = response.optJSONObject("task")
            ?: throw CloudApiError.Network("app build response missing task")
        AppBuildJob(
            project = projectFromJson(projectJson),
            task = taskFromJson(taskJson),
            appName = response.optString("appName"),
            packageName = response.optString("packageName"),
            models = stringArray(response.optJSONArray("models")),
            automaticModelFallback = response.optBoolean("automaticModelFallback"),
        )
    }

    override fun getTask(token: String, taskId: String): Result<CloudTask> = runCatching {
        val encoded = java.net.URLEncoder.encode(taskId, "UTF-8")
        val response = request("GET", "/api/tasks/$encoded", token, null)
        response.optJSONObject("task")?.let(::taskFromJson)
            ?: throw CloudApiError.Network("task lookup failed")
    }

    override fun githubDisconnect(token: String): Result<GithubDisconnectResult> = runCatching {
        val response = request("DELETE", "/api/github", token, null)
        GithubDisconnectResult(
            disconnected = response.optBoolean("disconnected"),
            revoked = response.optBoolean("revoked"),
        )
    }

    override fun githubRepositories(token: String): Result<List<GithubRepository>> = runCatching {
        val response = request("GET", "/api/github/repositories", token, null)
        val array = response.optJSONArray("repositories") ?: throw CloudApiError.Network("repository list failed")
        val repositories = ArrayList<GithubRepository>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            repositories.add(repositoryFromJson(item))
        }
        repositories
    }

    override fun createGithubRepository(token: String, name: String, description: String): Result<GithubRepository> = runCatching {
        val body = JSONObject().put("name", name).put("description", description)
        val response = request("POST", "/api/github/repositories", token, body)
        response.optJSONObject("repository")?.let(::repositoryFromJson)
            ?: throw CloudApiError.Network("repository creation failed")
    }

    override fun selectGithubProject(token: String, repoFullName: String): Result<GithubProject> = runCatching {
        val body = JSONObject().put("repoFullName", repoFullName)
        val response = request("PUT", "/api/github/selection", token, body)
        response.optJSONObject("project")?.let(::projectFromJson)
            ?: throw CloudApiError.Network("project selection failed")
    }

    override fun selectedGithubProject(token: String): Result<GithubProject?> = runCatching {
        val response = request("GET", "/api/github/selection", token, null)
        if (response.isNull("project")) null else response.optJSONObject("project")?.let(::projectFromJson)
    }

    override fun projectFiles(token: String): Result<List<ProjectFile>> = runCatching {
        val response = request("GET", "/api/projects/files", token, null)
        val array = response.optJSONArray("files") ?: throw CloudApiError.Network("project files failed")
        val files = ArrayList<ProjectFile>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            files.add(fileFromJson(item))
        }
        files
    }

    override fun projectFile(token: String, path: String): Result<ProjectFile> = runCatching {
        val encoded = java.net.URLEncoder.encode(path, "UTF-8")
        val response = request("GET", "/api/projects/file?path=$encoded", token, null)
        response.optJSONObject("file")?.let(::fileFromJson)
            ?: throw CloudApiError.Network("project file failed")
    }

    override fun saveProjectFile(token: String, path: String, content: String): Result<ProjectFile> = runCatching {
        val body = JSONObject().put("path", path).put("content", content)
        val response = request("PUT", "/api/projects/files", token, body)
        response.optJSONObject("file")?.let(::fileFromJson)
            ?: throw CloudApiError.Network("project file save failed")
    }

    override fun aiEditFiles(token: String, instruction: String): Result<AiFilePlanResult> = runCatching {
        val body = JSONObject().put("instruction", instruction)
        val response = request("POST", "/api/projects/ai-files", token, body)
        val array = response.optJSONArray("applied") ?: throw CloudApiError.Network("AI file edit failed")
        val applied = ArrayList<String>()
        for (index in 0 until array.length()) applied.add(array.optString(index))
        AiFilePlanResult(response.optString("model"), applied)
    }

    override fun commitProject(token: String, message: String): Result<ProjectCommitResult> = runCatching {
        val body = JSONObject().put("message", message)
        val response = request("POST", "/api/projects/commit", token, body)
        val array = response.optJSONArray("files") ?: throw CloudApiError.Network("commit failed")
        val files = ArrayList<CommittedFile>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            files.add(CommittedFile(
                path = item.optString("path"),
                sha = item.optString("sha"),
                htmlUrl = item.optString("htmlUrl"),
            ))
        }
        ProjectCommitResult(response.optString("status"), response.optString("commitId"), files)
    }

    override fun projectArchiveLink(token: String): Result<ProjectArchiveLink> = runCatching {
        val response = request("POST", "/api/projects/archive/link", token, JSONObject())
        ProjectArchiveLink(
            url = response.optString("url"),
            downloadUrl = response.optString("downloadUrl"),
            filename = response.optString("filename"),
            expiresAt = response.optLong("expiresAt"),
            expiresIn = response.optLong("expiresIn"),
        )
    }

    override fun createProjectPullRequest(token: String, title: String, body: String): Result<ProjectPullRequestResult> = runCatching {
        val payload = JSONObject().put("title", title).put("body", body)
        val response = request("POST", "/api/projects/pull-request", token, payload)
        val pr = response.optJSONObject("pullRequest") ?: throw CloudApiError.Network("pull request response missing")
        val files = ArrayList<String>()
        val array = response.optJSONArray("files")
        if (array != null) {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.optString("path")?.takeIf { it.isNotBlank() }?.let(files::add)
            }
        }
        ProjectPullRequestResult(
            branch = response.optString("branch"),
            pullRequest = ProjectPullRequest(
                number = pr.optInt("number"),
                url = pr.optString("url"),
            ),
            files = files,
        )
    }

    override fun projectCommits(token: String): Result<List<ProjectCommit>> = runCatching {
        val response = request("GET", "/api/projects/commits", token, null)
        val array = response.optJSONArray("commits") ?: throw CloudApiError.Network("commit list failed")
        val commits = ArrayList<ProjectCommit>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            commits.add(ProjectCommit(
                id = item.optString("id"),
                status = item.optString("status"),
                commitSha = if (item.isNull("commitSha")) null else item.optString("commitSha"),
                message = item.optString("message"),
                error = if (item.isNull("error")) null else item.optString("error"),
                createdAt = item.optLong("createdAt"),
            ))
        }
        commits
    }

    override fun createBuildWorkflow(token: String): Result<ProjectFile> = runCatching {
        val response = request("POST", "/api/projects/build-workflow", token, JSONObject())
        response.optJSONObject("file")?.let(::fileFromJson)
            ?: throw CloudApiError.Network("build workflow creation failed")
    }

    override fun startBuild(token: String, workflowPath: String, ref: String): Result<ProjectBuild> = runCatching {
        val body = JSONObject().put("workflowPath", workflowPath).put("ref", ref)
        val response = request("POST", "/api/projects/builds", token, body)
        response.optJSONObject("build")?.let(::buildFromJson)
            ?: throw CloudApiError.Network("build dispatch failed")
    }

    override fun builds(token: String): Result<List<ProjectBuild>> = runCatching {
        val response = request("GET", "/api/projects/builds", token, null)
        val array = response.optJSONArray("builds") ?: throw CloudApiError.Network("build list failed")
        val result = ArrayList<ProjectBuild>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result.add(buildFromJson(item))
        }
        result
    }

    override fun build(token: String, buildId: String): Result<ProjectBuild> = runCatching {
        val encoded = java.net.URLEncoder.encode(buildId, "UTF-8")
        val response = request("GET", "/api/projects/build?buildId=$encoded", token, null)
        response.optJSONObject("build")?.let(::buildFromJson)
            ?: throw CloudApiError.Network("build lookup failed")
    }

    override fun refreshBuild(token: String, buildId: String): Result<ProjectBuild> = runCatching {
        val body = JSONObject().put("buildId", buildId)
        val response = request("POST", "/api/projects/build/refresh", token, body)
        response.optJSONObject("build")?.let(::buildFromJson)
            ?: throw CloudApiError.Network("build refresh failed")
    }

    override fun buildLogs(token: String, buildId: String): Result<BuildLogSummary> = runCatching {
        val encoded = java.net.URLEncoder.encode(buildId, "UTF-8")
        val response = request("GET", "/api/projects/build/logs?buildId=$encoded", token, null)
        val jobsArray = response.optJSONArray("jobs") ?: throw CloudApiError.Network("build logs failed")
        val jobs = ArrayList<BuildJob>()
        for (index in 0 until jobsArray.length()) {
            val item = jobsArray.optJSONObject(index) ?: continue
            val stepsArray = item.optJSONArray("steps")
            val steps = ArrayList<BuildJobStep>()
            if (stepsArray != null) {
                for (stepIndex in 0 until stepsArray.length()) {
                    val step = stepsArray.optJSONObject(stepIndex) ?: continue
                    steps.add(BuildJobStep(
                        name = step.optString("name"),
                        status = step.optString("status"),
                        conclusion = if (step.isNull("conclusion")) null else step.optString("conclusion"),
                    ))
                }
            }
            jobs.add(BuildJob(
                id = item.optLong("id"),
                name = item.optString("name"),
                status = item.optString("status"),
                conclusion = if (item.isNull("conclusion")) null else item.optString("conclusion"),
                steps = steps,
            ))
        }
        val failedArray = response.optJSONArray("failedSteps")
        val failedSteps = ArrayList<FailedStep>()
        if (failedArray != null) {
            for (index in 0 until failedArray.length()) {
                val item = failedArray.optJSONObject(index) ?: continue
                failedSteps.add(FailedStep(item.optString("job"), item.optString("step")))
            }
        }
        BuildLogSummary(
            buildId = response.optString("buildId"),
            runId = response.optLong("runId"),
            status = response.optString("status"),
            conclusion = if (response.isNull("conclusion")) null else response.optString("conclusion"),
            logsUrl = response.optString("logsUrl"),
            jobs = jobs,
            failedSteps = failedSteps,
        )
    }

    override fun buildArtifacts(token: String, buildId: String): Result<List<BuildArtifact>> = runCatching {
        val encoded = java.net.URLEncoder.encode(buildId, "UTF-8")
        val response = request("GET", "/api/projects/build/artifacts?buildId=$encoded", token, null)
        val array = response.optJSONArray("artifacts") ?: throw CloudApiError.Network("artifact list failed")
        val artifacts = ArrayList<BuildArtifact>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            artifacts.add(BuildArtifact(
                id = item.optLong("id"),
                name = item.optString("name"),
                sizeInBytes = item.optLong("sizeInBytes"),
                expired = item.optBoolean("expired"),
                createdAt = item.optLong("createdAt"),
                downloadUrl = item.optString("downloadUrl"),
                browserUrl = item.optString("browserUrl"),
            ))
        }
        artifacts
    }

    override fun apkDownloadLink(token: String, buildId: String, artifactId: Long): Result<ApkDownloadLink> = runCatching {
        val body = JSONObject().put("buildId", buildId).put("artifactId", artifactId)
        val response = request("POST", "/api/projects/build/artifact/link", token, body)
        ApkDownloadLink(
            url = response.optString("url"),
            downloadUrl = response.optString("downloadUrl"),
            expiresAt = response.optLong("expiresAt"),
            expiresIn = response.optLong("expiresIn"),
        )
    }

    override fun autoApk(token: String, buildId: String): Result<AutoApkDelivery> = runCatching {
        val encoded = java.net.URLEncoder.encode(buildId, "UTF-8")
        val response = request("GET", "/api/projects/build/apk?buildId=$encoded", token, null)
        AutoApkDelivery(
            buildId = response.optString("buildId"),
            runId = response.optLong("runId"),
            artifactId = response.optLong("artifactId"),
            artifactName = response.optString("artifactName"),
            filename = response.optString("filename"),
            sizeInBytes = response.optLong("sizeInBytes"),
            sha256 = response.optString("sha256"),
            downloadUrl = response.optString("downloadUrl"),
            expiresAt = response.optLong("expiresAt"),
            expiresIn = response.optLong("expiresIn"),
        )
    }

    override fun apkChecksum(token: String, buildId: String, artifactId: Long): Result<ApkChecksum> = runCatching {
        val encoded = java.net.URLEncoder.encode(buildId, "UTF-8")
        val response = request(
            "GET",
            "/api/projects/build/artifact/checksum?buildId=$encoded&artifactId=$artifactId",
            token,
            null,
        )
        ApkChecksum(
            buildId = response.optString("buildId"),
            runId = response.optLong("runId"),
            artifactId = response.optLong("artifactId"),
            filename = response.optString("filename"),
            sizeInBytes = response.optLong("sizeInBytes"),
            sha256 = response.optString("sha256"),
        )
    }

    override fun addLauncherIcon(token: String): Result<List<String>> = runCatching {
        val response = request("POST", "/api/projects/launcher-icon", token, JSONObject())
        val array = response.optJSONArray("files") ?: throw CloudApiError.Network("launcher icon failed")
        val files = ArrayList<String>()
        for (index in 0 until array.length()) files.add(array.optString(index))
        files
    }

    override fun signedReleaseWorkflow(token: String): Result<ReleaseTemplate> = runCatching {
        val response = request("POST", "/api/projects/signed-release-workflow", token, JSONObject())
        val file = response.optJSONObject("file")?.let(::fileFromJson)
            ?: throw CloudApiError.Network("signed release template failed")
        val array = response.optJSONArray("requiredSecrets")
        val secrets = ArrayList<String>()
        if (array != null) {
            for (index in 0 until array.length()) secrets.add(array.optString(index))
        }
        ReleaseTemplate(file, secrets, response.optString("note"))
    }

    override fun uploadImage(
        token: String,
        filename: String,
        mimeType: String,
        dataBase64: String,
        projectId: String?,
    ): Result<CloudImage> = runCatching {
        val body = JSONObject()
            .put("filename", filename)
            .put("mimeType", mimeType)
            .put("dataBase64", dataBase64)
        if (projectId != null) body.put("projectId", projectId)
        val response = request("POST", "/api/images", token, body)
        response.optJSONObject("image")?.let(::imageFromJson)
            ?: throw CloudApiError.Network("image upload failed")
    }

    override fun listImages(token: String, projectId: String?): Result<List<CloudImage>> = runCatching {
        val suffix = if (projectId != null) "?projectId=${java.net.URLEncoder.encode(projectId, "UTF-8")}" else ""
        val response = request("GET", "/api/images$suffix", token, null)
        val array = response.optJSONArray("images") ?: throw CloudApiError.Network("image list failed")
        val images = ArrayList<CloudImage>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            images.add(imageFromJson(item))
        }
        images
    }

    override fun analyzeImage(token: String, imageId: String, prompt: String): Result<ImageAnalysisResult> = runCatching {
        val encoded = java.net.URLEncoder.encode(imageId, "UTF-8")
        val body = JSONObject().put("prompt", prompt)
        val response = request("POST", "/api/images/$encoded/analyze", token, body)
        ImageAnalysisResult(
            imageId = response.optString("imageId"),
            model = response.optString("model"),
            content = response.optString("content"),
            prompt = response.optString("prompt"),
        )
    }

    override fun generateImage(token: String, prompt: String, size: Int, projectId: String?): Result<CloudImage> = runCatching {
        val body = JSONObject().put("prompt", prompt).put("size", size)
        if (projectId != null) body.put("projectId", projectId)
        val response = request("POST", "/api/images/generate", token, body)
        response.optJSONObject("image")?.let(::imageFromJson)
            ?: throw CloudApiError.Network("image generation failed")
    }

    override fun webSearch(token: String, query: String, limit: Int): Result<WebSearchResponse> = runCatching {
        val body = JSONObject().put("query", query).put("limit", limit)
        val response = request("POST", "/api/search", token, body)
        val array = response.optJSONArray("results") ?: throw CloudApiError.Network("web search failed")
        val results = ArrayList<WebSearchResult>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            results.add(WebSearchResult(
                title = item.optString("title"),
                url = item.optString("url"),
                snippet = item.optString("snippet"),
            ))
        }
        WebSearchResponse(response.optString("query"), response.optString("provider"), results)
    }

    override fun createTask(token: String, description: String, projectId: String?): Result<CloudTask> = runCatching {
        val body = JSONObject().put("description", description)
        if (projectId != null) body.put("projectId", projectId)
        val response = request("POST", "/api/tasks", token, body)
        response.optJSONObject("task")?.let(::taskFromJson)
            ?: throw CloudApiError.Network("task creation failed")
    }

    override fun listTasks(token: String, projectId: String?): Result<List<CloudTask>> = runCatching {
        val suffix = if (projectId != null) "?projectId=${java.net.URLEncoder.encode(projectId, "UTF-8")}" else ""
        val response = request("GET", "/api/tasks$suffix", token, null)
        val array = response.optJSONArray("tasks") ?: throw CloudApiError.Network("task list failed")
        val tasks = ArrayList<CloudTask>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            tasks.add(taskFromJson(item))
        }
        tasks
    }

    override fun updateTask(token: String, taskId: String, status: String): Result<CloudTask> = runCatching {
        val encoded = java.net.URLEncoder.encode(taskId, "UTF-8")
        val response = request("PATCH", "/api/tasks/$encoded", token, JSONObject().put("status", status))
        response.optJSONObject("task")?.let(::taskFromJson)
            ?: throw CloudApiError.Network("task update failed")
    }

    override fun cancelTask(token: String, taskId: String): Result<CloudTask> = runCatching {
        val encoded = java.net.URLEncoder.encode(taskId, "UTF-8")
        val response = request("DELETE", "/api/tasks/$encoded", token, null)
        response.optJSONObject("task")?.let(::taskFromJson)
            ?: throw CloudApiError.Network("task cancellation failed")
    }

    override fun retryTask(token: String, taskId: String): Result<CloudTask> = runCatching {
        val encoded = java.net.URLEncoder.encode(taskId, "UTF-8")
        val response = request("POST", "/api/tasks/$encoded/retry", token, null)
        response.optJSONObject("task")?.let(::taskFromJson)
            ?: throw CloudApiError.Network("task retry failed")
    }

    private fun conversationSummaryFromJson(json: JSONObject): ConversationSummaryDto = ConversationSummaryDto(
        id = json.optString("id"),
        title = json.optString("title", "New conversation"),
        projectId = if (json.isNull("projectId")) null else json.optString("projectId"),
        model = if (json.isNull("model")) null else json.optString("model"),
        customInstructions = if (json.isNull("customInstructions")) null else json.optString("customInstructions"),
        pinned = json.optBoolean("pinned"),
        messageCount = json.optInt("messageCount"),
        createdAt = json.optLong("createdAt"),
        updatedAt = json.optLong("updatedAt"),
        lastMessageAt = json.optLong("lastMessageAt"),
    )

    private fun conversationFromJson(json: JSONObject): ConversationDto {
        val messages = ArrayList<ChatMessageDto>()
        val array = json.optJSONArray("messages")
        if (array != null) {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { messages.add(messageFromJson(it)) }
            }
        }
        return ConversationDto(
            id = json.optString("id"),
            title = json.optString("title", "New conversation"),
            projectId = if (json.isNull("projectId")) null else json.optString("projectId"),
            model = if (json.isNull("model")) null else json.optString("model"),
            customInstructions = if (json.isNull("customInstructions")) null else json.optString("customInstructions"),
            pinned = json.optBoolean("pinned"),
            messageCount = json.optInt("messageCount", messages.size),
            createdAt = json.optLong("createdAt"),
            updatedAt = json.optLong("updatedAt"),
            lastMessageAt = json.optLong("lastMessageAt"),
            messages = messages,
        )
    }

    private fun settingsFromJson(json: JSONObject): UserSettingsDto = UserSettingsDto(
        userId = json.optString("userId"),
        defaultModel = if (json.isNull("defaultModel")) null else json.optString("defaultModel"),
        customInstructions = if (json.isNull("customInstructions")) null else json.optString("customInstructions"),
        theme = json.optString("theme", "dark"),
        webSearch = json.optBoolean("webSearch"),
        updatedAt = json.optLong("updatedAt"),
    )

    private fun attachmentFromJson(json: JSONObject): ChatAttachmentDto = ChatAttachmentDto(
        name = json.optString("name", "attachment"),
        type = if (json.isNull("type")) null else json.optString("type"),
        content = if (json.isNull("content")) null else json.optString("content"),
        imageId = if (json.isNull("imageId")) null else json.optString("imageId"),
        analysis = if (json.isNull("analysis")) null else json.optString("analysis"),
    )

    private fun webSearchFromJson(json: JSONObject): WebSearchResponse {
        val array = json.optJSONArray("results") ?: org.json.JSONArray()
        val results = ArrayList<WebSearchResult>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            results.add(WebSearchResult(item.optString("title"), item.optString("url"), item.optString("snippet")))
        }
        return WebSearchResponse(json.optString("query"), json.optString("provider"), results)
    }

    private fun chatResponseFromJson(response: JSONObject): CloudChatResponse {
        val aiObject = response.optJSONObject("ai")
        val ai = aiObject?.let {
            AiResultDto(
                model = it.optString("model"),
                content = it.optString("content"),
                finishReason = it.optString("finishReason"),
                attempts = ArrayList(),
            )
        }
        return CloudChatResponse(
            userMessage = response.optJSONObject("userMessage")?.let(::messageFromJson),
            assistantMessage = response.optJSONObject("assistantMessage")?.let(::messageFromJson),
            ai = ai,
            webSearch = response.optJSONObject("webSearch")?.let(::webSearchFromJson),
            conversation = response.optJSONObject("conversation")?.let(::conversationFromJson),
        )
    }

    private fun parseEventStream(response: Response, handle: ChatStreamHandle, onEvent: (ChatStreamEvent) -> Unit) {
        val source = response.body?.source() ?: return
        var eventName = "message"
        val data = StringBuilder()
        fun dispatch() {
            if (data.isEmpty()) return
            val payload = runCatching { JSONObject(data.toString()) }.getOrNull()
            if (payload != null) {
                when (eventName) {
                    "meta" -> {
                        val requestId = payload.optString("requestId")
                        handle.requestId = requestId
                        onEvent(
                            ChatStreamEvent(
                                type = "meta",
                                requestId = requestId,
                                conversationId = payload.optString("conversationId"),
                                userMessage = payload.optJSONObject("userMessage")?.let(::messageFromJson),
                                webSearch = payload.optJSONObject("webSearch")?.let(::webSearchFromJson),
                            ),
                        )
                    }
                    "delta" -> onEvent(ChatStreamEvent("delta", content = payload.optString("content")))
                    "done" -> onEvent(
                        ChatStreamEvent(
                            type = "done",
                            requestId = payload.optString("requestId"),
                            conversationId = payload.optString("conversationId"),
                            assistantMessage = payload.optJSONObject("assistantMessage")?.let(::messageFromJson),
                            model = if (payload.isNull("model")) null else payload.optString("model"),
                            finishReason = if (payload.isNull("finishReason")) null else payload.optString("finishReason"),
                            stopped = payload.optBoolean("stopped"),
                        ),
                    )
                    "error" -> onEvent(
                        ChatStreamEvent(
                            type = "error",
                            requestId = payload.optString("requestId"),
                            error = payload.optString("error"),
                            message = payload.optString("message"),
                        ),
                    )
                }
            }
            data.clear()
        }
        try {
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                when {
                    line.isEmpty() -> {
                        dispatch()
                        eventName = "message"
                    }
                    line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                    line.startsWith("data:") -> {
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(line.removePrefix("data:").trim())
                    }
                }
            }
            dispatch()
        } catch (error: java.io.IOException) {
            if (!handle.cancelled) {
                onEvent(ChatStreamEvent("error", message = "The response stream was interrupted. Retry the message."))
            }
        }
    }

    private fun imageFromJson(json: JSONObject): CloudImage = CloudImage(
        id = json.optString("id"),
        projectId = if (json.isNull("projectId")) null else json.optString("projectId"),
        filename = json.optString("filename"),
        mimeType = json.optString("mimeType"),
        sizeBytes = json.optLong("sizeBytes"),
        sha256 = json.optString("sha256"),
        source = json.optString("source"),
        prompt = if (json.isNull("prompt")) null else json.optString("prompt"),
        createdAt = json.optLong("createdAt"),
        contentUrl = json.optString("contentUrl"),
        dataUrl = if (json.isNull("dataUrl")) null else json.optString("dataUrl"),
    )

    private fun taskFromJson(json: JSONObject): CloudTask = CloudTask(
        id = json.optString("id"),
        projectId = if (json.isNull("projectId")) null else json.optString("projectId"),
        description = json.optString("description"),
        status = json.optString("status"),
        kind = json.optString("kind", "develop"),
        progress = json.optInt("progress", 0),
        attempts = json.optInt("attempts", 0),
        maxAttempts = json.optInt("maxAttempts", 3),
        result = if (json.isNull("result")) null else json.optString("result"),
        lastError = if (json.isNull("lastError")) null else json.optString("lastError"),
        buildId = if (json.isNull("buildId")) null else json.optString("buildId"),
        appliedAt = if (json.isNull("appliedAt")) null else json.optLong("appliedAt"),
        createdAt = json.optLong("createdAt"),
        updatedAt = json.optLong("updatedAt"),
    )

    private fun buildFromJson(json: JSONObject): ProjectBuild = ProjectBuild(
        id = json.optString("id"),
        status = json.optString("status"),
        conclusion = if (json.isNull("conclusion")) null else json.optString("conclusion"),
        progress = json.optInt("progress"),
        workflowPath = json.optString("workflowPath"),
        ref = json.optString("ref"),
        runId = if (json.isNull("runId")) null else json.optLong("runId"),
        runUrl = if (json.isNull("runUrl")) null else json.optString("runUrl"),
        logsUrl = if (json.isNull("logsUrl")) null else json.optString("logsUrl"),
        error = if (json.isNull("error")) null else json.optString("error"),
        taskId = if (json.isNull("taskId")) null else json.optString("taskId"),
        createdAt = json.optLong("createdAt"),
        updatedAt = json.optLong("updatedAt"),
    )

    private fun fileFromJson(json: JSONObject): ProjectFile = ProjectFile(
        path = json.optString("path"),
        content = json.optString("content"),
        dirty = json.optBoolean("dirty"),
        updatedAt = json.optLong("updatedAt"),
    )

    private fun repositoryFromJson(json: JSONObject): GithubRepository = GithubRepository(
        id = json.optLong("id"),
        fullName = json.optString("fullName"),
        name = json.optString("name"),
        owner = json.optString("owner"),
        isPrivate = json.optBoolean("isPrivate"),
        defaultBranch = json.optString("defaultBranch"),
        htmlUrl = json.optString("htmlUrl"),
    )

    private fun projectFromJson(json: JSONObject): GithubProject = GithubProject(
        id = json.optString("id"),
        repoId = json.optLong("repoId"),
        repoFullName = json.optString("repoFullName"),
        repoOwner = json.optString("repoOwner"),
        repoName = json.optString("repoName"),
        defaultBranch = json.optString("defaultBranch"),
        htmlUrl = json.optString("htmlUrl"),
        kind = json.optString("kind", "android"),
    )

    private fun stringArray(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        val values = ArrayList<String>()
        for (index in 0 until array.length()) {
            val value = array.optString(index)
            if (value.isNotBlank()) values.add(value)
        }
        return values
    }

    private fun messageFromJson(json: JSONObject): ChatMessageDto {
        val attachments = ArrayList<ChatAttachmentDto>()
        val array = json.optJSONArray("attachments")
        if (array != null) {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { attachments.add(attachmentFromJson(it)) }
            }
        }
        return ChatMessageDto(
            id = json.optLong("id"),
            userId = json.optString("userId"),
            sessionKey = json.optString("sessionKey"),
            role = json.optString("role"),
            content = json.optString("content"),
            model = if (json.isNull("model")) null else json.optString("model"),
            attachments = attachments,
            createdAt = json.optLong("createdAt"),
            updatedAt = json.optLong("updatedAt"),
        )
    }

    private fun requestText(method: String, path: String, token: String?): String {
        if (!isSecureUrl(configuredBaseUrl)) {
            throw CloudApiError.Network("backend URL must be an allowed HTTPS URL")
        }
        val builder = Request.Builder().url(configuredBaseUrl.trimEnd('/') + path)
        if (token != null) builder.addHeader("Authorization", "Bearer $token")
        val request = if (method == "GET") builder.get().build() else builder.method(method, "".toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        val response = okHttpClient.newCall(request).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            val error = runCatching { JSONObject(text).optString("error") }.getOrNull().orEmpty()
            throw CloudApiError.Http(response.code, error)
        }
        return text
    }

    private fun request(method: String, path: String, token: String?, body: JSONObject?): JSONObject {
        if (!isSecureUrl(configuredBaseUrl)) {
            throw CloudApiError.Network("backend URL must be an allowed HTTPS URL")
        }
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val builder = Request.Builder()
            .url(configuredBaseUrl.trimEnd('/') + path)
        if (token != null) builder.addHeader("Authorization", "Bearer $token")
        val request: Request = when {
            body != null -> builder.method(method, body.toString().toRequestBody(mediaType)).build()
            method == "GET" -> builder.get().build()
            else -> builder.method(method, "".toRequestBody(mediaType)).build()
        }
        val response: Response = okHttpClient.newCall(request).execute()
        val responseBody = response.body?.string().orEmpty()
        val json = if (responseBody.isBlank()) JSONObject() else JSONObject(responseBody)
        if (!response.isSuccessful) {
            throw CloudApiError.Http(response.code, json.optString("error"))
        }
        return json
    }
}
