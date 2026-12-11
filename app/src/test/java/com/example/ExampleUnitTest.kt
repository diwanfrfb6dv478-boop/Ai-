package com.example

import com.example.core.ai.ModelRegistry
import com.example.core.ai.ProviderType
import com.example.core.ai.TaskKind
import com.example.core.device.Obj3DModelGenerator
import com.example.core.tools.GitHubPullRequest
import com.example.core.tools.GitHubPushResult
import com.example.core.tools.GitHubService
import com.example.core.tools.GitHubWorkflowInfo
import com.example.core.tools.GitHubWorkflowRun
import com.example.ui.viewmodel.GitHubHubTab
import com.example.ui.viewmodel.GitHubHubUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun `obj generator parses and normalizes valid wavefront cube`() {
        val raw = """
            ```obj
            # Sample cube
            o Cube
            v 0 0 0
            v 10 0 0
            v 10 10 0
            v 0 10 0
            v 0 0 10
            v 10 0 10
            v 10 10 10
            v 0 10 10
            f 1 2 3 4
            f 5 6 7 8
            f 1 2 6 5
            ```
        """.trimIndent()
        val parsed = Obj3DModelGenerator.parseAndNormalizeObj(raw, "Test Cube")
        assertNotNull(parsed)
        assertEquals("test_cube.obj", parsed!!.fileName)
        assertEquals(8, parsed.vertices.size)
        assertEquals(3, parsed.faces.size)
    }

    @Test
    fun `github service parses urls slugs and file languages`() {
        assertEquals("square" to "okhttp", GitHubService.parseOwnerRepo("https://github.com/square/okhttp"))
        assertEquals("square" to "okhttp", GitHubService.parseOwnerRepo("https://github.com/square/okhttp.git"))
        assertEquals("square" to "okhttp", GitHubService.parseOwnerRepo("square/okhttp"))
        assertNull(GitHubService.parseOwnerRepo("kotlin multiplatform"))

        assertEquals("Kotlin", GitHubService.detectLanguage("MainActivity.kt"))
        assertEquals("3D OBJ", GitHubService.detectLanguage("car.obj"))
    }

    @Test
    fun `github hub state holds push pr and actions models`() {
        val push = GitHubPushResult("src/Main.kt", "astra-update", "abc1234", "https://github.com/o/r/commit/abc1234")
        val pr = GitHubPullRequest(12, "Update Main.kt", "open", "astra-update", "main", "dev", "https://github.com/o/r/pull/12", "2026-01-01")
        val wf = GitHubWorkflowInfo(100L, "Android CI", ".github/workflows/ci.yml", "active", "https://github.com/o/r/actions")
        val run = GitHubWorkflowRun(200L, "Android CI", "completed", "success", "main", "workflow_dispatch", 5, "https://github.com/o/r/actions/runs/200", "2026-01-01")

        val state = GitHubHubUiState(
            activeTab = GitHubHubTab.REQUESTS,
            pullRequests = listOf(pr),
            workflows = listOf(wf),
            workflowRuns = listOf(run),
            lastPushResult = push,
            lastCreatedPr = pr
        )

        assertEquals(GitHubHubTab.REQUESTS, state.activeTab)
        assertEquals("Push & Requests", GitHubHubTab.REQUESTS.label)
        assertEquals("Actions", GitHubHubTab.ACTIONS.label)
        assertEquals(12, state.lastCreatedPr?.number)
        assertEquals("success", state.workflowRuns.first().conclusion)
    }
}
