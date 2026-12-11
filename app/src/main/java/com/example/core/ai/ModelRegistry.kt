package com.example.core.ai

enum class ProviderType(val label: String) {
    GEMINI_FIREBASE("Google Gemini (Firebase AI Logic)"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API"),
    ANTHROPIC_COMPATIBLE("Anthropic-Compatible API")
}

enum class ModelCapability(val label: String) {
    STREAMING("Streaming"),
    REASONING("Reasoning"),
    CODING("Coding"),
    VISION("Vision"),
    STRUCTURED_JSON("JSON Plans"),
    IMAGE_GENERATION("Image Gen")
}

enum class TaskKind {
    GENERAL_CHAT,
    FAST_SUMMARY,
    DEEP_REASONING,
    CODING,
    MULTIMODAL_VISION,
    AGENT_PLANNING,
    IMAGE_GENERATION
}

data class AiModelSpec(
    val id: String,
    val displayName: String,
    val provider: ProviderType,
    val tierLabel: String,
    val supportsFreeTier: Boolean,
    val capabilities: Set<ModelCapability>,
    val estimatedCostPer1kTokensUsd: Double,
    val description: String
)

data class ProviderHealthStatus(
    val provider: ProviderType,
    val healthy: Boolean,
    val detail: String,
    val latencyMs: Long = 0L
)

object ModelRegistry {
    val builtInModels: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            provider = ProviderType.GEMINI_FIREBASE,
            tierLabel = "Free Tier • Primary",
            supportsFreeTier = true,
            capabilities = setOf(
                ModelCapability.STREAMING,
                ModelCapability.REASONING,
                ModelCapability.CODING,
                ModelCapability.VISION,
                ModelCapability.STRUCTURED_JSON
            ),
            estimatedCostPer1kTokensUsd = 0.0,
            description = "Default flagship efficiency model for chat, coding, vision, and agent workflows."
        ),
        AiModelSpec(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            provider = ProviderType.GEMINI_FIREBASE,
            tierLabel = "Free Tier • Ultra Fast",
            supportsFreeTier = true,
            capabilities = setOf(
                ModelCapability.STREAMING,
                ModelCapability.CODING,
                ModelCapability.VISION,
                ModelCapability.STRUCTURED_JSON
            ),
            estimatedCostPer1kTokensUsd = 0.0,
            description = "Low-latency interactive model and automatic failover target for primary calls."
        ),
        AiModelSpec(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            provider = ProviderType.GEMINI_FIREBASE,
            tierLabel = "Free Tier • Balanced",
            supportsFreeTier = true,
            capabilities = setOf(
                ModelCapability.STREAMING,
                ModelCapability.REASONING,
                ModelCapability.CODING,
                ModelCapability.VISION,
                ModelCapability.STRUCTURED_JSON
            ),
            estimatedCostPer1kTokensUsd = 0.0,
            description = "Balanced multimodal Gemini model for everyday research and synthesis."
        ),
        AiModelSpec(
            id = "gemini-4-argon",
            displayName = "Gemini 4 Argon",
            provider = ProviderType.GEMINI_FIREBASE,
            tierLabel = "Blaze Plan • Deep Reasoning",
            supportsFreeTier = false,
            capabilities = setOf(
                ModelCapability.STREAMING,
                ModelCapability.REASONING,
                ModelCapability.CODING,
                ModelCapability.VISION,
                ModelCapability.STRUCTURED_JSON
            ),
            estimatedCostPer1kTokensUsd = 0.005,
            description = "Maximum reasoning capacity for advanced math, architecture, and complex code."
        ),
        AiModelSpec(
            id = "gemini-nano-banana-2.1",
            displayName = "Gemini Nano Banana 2.1",
            provider = ProviderType.GEMINI_FIREBASE,
            tierLabel = "Blaze Plan • Image Studio",
            supportsFreeTier = false,
            capabilities = setOf(
                ModelCapability.IMAGE_GENERATION,
                ModelCapability.VISION
            ),
            estimatedCostPer1kTokensUsd = 0.02,
            description = "Native image synthesis and image-to-image editing model."
        )
    )

    fun allAvailableModels(
        openAiConfigured: Boolean,
        openAiModelId: String,
        anthropicConfigured: Boolean,
        anthropicModelId: String
    ): List<AiModelSpec> = buildList {
        addAll(builtInModels)
        if (openAiConfigured && openAiModelId.isNotBlank()) {
            add(
                AiModelSpec(
                    id = "openai:$openAiModelId",
                    displayName = "$openAiModelId (OpenAI-Compat)",
                    provider = ProviderType.OPENAI_COMPATIBLE,
                    tierLabel = "Custom Key • BYOK",
                    supportsFreeTier = false,
                    capabilities = setOf(
                        ModelCapability.STREAMING,
                        ModelCapability.REASONING,
                        ModelCapability.CODING
                    ),
                    estimatedCostPer1kTokensUsd = 0.003,
                    description = "User-configured OpenAI-compatible chat completion endpoint."
                )
            )
        }
        if (anthropicConfigured && anthropicModelId.isNotBlank()) {
            add(
                AiModelSpec(
                    id = "anthropic:$anthropicModelId",
                    displayName = "$anthropicModelId (Anthropic-Compat)",
                    provider = ProviderType.ANTHROPIC_COMPATIBLE,
                    tierLabel = "Custom Key • BYOK",
                    supportsFreeTier = false,
                    capabilities = setOf(
                        ModelCapability.STREAMING,
                        ModelCapability.REASONING,
                        ModelCapability.CODING
                    ),
                    estimatedCostPer1kTokensUsd = 0.004,
                    description = "User-configured Anthropic-compatible messages endpoint."
                )
            )
        }
    }

    fun findById(
        modelId: String,
        openAiConfigured: Boolean = false,
        openAiModelId: String = "",
        anthropicConfigured: Boolean = false,
        anthropicModelId: String = ""
    ): AiModelSpec {
        return allAvailableModels(
            openAiConfigured,
            openAiModelId,
            anthropicConfigured,
            anthropicModelId
        ).firstOrNull { it.id == modelId } ?: builtInModels.first()
    }

    fun routeForTask(
        taskKind: TaskKind,
        preferredModelId: String,
        preferFreeTier: Boolean = true
    ): String {
        if (taskKind == TaskKind.IMAGE_GENERATION) {
            return "gemini-nano-banana-2.1"
        }
        if (preferredModelId.startsWith("openai:") || preferredModelId.startsWith("anthropic:")) {
            return if (taskKind == TaskKind.MULTIMODAL_VISION || taskKind == TaskKind.AGENT_PLANNING) {
                "gemini-4-hydrogen"
            } else {
                preferredModelId
            }
        }
        return when (taskKind) {
            TaskKind.FAST_SUMMARY -> "gemini-3.5-flash-lite"
            TaskKind.DEEP_REASONING -> if (preferFreeTier) "gemini-4-hydrogen" else "gemini-4-argon"
            TaskKind.MULTIMODAL_VISION, TaskKind.AGENT_PLANNING, TaskKind.CODING -> "gemini-4-hydrogen"
            TaskKind.GENERAL_CHAT -> preferredModelId.ifBlank { "gemini-4-hydrogen" }
            TaskKind.IMAGE_GENERATION -> "gemini-nano-banana-2.1"
        }
    }
}
