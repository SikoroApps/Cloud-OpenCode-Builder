package com.sikorokoro44.cloudopencode.data.network

data class CloudUser(val id: String, val email: String)

data class CloudToken(val token: String)

data class AiAttemptDto(
    val model: String,
    val content: String,
    val finishReason: String,
)

data class AiResultDto(
    val model: String,
    val content: String,
    val finishReason: String,
    val attempts: List<AiAttemptDto>,
)

data class ChatAttachmentDto(
    val name: String,
    val type: String? = null,
    val content: String? = null,
    val imageId: String? = null,
    val analysis: String? = null,
)

data class ChatMessageDto(
    val id: Long,
    val userId: String,
    val sessionKey: String,
    val role: String,
    val content: String,
    val model: String?,
    val attachments: List<ChatAttachmentDto> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long,
)

data class CloudChatResponse(
    val userMessage: ChatMessageDto?,
    val assistantMessage: ChatMessageDto?,
    val ai: AiResultDto?,
    val webSearch: WebSearchResponse? = null,
    val conversation: ConversationDto? = null,
)

data class ConversationSummaryDto(
    val id: String,
    val title: String,
    val projectId: String?,
    val model: String?,
    val customInstructions: String?,
    val pinned: Boolean,
    val messageCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessageAt: Long,
)

data class ConversationDto(
    val id: String,
    val title: String,
    val projectId: String?,
    val model: String?,
    val customInstructions: String?,
    val pinned: Boolean,
    val messageCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessageAt: Long,
    val messages: List<ChatMessageDto>,
)

data class UserSettingsDto(
    val userId: String,
    val defaultModel: String?,
    val customInstructions: String?,
    val theme: String,
    val webSearch: Boolean,
    val updatedAt: Long,
)

data class ChatStreamEvent(
    val type: String,
    val requestId: String? = null,
    val conversationId: String? = null,
    val content: String? = null,
    val userMessage: ChatMessageDto? = null,
    val assistantMessage: ChatMessageDto? = null,
    val model: String? = null,
    val finishReason: String? = null,
    val stopped: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val webSearch: WebSearchResponse? = null,
)

class ChatStreamHandle internal constructor(
    private val call: okhttp3.Call,
) {
    @Volatile
    var requestId: String? = null
    @Volatile
    var cancelled: Boolean = false
        private set

    fun cancel() {
        cancelled = true
        call.cancel()
    }
}

data class GithubOAuthStart(
    val authorizationUrl: String,
    val expiresIn: Int,
)

data class GithubStatus(
    val configured: Boolean,
    val connected: Boolean,
    val reconnectRequired: Boolean = false,
    val login: String?,
    val scopes: String?,
    val connectedAt: Long?,
)

data class GithubDisconnectResult(
    val disconnected: Boolean,
    val revoked: Boolean,
)

data class GithubRepository(
    val id: Long,
    val fullName: String,
    val name: String,
    val owner: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val htmlUrl: String,
)

data class GithubProject(
    val id: String,
    val repoId: Long,
    val repoFullName: String,
    val repoOwner: String,
    val repoName: String,
    val defaultBranch: String,
    val htmlUrl: String,
    val kind: String = "android",
)

data class ProjectFile(
    val path: String,
    val content: String,
    val dirty: Boolean,
    val updatedAt: Long,
)

data class ProjectArchiveLink(
    val url: String,
    val downloadUrl: String,
    val filename: String,
    val expiresAt: Long,
    val expiresIn: Long,
)

data class ProjectPullRequest(
    val number: Int,
    val url: String,
)

data class ProjectPullRequestResult(
    val branch: String,
    val pullRequest: ProjectPullRequest,
    val files: List<String>,
)

data class AiFilePlanResult(
    val model: String,
    val applied: List<String>,
)

data class CommittedFile(
    val path: String,
    val sha: String,
    val htmlUrl: String,
)

data class ProjectCommitResult(
    val status: String,
    val commitId: String,
    val files: List<CommittedFile>,
)

data class ProjectCommit(
    val id: String,
    val status: String,
    val commitSha: String?,
    val message: String,
    val error: String?,
    val createdAt: Long,
)

data class ProjectBuild(
    val id: String,
    val status: String,
    val conclusion: String?,
    val progress: Int,
    val workflowPath: String,
    val ref: String,
    val runId: Long?,
    val runUrl: String?,
    val logsUrl: String?,
    val error: String?,
    val taskId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class BuildJobStep(
    val name: String,
    val status: String,
    val conclusion: String?,
)

data class BuildJob(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val steps: List<BuildJobStep>,
)

data class FailedStep(
    val job: String,
    val step: String,
)

data class BuildLogSummary(
    val buildId: String,
    val runId: Long,
    val status: String,
    val conclusion: String?,
    val logsUrl: String,
    val jobs: List<BuildJob>,
    val failedSteps: List<FailedStep>,
)

data class BuildArtifact(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val expired: Boolean,
    val createdAt: Long,
    val downloadUrl: String,
    val browserUrl: String,
)

data class ApkDownloadLink(
    val url: String,
    val downloadUrl: String,
    val expiresAt: Long,
    val expiresIn: Long,
)

data class AutoApkDelivery(
    val buildId: String,
    val runId: Long,
    val artifactId: Long,
    val artifactName: String,
    val filename: String,
    val sizeInBytes: Long,
    val sha256: String,
    val downloadUrl: String,
    val expiresAt: Long,
    val expiresIn: Long,
)

data class AppBuildJob(
    val project: GithubProject,
    val task: CloudTask,
    val appName: String,
    val packageName: String,
    val models: List<String>,
    val automaticModelFallback: Boolean,
)

data class ApkChecksum(
    val buildId: String,
    val runId: Long,
    val artifactId: Long,
    val filename: String,
    val sizeInBytes: Long,
    val sha256: String,
)

data class ReleaseTemplate(
    val file: ProjectFile,
    val requiredSecrets: List<String>,
    val note: String,
)

data class CloudImage(
    val id: String,
    val projectId: String?,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val source: String,
    val prompt: String?,
    val createdAt: Long,
    val contentUrl: String,
    val dataUrl: String?,
)

data class ImageAnalysisResult(
    val imageId: String,
    val model: String,
    val content: String,
    val prompt: String,
)

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String,
)

data class WebSearchResponse(
    val query: String,
    val provider: String,
    val results: List<WebSearchResult>,
)

data class CloudTask(
    val id: String,
    val projectId: String?,
    val description: String,
    val status: String,
    val kind: String = "develop",
    val progress: Int = 0,
    val attempts: Int = 0,
    val maxAttempts: Int = 3,
    val result: String? = null,
    val lastError: String? = null,
    val buildId: String? = null,
    val appliedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class GithubReadiness(
    val configured: Boolean,
    val clientIdSet: Boolean,
    val clientSecretSet: Boolean,
    val redirectUriHttps: Boolean,
    val encryptionKeyValid: Boolean,
    val appCallbackSet: Boolean,
    val scopes: String,
)

data class CloudReadiness(
    val baseUrlSet: Boolean,
    val baseUrlHttps: Boolean,
    val openRouterKeySet: Boolean,
    val openCodeKeySet: Boolean,
)

data class ConfigReadiness(
    val githubOAuth: GithubReadiness,
    val cloudBackend: CloudReadiness,
    val requiredActionsSecrets: List<String>,
    val manualChecks: List<String>,
    val blockers: List<String>,
    val readyForLiveOAuth: Boolean,
    val readyForLiveAiEditing: Boolean,
    val readyForLiveBuilds: Boolean,
)

sealed class CloudApiError(message: String) : Exception(message) {
    data class Http(val code: Int, val errorMessage: String) : CloudApiError(errorMessage)
    data class Network(val errorMessage: String) : CloudApiError(errorMessage)
}
