package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiModelSpec
import com.example.core.ai.ProviderHealthStatus
import com.example.core.data.AstraUserSettings
import com.example.core.data.ProjectWorkspace
import com.example.core.data.UiState
import com.example.core.data.UsageRecord
import com.example.core.tools.AttachmentReader
import com.example.core.tools.LoadedAttachment
import com.example.ui.theme.AstraThemeMode
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.launch

enum class SettingsSubPage {
    HUB,
    MODEL_CENTER,
    USAGE_DASHBOARD,
    PRIVACY_CENTER,
    FILE_MANAGER
}

@Composable
fun SettingsScreen(
    settings: AstraUserSettings,
    availableModels: List<AiModelSpec>,
    providerHealth: List<ProviderHealthStatus>,
    isCheckingHealth: Boolean,
    usageState: UiState<List<UsageRecord>>,
    projectsState: UiState<List<ProjectWorkspace>>,
    onThemeChange: (AstraThemeMode) -> Unit,
    onRefreshHealth: () -> Unit,
    onSaveOpenAi: (String, String, String) -> Unit,
    onSaveAnthropic: (String, String, String) -> Unit,
    onUpdateDefaultModel: (String) -> Unit,
    onUpdateFreeTierRouting: (Boolean) -> Unit,
    onUpdateLimits: (Double, Int) -> Unit,
    onUpdatePrivacy: (Boolean, Boolean) -> Unit,
    onClearThirdPartyKeys: () -> Unit,
    onClearAllMemories: () -> Unit,
    onOpenMemoryCenter: () -> Unit,
    onOpenResearchCenter: () -> Unit,
    onOpenCodingWorkspace: () -> Unit,
    onOpenImageStudio: () -> Unit,
    onOpenPhonePilot: () -> Unit = {},
    onOpenGitHubHub: () -> Unit = {},
    onOpenProjectFiles: (String) -> Unit,
    onAnalyzeExternalFile: (LoadedAttachment) -> Unit,
    onErrorNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileAnalyzerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                AttachmentReader.loadDocument(context, uri)
                    .onSuccess(onAnalyzeExternalFile)
                    .onFailure { onErrorNotice(it.localizedMessage ?: "Unable to read file") }
            }
        }
    }
    var activePage by remember { mutableStateOf(SettingsSubPage.HUB) }

    if (activePage != SettingsSubPage.HUB) {
        BackHandler { activePage = SettingsSubPage.HUB }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activePage) {
                SettingsSubPage.HUB -> {
                    Text("Settings & Control Centers", style = MaterialTheme.typography.headlineMedium)

                    // Workspace Identity Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("ZOODO ASTRA AI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Developer: ZOODO GAMER • Local On-Device Workspace",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Theme Selector
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Appearance", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AstraThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = settings.themeMode == mode,
                                        onClick = { onThemeChange(mode) },
                                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                    )
                                }
                            }
                        }
                    }

                    Text("Workspaces & Platform Centers", style = MaterialTheme.typography.titleMedium)
                    CenterNavRow(Icons.Filled.Tune, "Model Center", "Registry, health checks, failover & BYOK API keys") {
                        activePage = SettingsSubPage.MODEL_CENTER
                    }
                    CenterNavRow(Icons.Filled.Memory, "Memory Center", "Inspect, edit, summarize & export long-term memories") {
                        onOpenMemoryCenter()
                    }
                    CenterNavRow(Icons.Filled.TravelExplore, "Research Center", "Live web search, source comparison & cited reports") {
                        onOpenResearchCenter()
                    }
                    CenterNavRow(Icons.Filled.Code, "Coding Workspace", "Multi-file code studio & AI debugging") {
                        onOpenCodingWorkspace()
                    }
                    CenterNavRow(Icons.Filled.PhoneAndroid, "Phone Pilot", "App discovery, Accessibility screen automation & 3D .obj helper") {
                        onOpenPhonePilot()
                    }
                    CenterNavRow(Icons.Filled.CloudDownload, "GitHub Download Hub", "Search repos, configure download rules & import codebases") {
                        onOpenGitHubHub()
                    }
                    CenterNavRow(Icons.Filled.Palette, "Image Studio", "Gemini Nano Banana 2.1 synthesis & editing") {
                        onOpenImageStudio()
                    }
                    CenterNavRow(Icons.Filled.FolderOpen, "File Manager", "Browse & open workspace files across projects") {
                        activePage = SettingsSubPage.FILE_MANAGER
                    }
                    CenterNavRow(Icons.Filled.Analytics, "Usage Dashboard", "Token estimates, request counts & cost limits") {
                        activePage = SettingsSubPage.USAGE_DASHBOARD
                    }
                    CenterNavRow(Icons.Filled.PrivacyTip, "Privacy Center", "Memory controls, key wipe & data isolation") {
                        activePage = SettingsSubPage.PRIVACY_CENTER
                    }
                }

                SettingsSubPage.MODEL_CENTER -> {
                    SubPageHeader("Model Center") { activePage = SettingsSubPage.HUB }

                    Button(
                        onClick = onRefreshHealth,
                        enabled = !isCheckingHealth,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isCheckingHealth) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Checking Providers…")
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Run Provider Health Checks")
                        }
                    }

                    providerHealth.forEach { status ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (status.healthy) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (status.healthy) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(status.provider.label, style = MaterialTheme.typography.titleMedium)
                                    Text(status.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (status.latencyMs > 0) {
                                    Text("${status.latencyMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Free-Tier First Routing", style = MaterialTheme.typography.titleMedium)
                                    Text("Prefer Gemini 4 Hydrogen & 3.5 Flash-Lite", style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(checked = settings.preferFreeTierRouting, onCheckedChange = onUpdateFreeTierRouting)
                            }
                            Text("Default Model", style = MaterialTheme.typography.labelLarge)
                            availableModels.forEach { model ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onUpdateDefaultModel(model.id) }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(model.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(model.tierLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    }
                                    if (settings.defaultModelId == model.id) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                            }
                        }
                    }

                    // BYOK OpenAI-Compatible
                    var oaiUrl by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
                    var oaiKey by remember(settings.openAiApiKey) { mutableStateOf(settings.openAiApiKey) }
                    var oaiModel by remember(settings.openAiModelName) { mutableStateOf(settings.openAiModelName) }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("OpenAI-Compatible Provider (Optional)", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(value = oaiUrl, onValueChange = { oaiUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = oaiModel, onValueChange = { oaiModel = it }, label = { Text("Model Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(
                                value = oaiKey,
                                onValueChange = { oaiKey = it },
                                label = { Text("API Key (stored locally)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(onClick = { onSaveOpenAi(oaiUrl, oaiKey, oaiModel) }) { Text("Save OpenAI Config") }
                        }
                    }

                    // BYOK Anthropic-Compatible
                    var antUrl by remember(settings.anthropicBaseUrl) { mutableStateOf(settings.anthropicBaseUrl) }
                    var antKey by remember(settings.anthropicApiKey) { mutableStateOf(settings.anthropicApiKey) }
                    var antModel by remember(settings.anthropicModelName) { mutableStateOf(settings.anthropicModelName) }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Anthropic-Compatible Provider (Optional)", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(value = antUrl, onValueChange = { antUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = antModel, onValueChange = { antModel = it }, label = { Text("Model Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(
                                value = antKey,
                                onValueChange = { antKey = it },
                                label = { Text("API Key (stored locally)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(onClick = { onSaveAnthropic(antUrl, antKey, antModel) }) { Text("Save Anthropic Config") }
                        }
                    }
                }

                SettingsSubPage.USAGE_DASHBOARD -> {
                    SubPageHeader("Usage Dashboard") { activePage = SettingsSubPage.HUB }
                    val records = (usageState as? UiState.Success)?.data.orEmpty()
                    val totalReqs = records.sumOf { it.requestCount }
                    val totalTokens = records.sumOf { it.estimatedInputTokens + it.estimatedOutputTokens }
                    val totalCost = records.sumOf { it.estimatedCostUsd }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatCard("Requests", "$totalReqs", Modifier.weight(1f))
                        StatCard("Est. Tokens", "$totalTokens", Modifier.weight(1f))
                        StatCard("Est. Cost", "$${String.format("%.3f", totalCost)}", Modifier.weight(1f))
                    }

                    var budgetInput by remember(settings.monthlyCostLimitUsd) { mutableStateOf(settings.monthlyCostLimitUsd.toString()) }
                    var dailyInput by remember(settings.dailyRequestLimit) { mutableStateOf(settings.dailyRequestLimit.toString()) }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Configurable Cost & Rate Limits", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(value = budgetInput, onValueChange = { budgetInput = it }, label = { Text("Monthly Budget Limit (USD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = dailyInput, onValueChange = { dailyInput = it }, label = { Text("Daily Request Limit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(onClick = {
                                onUpdateLimits(
                                    budgetInput.toDoubleOrNull() ?: 5.0,
                                    dailyInput.toIntOrNull() ?: 250
                                )
                            }) { Text("Save Limits") }
                        }
                    }

                    records.forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(rec.modelId, style = MaterialTheme.typography.titleMedium)
                                    Text("${rec.provider} • ${rec.requestCount} calls", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("${rec.estimatedInputTokens + rec.estimatedOutputTokens} tok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }

                SettingsSubPage.PRIVACY_CENTER -> {
                    SubPageHeader("Privacy Center") { activePage = SettingsSubPage.HUB }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("On-Device Privacy Active", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "All chats, projects, memories, and agent tasks are stored locally on your device, while built-in Gemini requests are verified via Firebase App Check.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Inject Approved Memory into Prompts", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = settings.memoryInjectionEnabled,
                                    onCheckedChange = { onUpdatePrivacy(it, settings.ttsAutoSpeak) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Auto-Speak Assistant Replies (TTS)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = settings.ttsAutoSpeak,
                                    onCheckedChange = { onUpdatePrivacy(settings.memoryInjectionEnabled, it) }
                                )
                            }
                            OutlinedButton(
                                onClick = onClearAllMemories,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Delete All Local Memories") }
                            OutlinedButton(
                                onClick = onClearThirdPartyKeys,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Wipe Local Third-Party API Keys") }
                        }
                    }
                }

                SettingsSubPage.FILE_MANAGER -> {
                    SubPageHeader("File Manager") { activePage = SettingsSubPage.HUB }
                    Button(
                        onClick = { fileAnalyzerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open & Analyze Device Document / PDF / Code")
                    }
                    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
                    if (projects.isEmpty()) {
                        Text("Create a project first to organize source files and deliverables.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        projects.forEach { proj ->
                            CenterNavRow(Icons.Filled.FolderOpen, proj.name, "${proj.parsedStack.label} • Open code files") {
                                onOpenProjectFiles(proj.id)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CenterNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SubPageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
