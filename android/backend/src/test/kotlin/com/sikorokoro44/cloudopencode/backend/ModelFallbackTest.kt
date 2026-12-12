package com.sikorokoro44.cloudopencode.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelFallbackTest {
    @Test
    fun chainStartsWithOpenRouterAndIncludesAllFreeModelsInPriorityOrder() {
        assertEquals(13, ModelFallback.chain.size)
        assertEquals("openrouter/google/gemma-4-26b-a4b-it:free", ModelFallback.chain[0])
        assertEquals("openrouter/nvidia/nemotron-3.5-super-vl:free", ModelFallback.chain[1])
        assertEquals("opencode/big-pickle", ModelFallback.chain[2])
        assertEquals("opencode/tidepool-alpha-free", ModelFallback.chain[12])
    }

    @Test
    fun nextAdvancesThroughChain() {
        assertEquals("openrouter/nvidia/nemotron-3.5-super-vl:free",
            ModelFallback.next("openrouter/google/gemma-4-26b-a4b-it:free"))
        assertEquals("opencode/big-pickle",
            ModelFallback.next("openrouter/nvidia/nemotron-3.5-super-vl:free"))
        assertEquals("opencode/beam-free", ModelFallback.next("opencode/big-pickle"))
    }

    @Test
    fun nextReturnsNullAtEndOrUnknown() {
        assertNull(ModelFallback.next("opencode/tidepool-alpha-free"))
        assertNull(ModelFallback.next("not-a-model"))
    }

    @Test
    fun eligibleStatusCodesIncludeRateLimitAndServerErrors() {
        assertTrue(ModelFallback.isEligibleStatusCode(429))
        assertTrue(ModelFallback.isEligibleStatusCode(503))
        assertTrue(ModelFallback.isEligibleStatusCode(404))
        assertFalse(ModelFallback.isEligibleStatusCode(400))
        assertFalse(ModelFallback.isEligibleStatusCode(200))
    }

    @Test
    fun firstAfterStartsAtFirstWhenNull() {
        assertEquals("openrouter/google/gemma-4-26b-a4b-it:free", ModelFallback.firstAfter(null))
    }
}