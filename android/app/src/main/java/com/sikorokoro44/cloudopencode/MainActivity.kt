package com.sikorokoro44.cloudopencode

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sikorokoro44.cloudopencode.data.network.CloudApiClientImpl
import com.sikorokoro44.cloudopencode.security.EncryptedTokenStore
import com.sikorokoro44.cloudopencode.ui.AppSettings
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeApp
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeViewModel
import com.sikorokoro44.cloudopencode.ui.GithubOAuthResult

class MainActivity : ComponentActivity() {
    private val allowedHosts by lazy {
        BuildConfig.CLOUD_HOST_ALLOWLIST.split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
    private val client by lazy { CloudApiClientImpl(BuildConfig.CLOUD_BASE_URL, allowedHosts) }
    private val tokenStore by lazy { EncryptedTokenStore(applicationContext) }
    private val settings by lazy { AppSettings(applicationContext) }
    private val viewModel: CloudOpenCodeViewModel by viewModels {
        viewModelFactory {
            initializer { CloudOpenCodeViewModel(client, tokenStore, settings, applicationContext) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthCallback(intent)
        setContent { CloudOpenCodeApp(viewModel) }
    }

    override fun onResume() {
        super.onResume()
        // Browsers on some Android Go devices do not return through the custom-scheme
        // callback, so refresh GitHub state when the user comes back to the app.
        viewModel.onAppResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthCallback(intent)
    }

    private fun handleOAuthCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!GithubOAuthResult.isCallback(data.scheme, data.host, data.path)) return
        viewModel.handleGithubOAuthCallback(
            status = data.getQueryParameter("status"),
            error = data.getQueryParameter("error"),
        )
    }
}
