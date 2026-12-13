package com.sikorokoro44.cloudopencode.ui

object ChatIntent {
    private val buildRequest = Regex(
        "(?i)^\\s*(build|create|make|generate)\\b.*\\b(app|application|calculator|game|website|web app|tool|todo list)\\b",
    )
    private val appNamePrefix = Regex(
        "(?i)^\\s*(build|create|make|generate)\\s+(me\\s+)?((a|an|the)\\s+)?",
    )
    private val genericAppName = Regex("(?i)^(android\\s+)?(app|application)\\s*")

    fun looksLikeBuildRequest(content: String): Boolean = buildRequest.containsMatchIn(content.trim())

    fun appNameFromPrompt(prompt: String): String = prompt
        .replace(appNamePrefix, "")
        .replace(genericAppName, "")
        .trim()
        .take(48)
        .ifBlank { "My App" }
}
