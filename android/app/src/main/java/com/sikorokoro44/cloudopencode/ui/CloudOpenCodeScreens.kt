package com.sikorokoro44.cloudopencode.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sikorokoro44.cloudopencode.BuildConfig
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import java.util.Date

private val TABS = listOf("Create", "Chat", "Files", "GitHub", "Builds", "Tasks", "Images", "Settings")

@Composable
fun CloudOpenCodeApp(viewModel: CloudOpenCodeViewModel) {
    val state by viewModel.state.collectAsState()
    val dark = darkColorScheme(
        primary = ChatAccent,
        onPrimary = Color.White,
        background = ChatDarkBackground,
        onBackground = Color(0xFFECECEC),
        surface = ChatDarkSurface,
        onSurface = Color(0xFFECECEC),
        surfaceVariant = ChatDarkElevated,
        onSurfaceVariant = ChatMuted,
        secondaryContainer = ChatUserBubble,
        onSecondaryContainer = Color(0xFFECECEC),
        outline = Color(0xFF3A3A3A),
    )
    val light = lightColorScheme(
        primary = ChatAccent,
        background = ChatLightBackground,
        onBackground = Color(0xFF151515),
        surface = ChatLightSurface,
        onSurface = Color(0xFF151515),
        surfaceVariant = ChatLightElevated,
        onSurfaceVariant = Color(0xFF5F6368),
        secondaryContainer = ChatLightUserBubble,
        onSecondaryContainer = Color(0xFF151515),
        outline = Color(0xFFD5D7DB),
    )
    val colorScheme = when (state.themeMode) {
        "dark" -> dark
        "light" -> light
        else -> if (isSystemInDarkTheme()) dark else light
    }
    MaterialTheme(colorScheme = colorScheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BackHandler(enabled = state.onboardingComplete && state.token != null &&
                (state.selectedTab != 0 || state.message != null)) {
                if (state.message != null) viewModel.dismissMessage() else viewModel.setTab(0)
            }
            when {
                !state.onboardingComplete -> OnboardingScreen(viewModel)
                state.sessionChecking -> SessionCheckingScreen(viewModel, state)
                state.token == null -> LoginScreen(viewModel, state)
                else -> ChatGptMain(viewModel, state)
            }
        }
    }
}

@Composable
internal fun MessageBanner(state: CloudUiState, viewModel: CloudOpenCodeViewModel) {
    val message = state.message ?: return
    val color = when (message.severity) {
        MessageSeverity.Error -> MaterialTheme.colorScheme.error
        MessageSeverity.Success -> MaterialTheme.colorScheme.primary
        MessageSeverity.Info -> MaterialTheme.colorScheme.secondary
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message.text, color = color, modifier = Modifier.weight(1f))
            if (state.canRetry) TextButton(onClick = { viewModel.retryLastAction() }) { Text("Retry") }
            TextButton(onClick = { viewModel.dismissMessage() }) { Text("Dismiss") }
        }
    }
}

@Composable
internal fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun OnboardingScreen(viewModel: CloudOpenCodeViewModel) {
    // Keep the onboarding action reachable on compact phones and with enlarged system fonts.
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Cloud OpenCode", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Chat with free AI models, generate an Android project, build it in the cloud and download an APK — all from your phone.",
            style = MaterialTheme.typography.bodyLarge,
        )
        EmptyText("• Connect GitHub to give every project its own public repository")
        EmptyText("• Builds run in GitHub Actions; no Android Studio needed on the device")
        EmptyText("• Debug APKs and signed releases are delivered by short-lived HTTPS links")
        Button(onClick = { viewModel.completeOnboarding() }, modifier = Modifier.fillMaxWidth()) {
            Text("Get started")
        }
    }
}

@Composable
private fun SessionCheckingScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Cloud OpenCode", style = MaterialTheme.typography.headlineMedium)
        Text("Checking your session…", modifier = Modifier.padding(top = 12.dp))
        CircularProgressIndicator(Modifier.padding(top = 16.dp))
        MessageBanner(state, viewModel)
        if (state.canRetry) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::retrySessionCheck, modifier = Modifier.weight(1f)) { Text("Retry") }
                OutlinedButton(onClick = viewModel::logout, modifier = Modifier.weight(1f)) { Text("Sign out") }
            }
        }
        BuildStamp(state)
    }
}

@Composable
private fun LoginScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Cloud OpenCode", style = MaterialTheme.typography.headlineMedium)
        Text("Sign in or create an account", modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            password, { password = it }, label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.login(email, password) }, modifier = Modifier.weight(1f)) { Text("Login") }
            Button(onClick = { viewModel.register(email, password) }, modifier = Modifier.weight(1f)) { Text("Register") }
        }
        MessageBanner(state, viewModel)
        if (state.loading) CircularProgressIndicator(Modifier.padding(top = 12.dp))
        TextButton(onClick = { viewModel.setThemeMode(if (state.themeMode == "dark") "light" else "dark") }) {
            Text(if (state.themeMode == "dark") "Use light theme" else "Use dark theme")
        }
        BuildStamp(state)
    }
}

@Composable
private fun BuildStamp(state: CloudUiState) {
    Text(
        "v${BuildConfig.VERSION_NAME} · ${state.backendBaseUrl.ifBlank { "backend not configured" }}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun MainScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .width(200.dp)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Cloud OpenCode", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { viewModel.logout() }) { Text("Logout") }
                    TABS.forEachIndexed { index, title ->
                        TextButton(onClick = { viewModel.setTab(index) }) {
                            Text(if (index == state.selectedTab) "▸ $title" else title)
                        }
                    }
                }
                Column(Modifier.fillMaxSize().weight(1f)) {
                    ScreenHeader(viewModel, state)
                    ScreenContent(viewModel, state)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(viewModel, state)
                ScrollableTabRow(selectedTabIndex = state.selectedTab) {
                    TABS.forEachIndexed { index, title ->
                        Tab(selected = state.selectedTab == index, onClick = { viewModel.setTab(index) }, text = { Text(title) })
                    }
                }
                ScreenContent(viewModel, state)
            }
        }
    }
}

@Composable
private fun ScreenHeader(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Cloud OpenCode", style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { viewModel.logout() }) { Text("Logout") }
    }
    MessageBanner(state, viewModel)
    if (state.loading) LinearProgressIndicator(
        progress = 0.5f,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    )
}

@Composable
private fun ScreenContent(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    when (state.selectedTab) {
        0 -> HomeScreen(viewModel, state)
        1 -> ChatScreen(viewModel, state)
        2 -> FilesScreen(viewModel, state)
        3 -> GithubScreen(viewModel, state)
        4 -> BuildsScreen(viewModel, state)
        5 -> TasksScreen(viewModel, state)
        6 -> ImagesScreen(viewModel, state)
        else -> SettingsScreen(viewModel, state)
    }
}

@Composable
internal fun HomeScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Build an Android app or website", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Describe the app in ordinary language. Cloud OpenCode writes the code, commits it to your GitHub repository, and either runs the Android build in GitHub Actions or prepares a downloadable web project ZIP.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val github = state.githubStatus
                Text(
                    when {
                        github == null -> "GitHub status loading"
                        github.connected -> "GitHub connected as ${github.login ?: "your account"}"
                        github.reconnectRequired -> "GitHub needs reconnection"
                        github.configured -> "GitHub is not connected"
                        else -> "GitHub OAuth is not configured on the backend"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                if (github?.connected != true) {
                    Button(onClick = { viewModel.openGithubOAuth() }, enabled = github?.configured == true) {
                        Text(if (github?.reconnectRequired == true) "Reconnect GitHub" else "Connect GitHub")
                    }
                }
                state.selectedProjectName?.let { Text("Current project: $it", style = MaterialTheme.typography.bodySmall) }
            }
        }

        OutlinedTextField(
            value = state.appPrompt,
            onValueChange = viewModel::updateAppPrompt,
            label = { Text("What should the app do?") },
            placeholder = { Text("Example: a messaging app with phone registration, real-time chat, image sharing, voice messages, notifications and user profiles.") },
            minLines = 5,
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).testTag("appPrompt"),
        )
        Text("Project type", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.setAppKind("android") },
                enabled = state.appProjectKind != "android",
            ) { Text("Android APK") }
            OutlinedButton(
                onClick = { viewModel.setAppKind("web") },
                enabled = state.appProjectKind != "web",
            ) { Text("Website / web app") }
        }
        OutlinedTextField(
            value = state.appNameInput,
            onValueChange = viewModel::updateAppName,
            label = { Text("App name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.appProjectKind == "android") {
            OutlinedTextField(
                value = state.packageNameInput,
                onValueChange = viewModel::updatePackageName,
                label = { Text("Android package (optional, e.g. com.example.myapp)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text("AI model: automatic free-model fallback", style = MaterialTheme.typography.labelLarge)
        state.models.take(4).forEachIndexed { index, model ->
            Text("${index + 1}. $model", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Button(
            onClick = { viewModel.startAppBuild() },
            enabled = !state.loading && !state.appBuildPolling && state.appPrompt.isNotBlank() && state.githubStatus?.connected == true,
            modifier = Modifier.fillMaxWidth().testTag("buildAppButton"),
        ) {
            Text(
                when {
                    state.appBuildPolling && state.appProjectKind == "web" -> "Generating in the cloud…"
                    state.appBuildPolling -> "Building in the cloud…"
                    state.appProjectKind == "web" -> "Generate Website"
                    else -> "Build App"
                },
            )
        }
        if (state.loading || state.appBuildPolling) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        AppBuildStatusCard(state, viewModel)

        if (state.builds.isNotEmpty()) {
            Text("Recent builds", style = MaterialTheme.typography.titleMedium)
            state.builds.take(5).forEach { build ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${build.status.uppercase()} ${build.conclusion ?: ""}".trim(), style = MaterialTheme.typography.labelLarge)
                            Text("${build.progress}% · ${Date(build.createdAt)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (build.status == "completed" && build.conclusion == "success") {
                            TextButton(onClick = { viewModel.downloadApkForBuild(build.id) }) { Text("APK") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppBuildStatusCard(state: CloudUiState, viewModel: CloudOpenCodeViewModel) {
    val task = state.appTask
    val build = state.appBuild
    if (task == null && build == null && state.appApk == null && state.appBuildError == null) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Cloud build", style = MaterialTheme.typography.titleMedium)
            task?.let {
                Text("Task: ${it.status.uppercase()} · ${it.progress}%", style = MaterialTheme.typography.bodyMedium)
                if (it.status == "queued") Text("Waiting for a cloud worker…", style = MaterialTheme.typography.bodySmall)
                if (it.status == "running") {
                    Text(
                        if (state.appProjectKind == "web") "Generating HTML, CSS and JavaScript, then committing to GitHub…" else "Generating source code and applying it to GitHub…",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            build?.let {
                Text("Build: ${it.status.uppercase()} ${it.conclusion ?: ""}".trim(), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = it.progress.coerceIn(0, 100) / 100f,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                Text("Progress: ${it.progress}%", style = MaterialTheme.typography.bodySmall)
                it.runUrl?.let { url -> Text("Run: $url", style = MaterialTheme.typography.bodySmall) }
            }
            state.appBuildError?.let { error -> Text(error, color = MaterialTheme.colorScheme.error) }
            state.appApk?.let { apk ->
                Text("APK ready: ${apk.filename}", style = MaterialTheme.typography.titleSmall)
                Text("Size: ${ApkDelivery.formatFileSize(apk.sizeInBytes)} · artifact ${apk.artifactId}", style = MaterialTheme.typography.bodySmall)
                Text("SHA-256: ${apk.sha256}", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { viewModel.openAppApk() }, modifier = Modifier.fillMaxWidth()) { Text("Download APK") }
            }
            if (state.appWebReady) {
                Text("Web project ready", style = MaterialTheme.typography.titleSmall)
                Text("Download the ZIP, then open index.html or run `python3 -m http.server`.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = { viewModel.downloadProjectArchive() },
                    enabled = !state.projectArchiveLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.projectArchiveLoading) "Preparing ZIP…" else "Download project ZIP") }
            }
            if (state.appBuildPolling) {
                Text(
                    if (state.appProjectKind == "web") "Working in the cloud. You can close the app; the web project continues on the server."
                    else "Working in the cloud. You can close the app; the task continues on the server.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ChatScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    var sessionDraft by remember(state.chatSessionKey) { mutableStateOf(state.chatSessionKey) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(sessionDraft, { sessionDraft = it }, label = { Text("Conversation") }, modifier = Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.switchChatSession(sessionDraft) }) { Text("Load conversation") }
            Button(onClick = { viewModel.newChat() }) { Text("New chat") }
            Button(onClick = { viewModel.refreshChatHistory() }) { Text("Refresh history") }
        }
        state.chatModel?.let { Text("Responding model: $it", style = MaterialTheme.typography.labelMedium) }
        if (state.chatAttempts.isNotEmpty()) {
            EmptyText("Fallback attempts: ${state.chatAttempts.joinToString(" → ")}")
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
            if (state.chatMessages.isEmpty()) {
                item { EmptyText("No messages yet. Ask the assistant to create an Android app.") }
            }
            items(state.chatMessages) { message ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text(message.role, style = MaterialTheme.typography.labelMedium)
                        Text(message.content)
                        message.model?.let { Text("Model: $it", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(state.chatInput, viewModel::updateChatInput, label = { Text("Message") }, modifier = Modifier.weight(1f))
            Button(onClick = { viewModel.sendChat() }, enabled = !state.loading && state.chatInput.isNotBlank()) { Text("Send") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.updateWebSearch(!state.webSearch) }) {
                Text(if (state.webSearch) "Web search: on" else "Web search: off")
            }
            Button(onClick = { viewModel.retryLastAction() }, enabled = state.canRetry) { Text("Retry last action") }
            if (state.loading) CircularProgressIndicator()
        }
        state.lastSearch?.let { search ->
            Text("Search provider: ${search.provider}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            LazyColumn(Modifier.weight(0.3f)) {
                items(search.results) { result -> Text("${result.title}: ${result.url}", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
internal fun FilesScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Project: ${state.selectedProjectName ?: "none selected"}", style = MaterialTheme.typography.titleMedium)
        Text(
            "${state.files.count { it.dirty }} uncommitted file(s) · ${state.appProjectKind.replaceFirstChar { it.uppercase() }} project",
            style = MaterialTheme.typography.labelMedium,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.refreshFiles() }) { Text("Refresh") }
            Button(onClick = { viewModel.commitProject() }) { Text("Commit") }
            OutlinedButton(
                onClick = { viewModel.createProjectPullRequest() },
                enabled = state.files.any { it.dirty } && !state.pullRequestLoading,
            ) { Text(if (state.pullRequestLoading) "Creating PR…" else "Create PR") }
            OutlinedButton(
                onClick = { viewModel.downloadProjectArchive() },
                enabled = !state.projectArchiveLoading,
            ) { Text(if (state.projectArchiveLoading) "Preparing ZIP…" else "Download ZIP") }
        }
        state.pullRequestUrl?.let { url ->
            Text("Pull request: $url", style = MaterialTheme.typography.labelSmall, color = ChatAccent)
        }
        state.selectedFilePath?.let { Text("Editing: $it", style = MaterialTheme.typography.labelMedium) }
        LazyColumn(Modifier.weight(0.3f)) {
            if (state.files.isEmpty()) item { EmptyText("No project files yet. Select a repository on the GitHub tab.") }
            items(state.files) { file ->
                TextButton(onClick = { viewModel.selectFile(file.path) }) { Text(file.path + if (file.dirty) " *" else "") }
            }
        }
        OutlinedTextField(state.fileDraft, viewModel::updateFileDraft, label = { Text("File content") }, modifier = Modifier.fillMaxWidth().weight(0.35f))
        OutlinedTextField(state.aiInstruction, viewModel::updateAiInstruction, label = { Text("AI instruction") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.saveSelectedFile() }, enabled = state.selectedFilePath != null) { Text("Save") }
            Button(onClick = { viewModel.aiEditFiles() }, enabled = state.aiInstruction.isNotBlank()) { Text("AI edit") }
            Button(onClick = { viewModel.createBuildWorkflow() }) { Text("Add workflow") }
        }
        OutlinedTextField(state.commitMessage, viewModel::updateCommitMessage, label = { Text("Commit message") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        LazyColumn(Modifier.weight(0.2f)) {
            if (state.commits.isEmpty()) item { EmptyText("No commits yet.") }
            items(state.commits) { commit ->
                Text("${commit.id}: ${commit.status} ${commit.commitSha ?: ""} ${commit.error ?: ""}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun GithubScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("GitHub", style = MaterialTheme.typography.titleLarge)
        val status = state.githubStatus
        if (status == null) {
            EmptyText("GitHub status not loaded yet.")
        } else {
            Text("Configured: ${status.configured}; Connected: ${status.connected}")
            if (status.reconnectRequired) {
                Text("Your GitHub authorization expired or was revoked. Reconnect to continue.", color = MaterialTheme.colorScheme.error)
            }
            status.login?.let { Text("Login: $it") }
            status.scopes?.let { Text("Scopes: $it") }
            status.connectedAt?.let { Text("Connected at: ${Date(it)}") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.openGithubOAuth() }) {
                Text(if (status?.reconnectRequired == true) "Reconnect GitHub" else "Connect GitHub")
            }
            Button(onClick = { viewModel.refreshGithub() }) { Text("Refresh") }
            Button(onClick = { viewModel.disconnectGithub() }, enabled = status?.connected == true) { Text("Disconnect") }
        }
        Text(
            "The Create screen creates a repository automatically. These fields are for advanced users who want a specific repository.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(state.repoNameInput, viewModel::updateRepoName, label = { Text("Repository name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.repoDescriptionInput, viewModel::updateRepoDescription, label = { Text("Description") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Button(onClick = { viewModel.createRepository() }, enabled = status?.connected == true && state.repoNameInput.isNotBlank()) {
            Text("Create repository")
        }
        LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
            if (state.repositories.isEmpty()) item { EmptyText("No repositories available. Connect GitHub and refresh.") }
            items(state.repositories) { repo ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text(repo.fullName, style = MaterialTheme.typography.titleMedium)
                        Text("Branch: ${repo.defaultBranch}; private: ${repo.isPrivate}")
                        Button(onClick = { viewModel.selectRepository(repo.fullName) }) { Text("Select") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BuildsScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Build history", style = MaterialTheme.typography.titleLarge)
        Text(
            "Every APK comes from a real GitHub Actions run. The artifact ID is resolved automatically; no manual ID is needed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.refreshBuilds() }) { Text("Refresh") }
            Button(onClick = { viewModel.pollBuilds() }) { Text("Monitor") }
        }
        AppBuildStatusCard(state, viewModel)
        LazyColumn(Modifier.weight(0.45f)) {
            if (state.builds.isEmpty()) item { EmptyText("No builds yet. Describe an app on the Create screen and press Build App.") }
            items(state.builds) { build ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text("${build.status.uppercase()} ${build.conclusion ?: ""}".trim(), style = MaterialTheme.typography.titleSmall)
                        Text("${build.progress}% · ${Date(build.createdAt)}", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(
                            progress = build.progress.coerceIn(0, 100) / 100f,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                        build.error?.let { Text("Error: $it", color = MaterialTheme.colorScheme.error) }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (build.status == "completed" && build.conclusion == "success") {
                                Button(onClick = { viewModel.downloadApkForBuild(build.id) }) { Text("Download APK") }
                            }
                            Button(onClick = { viewModel.refreshBuild(build.id) }) { Text("Refresh") }
                            Button(onClick = { viewModel.loadBuildLogs(build.id) }) { Text("Logs") }
                        }
                    }
                }
            }
        }
        state.buildLogSummary?.failedSteps?.let { failed ->
            if (failed.isNotEmpty()) {
                Text("Failed steps: ${failed.joinToString { "${it.job} / ${it.step}" }}", color = MaterialTheme.colorScheme.error)
            }
        }
        OutlinedTextField(
            state.buildLogs,
            {},
            label = { Text("Build logs") },
            modifier = Modifier.fillMaxWidth().weight(0.2f),
            readOnly = true,
        )
        state.apkDownloadUrl?.let { url ->
            Text("APK link: $url", style = MaterialTheme.typography.bodySmall)
        }
        state.apkChecksum?.let { checksum ->
            Text("SHA-256: ${checksum.sha256}", style = MaterialTheme.typography.bodySmall)
        }
        if (state.apkDeliveryLoading) CircularProgressIndicator(Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun TasksScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Cloud tasks", style = MaterialTheme.typography.titleLarge)
        Text(
            "Describe a change. It runs in the cloud and keeps going if this phone disconnects.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(state.newTaskDescription, viewModel::updateTaskDescription, label = { Text("Description") }, modifier = Modifier.weight(1f))
            Button(onClick = { viewModel.createTask() }, enabled = state.newTaskDescription.isNotBlank()) { Text("Create") }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.refreshTasks() }) { Text("Refresh") }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (state.tasks.isEmpty()) item { EmptyText("No tasks yet.") }
            items(state.tasks) { task ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text("${task.status.uppercase()} \u00b7 ${task.progress}%", style = MaterialTheme.typography.titleSmall)
                        Text(task.description)
                        if (task.attempts > 0) {
                            Text("Attempt ${task.attempts} of ${task.maxAttempts}", style = MaterialTheme.typography.bodySmall)
                        }
                        task.result?.let { result ->
                            Text("Result: ${result.take(600)}", style = MaterialTheme.typography.bodySmall)
                        }
                        task.lastError?.let { error ->
                            Text(
                                "Error: ${error.take(300)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (task.status == "queued" || task.status == "running") {
                                Button(onClick = { viewModel.cancelTask(task.id) }) { Text("Cancel") }
                            }
                            if (task.status == "failed" || task.status == "cancelled") {
                                Button(onClick = { viewModel.retryTask(task.id) }) { Text("Retry") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ImagesScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Images", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(state.imagePrompt, viewModel::updateImagePrompt, label = { Text("Prompt") }, modifier = Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.generateImage() }, enabled = state.imagePrompt.isNotBlank()) { Text("Generate") }
            Button(onClick = { viewModel.refreshImages() }) { Text("Refresh") }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (state.images.isEmpty()) item { EmptyText("No generated images yet.") }
            items(state.images) { image ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text("${image.id}: ${image.source} ${image.mimeType} ${image.sizeBytes} bytes")
                        image.prompt?.let { EmptyText(it) }
                        TextButton(onClick = { viewModel.openImage(image.id) }) { Text("Open") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(viewModel: CloudOpenCodeViewModel, state: CloudUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        Text("Theme", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("system", "light", "dark").forEach { mode ->
                Button(onClick = { viewModel.setThemeMode(mode) }, enabled = state.themeMode != mode) {
                    Text(mode.replaceFirstChar { it.uppercase() })
                }
            }
        }
        Text("Conversation: ${state.chatSessionKey}", modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { viewModel.newChat() }) { Text("Start a new conversation") }
        Button(onClick = { viewModel.updateWebSearch(!state.webSearch) }) {
            Text(if (state.webSearch) "Web search: on" else "Web search: off")
        }
        Text("Backend: ${state.backendBaseUrl.ifBlank { "not configured" }}", modifier = Modifier.padding(top = 12.dp))
        Text("Automatic free-model fallback (in order):", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
        if (state.models.isEmpty()) {
            EmptyText("Model list not loaded yet.")
        } else {
            state.models.forEachIndexed { index, model -> EmptyText("${index + 1}. $model") }
        }
        state.readiness?.let { readiness ->
            Text("Readiness", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            Text("Live AI: ${readiness.readyForLiveAiEditing}; OAuth: ${readiness.readyForLiveOAuth}; builds: ${readiness.readyForLiveBuilds}")
            readiness.manualChecks.forEach { check -> EmptyText("• $check") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.refreshAll() }) { Text("Refresh status") }
            Button(onClick = { viewModel.retryLastAction() }, enabled = state.canRetry) { Text("Retry") }
            Button(onClick = { viewModel.clearMessage() }) { Text("Clear message") }
        }
    }
}
