package com.sikorokoro44.cloudopencode

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sikorokoro44.cloudopencode.security.EncryptedTokenStore
import com.sikorokoro44.cloudopencode.ui.AppSettings
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeApp
import com.sikorokoro44.cloudopencode.ui.CloudOpenCodeViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthSessionRegressionTest {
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
        settings = AppSettings(context)
        settings.onboardingComplete = true
    }

    @After
    fun tearDown() {
        tokenStore.clear()
    }

    @Test
    fun storedSessionSurvivesStartupWhenGithubIsNotConnected() {
        tokenStore.save("stored-token")
        val client = FakeCloudApiClient()

        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)
        await { client.readinessTokens.isNotEmpty() && !viewModel.state.value.loading }

        assertEquals("stored-token", viewModel.state.value.token)
        assertEquals("user@example.com", viewModel.state.value.email)
        assertEquals(listOf("stored-token"), client.readinessTokens)
        assertEquals(false, viewModel.state.value.githubStatus?.connected)
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun authenticatedSessionRendersMainScreenWhenGithubIsDisconnected() {
        tokenStore.save("stored-token")
        val client = FakeCloudApiClient()
        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)

        compose.setContent { CloudOpenCodeApp(viewModel) }
        compose.waitUntil(10_000) {
            viewModel.state.value.token == "stored-token" && !viewModel.state.value.loading
        }

        compose.onNodeWithContentDescription("Open menu").assertIsDisplayed()
        compose.onNodeWithText("Sign in or create an account").assertDoesNotExist()
    }

    @Test
    fun loginStoresTheSessionAndKeepsTheAuthenticatedScreen() {
        val client = FakeCloudApiClient()
        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)

        viewModel.login("user@example.com", "password123")
        await {
            viewModel.state.value.token == "login-token" &&
                client.readinessTokens.contains("login-token") &&
                !viewModel.state.value.loading
        }

        assertEquals(1, client.loginCalls)
        assertEquals("login-token", tokenStore.load())
        assertEquals("login-token", viewModel.state.value.token)
        assertEquals(listOf("login-token"), client.readinessTokens)
    }

    @Test
    fun registrationStoresTheSessionAndKeepsTheAuthenticatedScreen() {
        val client = FakeCloudApiClient()
        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)

        viewModel.register("new@example.com", "password123")
        await {
            viewModel.state.value.token == "register-token" &&
                client.readinessTokens.contains("register-token") &&
                !viewModel.state.value.loading
        }

        assertEquals(1, client.registerCalls)
        assertEquals("register-token", tokenStore.load())
        assertEquals("register-token", viewModel.state.value.token)
    }

    @Test
    fun githubDisconnectDoesNotDestroyTheAccountSession() {
        tokenStore.save("stored-token")
        val client = FakeCloudApiClient()
        val viewModel = CloudOpenCodeViewModel(client, tokenStore, settings, context)
        await { viewModel.state.value.token != null && !viewModel.state.value.loading }

        viewModel.disconnectGithub()
        await { client.disconnectCalls == 1 && !viewModel.state.value.loading }

        assertEquals(1, client.disconnectCalls)
        assertEquals("stored-token", viewModel.state.value.token)
        assertEquals("stored-token", tokenStore.load())
    }

    @Test
    fun tokenStorePersistsAcrossInstancesAndClearsExplicitly() {
        tokenStore.save("persistent-token")
        val reopened = EncryptedTokenStore(context)
        assertEquals("persistent-token", reopened.load())
        reopened.clear()
        assertNull(EncryptedTokenStore(context).load())
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        fail("Timed out waiting for authentication state")
    }
}
