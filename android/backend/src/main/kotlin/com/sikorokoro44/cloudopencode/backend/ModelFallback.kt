package com.sikorokoro44.cloudopencode.backend

/**
 * Free-model fallback chain for Cloud OpenCode. Only free models are ever used.
 * The agent tries models in order and advances after an eligible provider error,
 * rate limit or exhausted quota. Infinite retries are not allowed.
 */
object ModelFallback {
    val chain: List<String> = listOf(
        "openrouter/google/gemma-4-26b-a4b-it:free",
        "openrouter/nvidia/nemotron-3.5-super-vl:free",
        "opencode/big-pickle",
        "opencode/beam-free",
        "opencode/deepseek-v4.1-flash-free",
        "opencode/flint-40b-free",
        "opencode/hy4-flash-free",
        "opencode/iceman-free",
        "opencode/longcat-2.5-free",
        "opencode/mimo-v2.6-flash-free",
        "opencode/nemotron-3.5-lightning-free",
        "opencode/nemotron-3.5-super-vl-free",
        "opencode/tidepool-alpha-free",
    )

    /** HTTP status codes that are eligible for fallback. */
    val eligibleStatusCodes: Set<Int> = setOf(401, 402, 404, 429, 500, 502, 503, 504)

    fun isEligibleStatusCode(code: Int): Boolean = code in eligibleStatusCodes

    /** Returns the index of [model] in the chain, or -1 if not present. */
    fun indexOf(model: String): Int = chain.indexOf(model)

    /**
     * Returns the next model after [current], or null if [current] is the last model
     * or is not in the chain. Never wraps around.
     */
    fun next(current: String): String? {
        val idx = chain.indexOf(current)
        if (idx < 0 || idx + 1 >= chain.size) return null
        return chain[idx + 1]
    }

    /**
     * Walks the chain starting after [current] and returns the first candidate,
     * or null when exhausted. [current] may be null to start at the first model.
     */
    fun firstAfter(current: String?): String? {
        if (current == null) return chain.firstOrNull()
        return next(current)
    }
}