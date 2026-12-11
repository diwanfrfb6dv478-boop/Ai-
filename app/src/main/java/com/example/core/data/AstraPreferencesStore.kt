package com.example.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AstraThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.astraDataStore: DataStore<Preferences> by preferencesDataStore(name = "zoodo_astra_prefs")

data class AstraUserSettings(
    val themeMode: AstraThemeMode = AstraThemeMode.SYSTEM,
    val defaultModelId: String = "gemini-4-hydrogen",
    val preferFreeTierRouting: Boolean = true,
    val monthlyCostLimitUsd: Double = 5.0,
    val dailyRequestLimit: Int = 250,
    val memoryInjectionEnabled: Boolean = true,
    val ttsAutoSpeak: Boolean = false,
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val openAiApiKey: String = "",
    val openAiModelName: String = "gpt-4o-mini",
    val anthropicBaseUrl: String = "https://api.anthropic.com/v1",
    val anthropicApiKey: String = "",
    val anthropicModelName: String = "claude-3-5-sonnet-latest",
    val gitHubToken: String = "",
    val gitHubAutoImportToProject: Boolean = true,
    val gitHubDownloadNotifications: Boolean = true
) {
    val isOpenAiConfigured: Boolean get() = openAiApiKey.isNotBlank() && openAiBaseUrl.isNotBlank()
    val isAnthropicConfigured: Boolean get() = anthropicApiKey.isNotBlank() && anthropicBaseUrl.isNotBlank()
    val isGitHubTokenConfigured: Boolean get() = gitHubToken.isNotBlank()
}

class AstraPreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_MODEL = stringPreferencesKey("default_model_id")
        val PREFER_FREE_TIER = booleanPreferencesKey("prefer_free_tier")
        val COST_LIMIT = doublePreferencesKey("monthly_cost_limit_usd")
        val DAILY_LIMIT = intPreferencesKey("daily_request_limit")
        val MEMORY_INJECTION = booleanPreferencesKey("memory_injection_enabled")
        val TTS_AUTO_SPEAK = booleanPreferencesKey("tts_auto_speak")
        val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
        val OPENAI_MODEL = stringPreferencesKey("openai_model_name")
        val ANTHROPIC_BASE_URL = stringPreferencesKey("anthropic_base_url")
        val ANTHROPIC_API_KEY = stringPreferencesKey("anthropic_api_key")
        val ANTHROPIC_MODEL = stringPreferencesKey("anthropic_model_name")
        val GITHUB_TOKEN = stringPreferencesKey("github_personal_token")
        val GITHUB_AUTO_IMPORT = booleanPreferencesKey("github_auto_import_project")
        val GITHUB_NOTIFY = booleanPreferencesKey("github_download_notifications")
    }

    val settingsFlow: Flow<AstraUserSettings> = context.astraDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE]
        val theme = AstraThemeMode.entries.firstOrNull { it.name == rawTheme } ?: AstraThemeMode.SYSTEM
        AstraUserSettings(
            themeMode = theme,
            defaultModelId = prefs[Keys.DEFAULT_MODEL] ?: "gemini-4-hydrogen",
            preferFreeTierRouting = prefs[Keys.PREFER_FREE_TIER] ?: true,
            monthlyCostLimitUsd = prefs[Keys.COST_LIMIT] ?: 5.0,
            dailyRequestLimit = prefs[Keys.DAILY_LIMIT] ?: 250,
            memoryInjectionEnabled = prefs[Keys.MEMORY_INJECTION] ?: true,
            ttsAutoSpeak = prefs[Keys.TTS_AUTO_SPEAK] ?: false,
            openAiBaseUrl = prefs[Keys.OPENAI_BASE_URL] ?: "https://api.openai.com/v1",
            openAiApiKey = prefs[Keys.OPENAI_API_KEY] ?: "",
            openAiModelName = prefs[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
            anthropicBaseUrl = prefs[Keys.ANTHROPIC_BASE_URL] ?: "https://api.anthropic.com/v1",
            anthropicApiKey = prefs[Keys.ANTHROPIC_API_KEY] ?: "",
            anthropicModelName = prefs[Keys.ANTHROPIC_MODEL] ?: "claude-3-5-sonnet-latest",
            gitHubToken = prefs[Keys.GITHUB_TOKEN] ?: "",
            gitHubAutoImportToProject = prefs[Keys.GITHUB_AUTO_IMPORT] ?: true,
            gitHubDownloadNotifications = prefs[Keys.GITHUB_NOTIFY] ?: true
        )
    }

    suspend fun setThemeMode(mode: AstraThemeMode) {
        context.astraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultModelId(modelId: String) {
        context.astraDataStore.edit { it[Keys.DEFAULT_MODEL] = modelId }
    }

    suspend fun setPreferFreeTier(enabled: Boolean) {
        context.astraDataStore.edit { it[Keys.PREFER_FREE_TIER] = enabled }
    }

    suspend fun setBudgetAndLimits(costLimitUsd: Double, dailyRequests: Int) {
        context.astraDataStore.edit {
            it[Keys.COST_LIMIT] = costLimitUsd.coerceIn(0.0, 5000.0)
            it[Keys.DAILY_LIMIT] = dailyRequests.coerceIn(10, 10000)
        }
    }

    suspend fun setPrivacyAndAudio(memoryInjection: Boolean, ttsAutoSpeak: Boolean) {
        context.astraDataStore.edit {
            it[Keys.MEMORY_INJECTION] = memoryInjection
            it[Keys.TTS_AUTO_SPEAK] = ttsAutoSpeak
        }
    }

    suspend fun saveOpenAiConfig(baseUrl: String, apiKey: String, modelName: String) {
        context.astraDataStore.edit {
            it[Keys.OPENAI_BASE_URL] = baseUrl.trim().ifBlank { "https://api.openai.com/v1" }
            it[Keys.OPENAI_API_KEY] = apiKey.trim()
            it[Keys.OPENAI_MODEL] = modelName.trim().ifBlank { "gpt-4o-mini" }
        }
    }

    suspend fun saveAnthropicConfig(baseUrl: String, apiKey: String, modelName: String) {
        context.astraDataStore.edit {
            it[Keys.ANTHROPIC_BASE_URL] = baseUrl.trim().ifBlank { "https://api.anthropic.com/v1" }
            it[Keys.ANTHROPIC_API_KEY] = apiKey.trim()
            it[Keys.ANTHROPIC_MODEL] = modelName.trim().ifBlank { "claude-3-5-sonnet-latest" }
        }
    }

    suspend fun saveGitHubConfig(
        token: String,
        autoImportToProject: Boolean,
        downloadNotifications: Boolean
    ) {
        context.astraDataStore.edit {
            it[Keys.GITHUB_TOKEN] = token.trim()
            it[Keys.GITHUB_AUTO_IMPORT] = autoImportToProject
            it[Keys.GITHUB_NOTIFY] = downloadNotifications
        }
    }

    suspend fun clearGitHubToken() {
        context.astraDataStore.edit {
            it.remove(Keys.GITHUB_TOKEN)
        }
    }

    suspend fun clearAllProviderKeys() {
        context.astraDataStore.edit {
            it.remove(Keys.OPENAI_API_KEY)
            it.remove(Keys.ANTHROPIC_API_KEY)
            it.remove(Keys.GITHUB_TOKEN)
        }
    }
}
