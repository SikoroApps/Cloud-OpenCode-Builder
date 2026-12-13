package com.sikorokoro44.cloudopencode

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sikorokoro44.cloudopencode.data.network.AppBuildJob
import com.sikorokoro44.cloudopencode.data.network.AutoApkDelivery
import com.sikorokoro44.cloudopencode.data.network.CloudTask
import com.sikorokoro44.cloudopencode.data.network.GithubProject
import com.sikorokoro44.cloudopencode.data.network.ProjectBuild
import com.sikorokoro44.cloudopencode.security.EncryptedTokenStore
import com.sikorokoro44.cloudopencode.ui.AppSettings
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeApp
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppBuilderUiTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var context: Context
    private lateinit var tokenStore: EncryptedTokenStore
    private lateinit var settings: AppSettings

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        tokenStore = EncryptedTokenStore(context)
        tokenStore.clear()
        tokenStore.save("stored-token")
        settings = AppSettings(context)
        settings.onboardingComplete = true
        settings.selectedTab = 1
    }

    @After
    fun tearDown() {
        tokenStore.clear()
    }

    @Test
    fun naturalLanguagePromptStartsAnAppBuildAndShowsTheApk() {
        val client = FakeCloudApiClient().apply {
            githubConnected = true
            appJob = AppBuildJob(
                project = GithubProject("p1", 1, "octocat/notes", "octocat", "notes", "main", "https://github.com/octocat/notes"),
                task = CloudTask(
                    id = "t1",
                    projectId = "p1",
                    description = "Build a notes app",
                    status = "queued",
                    kind = "build_app",
                    createdAt = 1,
                    updatedAt = 1,
                ),
                appName = "Notes",
                packageName = "com.example.notes",
                models = listOf("openrouter/free"),
                automaticModelFallback = true,
            )
            task = CloudTask(
                id = "t1",
                projectId = "p1",
                description = "Build a notes app",
                status = "succeeded",
                kind = "build_app",
                progress = 100,
                buildId = "b1",
                createdAt = 1,
                updatedAt = 2,
            )
            refreshedBuild = ProjectBuild(
                id = "b1",
                status = "completed",
                conclusion = "success",
                progress = 100,
                workflowPath = ".github/workflows/android-build.yml",
                ref = "main",
                runId = 9,
                runUrl = "https://github.com/octocat/notes/actions/runs/9",
                logsUrl = null,
                error = null,
                taskId = "t1",
                createdAt = 1,
                updatedAt = 2,
            )
            autoApkDelivery = AutoApkDelivery(
                buildId = "b1",
                runId = 9,
                artifactId = 55,
                artifactName = "app-debug-apk",
                filename = "app-debug.apk",
                sizeInBytes = 1234,
                sha256 = "a".repeat(64),
                downloadUrl = "https://backend.example.invalid/apk",
                expiresAt = System.currentTimeMillis() + 600_000,
                expiresIn = 600_000,
            )
        }
        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)
        compose.setContent { CloudOpenCodeApp(viewModel) }
        compose.waitUntil(10_000) { viewModel.state.value.token == "stored-token" && !viewModel.state.value.loading }

        compose.onNodeWithTag("appPrompt").performScrollTo().performTextInput("Build a notes app")
        compose.onNodeWithTag("buildAppButton").performScrollTo().performClick()
        compose.waitUntil(10_000) { viewModel.state.value.appApk != null }
        assertTrue(viewModel.state.value.appApk?.filename == "app-debug.apk")
        assertTrue(viewModel.state.value.appTask?.kind == "build_app")
    }
}
