package com.sikorokoro44.cloudopencode

import com.sikorokoro44.cloudopencode.ui.ChatIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatIntentTest {
    @Test
    fun buildRequestsAreDetected() {
        assertTrue(ChatIntent.looksLikeBuildRequest("Build a simple calculator"))
        assertTrue(ChatIntent.looksLikeBuildRequest("Create a dark-themed todo app"))
        assertTrue(ChatIntent.looksLikeBuildRequest("Make a game"))
        assertTrue(ChatIntent.looksLikeBuildRequest("  Build me an Android app"))
    }

    @Test
    fun ordinaryChatIsNotTreatedAsABuild() {
        assertFalse(ChatIntent.looksLikeBuildRequest("Explain this Kotlin error"))
        assertFalse(ChatIntent.looksLikeBuildRequest("Build a REST API"))
        assertFalse(ChatIntent.looksLikeBuildRequest(""))
    }

    @Test
    fun appNameIsDerivedFromThePrompt() {
        assertEquals("simple calculator", ChatIntent.appNameFromPrompt("Build a simple calculator"))
        assertEquals("dark-themed todo app", ChatIntent.appNameFromPrompt("Create a dark-themed todo app"))
        assertEquals("My App", ChatIntent.appNameFromPrompt("Create an app"))
        assertEquals("My App", ChatIntent.appNameFromPrompt(""))
    }
}
