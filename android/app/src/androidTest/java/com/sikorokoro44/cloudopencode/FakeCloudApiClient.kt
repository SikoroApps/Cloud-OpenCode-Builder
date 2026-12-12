package com.sikorokoro44.cloudopencode

import com.sikorokoro44.cloudopencode.data.network.AiFilePlanResult
import com.sikorokoro44.cloudopencode.data.network.ApkChecksum
import com.sikorokoro44.cloudopencode.data.network.ApkDownloadLink
import com.sikorokoro44.cloudopencode.data.network.AppBuildJob
import com.sikorokoro44.cloudopencode.data.network.AutoApkDelivery
import com.sikorokoro44.cloudopencode.data.network.BuildArtifact
import com.sikorokoro44.cloudopencode.data.network.BuildLogSummary
import com.sikorokoro44.cloudopencode.data.network.ChatMessageDto
import com.sikorokoro44.cloudopencode.data.network.CloudApiClient
import com.sikorokoro44.cloudopencode.data.network.CloudApiError
import com.sikorokoro44.cloudopencode.data.network.CloudChatResponse
import com.sikorokoro44.cloudopencode.data.network.CloudImage
import com.sikorokoro44.cloudopencode.data.network.CloudReadiness
import com.sikorokoro44.cloudopencode.data.network.CloudTask
import com.sikorokoro44.cloudopencode.data.network.CloudToken
import com.sikorokoro44.cloudopencode.data.network.CloudUser
import com.sikorokoro44.cloudopencode.data.network.ConfigReadiness
import com.sikorokoro44.cloudopencode.data.network.GithubDisconnectResult
import com.sikorokoro44.cloudopencode.data.network.GithubOAuthStart
import com.sikorokoro44.cloudopencode.data.network.GithubProject
import com.sikorokoro44.cloudopencode.data.network.GithubReadiness
import com.sikorokoro44.cloudopencode.data.network.GithubRepository
import com.sikorokoro44.cloudopencode.data.network.GithubStatus
import com.sikorokoro44.cloudopencode.data.network.ImageAnalysisResult
import com.sikorokoro44.cloudopencode.data.network.ProjectBuild
import com.sikorokoro44.cloudopencode.data.network.ProjectCommit
import com.sikorokoro44.cloudopencode.data.network.ProjectCommitResult
import com.sikorokoro44.cloudopencode.data.network.ProjectFile
import com.sikorokoro44.cloudopencode.data.network.ReleaseTemplate
import com.sikorokoro44.cloudopencode.data.network.WebSearchResponse

class FakeCloudApiClient : CloudApiClient {
    val readinessTokens = mutableListOf<String>()
    var loginCalls = 0
    var registerCalls = 0
    var disconnectCalls = 0
    var githubConnected = false
    var appJob: AppBuildJob? = null
    var task: CloudTask? = null
    var autoApkDelivery: AutoApkDelivery? = null
    var refreshedBuild: ProjectBuild? = null

    override fun baseUrl() = "https://cloud.example.invalid"
    override fun allowedHosts() = emptySet<String>()
    override fun isSecureUrl(url: String) = url.startsWith("https://")
    override fun health() = Result.success(Unit)
    override fun models() = Result.success(listOf("openrouter/free-model"))
    override fun configReadiness(token: String): Result<ConfigReadiness> {
        readinessTokens += token
        return Result.success(
            ConfigReadiness(
                githubOAuth = GithubReadiness(true, true, true, true, true, true, "public_repo workflow"),
                cloudBackend = CloudReadiness(true, true, true, true),
                requiredActionsSecrets = emptyList(),
                manualChecks = emptyList(),
                blockers = emptyList(),
                readyForLiveOAuth = true,
                readyForLiveAiEditing = true,
                readyForLiveBuilds = true,
            ),
        )
    }

    override fun me(token: String) = Result.success(CloudUser("user-1", "user@example.com"))
    override fun register(email: String, password: String): Result<CloudToken> {
        registerCalls++
        return Result.success(CloudToken("register-token"))
    }

    override fun login(email: String, password: String): Result<CloudToken> {
        loginCalls++
        return Result.success(CloudToken("login-token"))
    }

    override fun logout(token: String) = Result.success(Unit)
    override fun history(token: String, sessionKey: String) = Result.success(emptyList<ChatMessageDto>())
    override fun githubStatus(token: String) = Result.success(
        GithubStatus(
            configured = true,
            connected = githubConnected,
            reconnectRequired = false,
            login = if (githubConnected) "octocat" else null,
            scopes = if (githubConnected) "public_repo workflow" else null,
            connectedAt = if (githubConnected) 1L else null,
        ),
    )
    override fun createAppBuildJob(token: String, prompt: String, appName: String, packageName: String, repoFullName: String?): Result<AppBuildJob> =
        appJob?.let { Result.success(it) } ?: notConnected()

    override fun getTask(token: String, taskId: String): Result<CloudTask> =
        task?.let { Result.success(it) } ?: notConnected()

    override fun githubDisconnect(token: String): Result<GithubDisconnectResult> {
        disconnectCalls++
        return Result.success(GithubDisconnectResult(true, true))
    }

    override fun githubRepositories(token: String): Result<List<GithubRepository>> = notConnected()
    override fun selectedGithubProject(token: String): Result<GithubProject?> = notConnected()
    override fun projectFiles(token: String): Result<List<ProjectFile>> = notConnected()
    override fun projectCommits(token: String): Result<List<ProjectCommit>> = notConnected()
    override fun builds(token: String): Result<List<ProjectBuild>> = notConnected()
    override fun listTasks(token: String, projectId: String?): Result<List<CloudTask>> = notConnected()
    override fun listImages(token: String, projectId: String?): Result<List<CloudImage>> = notConnected()

    private fun <T> notConnected(): Result<T> = Result.failure(CloudApiError.Http(409, "github_not_connected"))

    override fun sendChat(token: String, sessionKey: String, content: String, webSearch: Boolean): Result<CloudChatResponse> = TODO()
    override fun githubOAuthStart(token: String): Result<GithubOAuthStart> = TODO()
    override fun createGithubRepository(token: String, name: String, description: String): Result<GithubRepository> = TODO()
    override fun selectGithubProject(token: String, repoFullName: String): Result<GithubProject> = TODO()
    override fun projectFile(token: String, path: String): Result<ProjectFile> = TODO()
    override fun saveProjectFile(token: String, path: String, content: String): Result<ProjectFile> = TODO()
    override fun aiEditFiles(token: String, instruction: String): Result<AiFilePlanResult> = TODO()
    override fun commitProject(token: String, message: String): Result<ProjectCommitResult> = TODO()
    override fun createBuildWorkflow(token: String): Result<ProjectFile> = TODO()
    override fun startBuild(token: String, workflowPath: String, ref: String): Result<ProjectBuild> = TODO()
    override fun build(token: String, buildId: String): Result<ProjectBuild> = TODO()
    override fun refreshBuild(token: String, buildId: String): Result<ProjectBuild> =
        refreshedBuild?.let { Result.success(it) } ?: notConnected()
    override fun buildLogs(token: String, buildId: String): Result<BuildLogSummary> = TODO()
    override fun buildArtifacts(token: String, buildId: String): Result<List<BuildArtifact>> = TODO()
    override fun apkDownloadLink(token: String, buildId: String, artifactId: Long): Result<ApkDownloadLink> = TODO()
    override fun autoApk(token: String, buildId: String): Result<AutoApkDelivery> =
        autoApkDelivery?.let { Result.success(it) } ?: notConnected()
    override fun apkChecksum(token: String, buildId: String, artifactId: Long): Result<ApkChecksum> = TODO()
    override fun addLauncherIcon(token: String): Result<List<String>> = TODO()
    override fun signedReleaseWorkflow(token: String): Result<ReleaseTemplate> = TODO()
    override fun uploadImage(token: String, filename: String, mimeType: String, dataBase64: String, projectId: String?): Result<CloudImage> = TODO()
    override fun analyzeImage(token: String, imageId: String, prompt: String): Result<ImageAnalysisResult> = TODO()
    override fun generateImage(token: String, prompt: String, size: Int, projectId: String?): Result<CloudImage> = TODO()
    override fun webSearch(token: String, query: String, limit: Int): Result<WebSearchResponse> = TODO()
    override fun createTask(token: String, description: String, projectId: String?): Result<CloudTask> = TODO()
    override fun updateTask(token: String, taskId: String, status: String): Result<CloudTask> = TODO()
    override fun cancelTask(token: String, taskId: String): Result<CloudTask> = TODO()
    override fun retryTask(token: String, taskId: String): Result<CloudTask> = TODO()
}
