package com.example

import com.example.core.ai.ModelRegistry
import com.example.core.ai.ProviderType
import com.example.core.ai.TaskKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun `router prefers free tier gemini models by default`() {
        val routedSummary = ModelRegistry.routeForTask(TaskKind.FAST_SUMMARY, "gemini-4-hydrogen", preferFreeTier = true)
        assertEquals("gemini-3.5-flash-lite", routedSummary)

        val routedReasoningFree = ModelRegistry.routeForTask(TaskKind.DEEP_REASONING, "gemini-4-hydrogen", preferFreeTier = true)
        assertEquals("gemini-4-hydrogen", routedReasoningFree)

        val routedReasoningBlaze = ModelRegistry.routeForTask(TaskKind.DEEP_REASONING, "gemini-4-hydrogen", preferFreeTier = false)
        assertEquals("gemini-4-argon", routedReasoningBlaze)
    }

    @Test
    fun `registry exposes configured BYOK providers`() {
        val models = ModelRegistry.allAvailableModels(
            openAiConfigured = true,
            openAiModelId = "gpt-4o",
            anthropicConfigured = true,
            anthropicModelId = "claude-3-7-sonnet"
        )
        assertTrue(models.any { it.id == "openai:gpt-4o" && it.provider == ProviderType.OPENAI_COMPATIBLE })
        assertTrue(models.any { it.id == "anthropic:claude-3-7-sonnet" && it.provider == ProviderType.ANTHROPIC_COMPATIBLE })
    }
}
